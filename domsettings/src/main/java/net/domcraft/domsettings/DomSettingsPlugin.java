package net.domcraft.domsettings;

import net.domcraft.domsettings.api.DomSettings;
import net.domcraft.domsettings.api.DomSettingsApi;
import net.domcraft.domsettings.api.SettingCategory;
import net.domcraft.domsettings.api.SettingDefinition;
import net.domcraft.domsettings.command.SettingsCommand;
import net.domcraft.domsettings.core.SettingsService;
import net.domcraft.domsettings.gui.SettingsMenuHolder;
import net.domcraft.domsettings.listener.PlayerCacheListener;
import net.domcraft.domsettings.listener.SettingsGuiListener;
import net.domcraft.domsettings.selftest.SelfTest;
import net.domcraft.domsettings.storage.MemorySettingsStorage;
import net.domcraft.domsettings.storage.MySqlSettingsStorage;
import net.domcraft.domsettings.storage.SettingsStorage;
import net.domcraft.domsettings.storage.YamlSettingsStorage;
import org.bukkit.Bukkit;
import org.bukkit.command.PluginCommand;
import org.bukkit.entity.Player;
import org.bukkit.plugin.ServicePriority;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

import java.util.Locale;

/**
 * プレイヤー個人の設定を1か所に集める土台。
 *
 * <p>このプラグイン自体はほとんど何もしません。他のプラグインが
 * {@link DomSettingsApi} で自分の設定を登録し、読み書きするための置き場です。
 * GUI（/settings）は登録されたものを自動で並べるだけで、項目をベタ書きしていません。</p>
 */
public class DomSettingsPlugin extends JavaPlugin {

    /** domsettings 自身が持つ設定。GUI の操作音を鳴らすか。 */
    public static final String KEY_GUI_SOUND = "domsettings:gui-sound";
    /** domsettings 自身が持つ設定。切り替えたときにチャットへ出すか。 */
    public static final String KEY_CHAT_FEEDBACK = "domsettings:chat-feedback";

    private SettingsService service;
    private SettingsStorage storage;
    private BukkitTask retryTask;

    public SettingsService service() {
        return service;
    }

    @Override
    public void onEnable() {
        saveDefaultConfig();

        // --- 保存先を決める --------------------------------------------------
        String type = getConfig().getString("database.type", "mysql").toLowerCase(Locale.ROOT);
        boolean healthy;
        if ("mysql".equals(type)) {
            MySqlSettingsStorage mysql = new MySqlSettingsStorage(this);
            healthy = mysql.init();
            if (healthy) {
                storage = mysql;
            } else {
                mysql.close();
                storage = createFallback();
                healthy = storage.init();
                getLogger().severe("DB に接続できなかったため " + storage.describe()
                        + " で動作します。設定は既定値から始まります（サーバーは止めません）。");
            }
        } else if ("yaml".equals(type)) {
            storage = new YamlSettingsStorage(this, "settings.yml");
            healthy = storage.init();
        } else {
            storage = new MemorySettingsStorage();
            healthy = storage.init();
        }
        getLogger().info("保存先: " + storage.describe());

        // --- サービスを公開 --------------------------------------------------
        service = new SettingsService(this, storage, healthy);
        DomSettings.setApi(service);
        Bukkit.getServicesManager().register(DomSettingsApi.class, service, this, ServicePriority.Normal);

        registerOwnSettings();

        // --- 配線 ------------------------------------------------------------
        Bukkit.getPluginManager().registerEvents(new SettingsGuiListener(this), this);
        Bukkit.getPluginManager().registerEvents(new PlayerCacheListener(this), this);

        PluginCommand cmd = getCommand("settings");
        if (cmd != null) {
            SettingsCommand executor = new SettingsCommand(this);
            cmd.setExecutor(executor);
            cmd.setTabCompleter(executor);
        } else {
            getLogger().warning("コマンド settings を登録できませんでした（plugin.yml を確認してください）。");
        }

        // 保存に失敗した書き込みの再試行
        long interval = Math.max(5L, getConfig().getLong("database.retry-interval-seconds", 60L)) * 20L;
        retryTask = Bukkit.getScheduler().runTaskTimerAsynchronously(this, () -> {
            int done = service.drainRetryQueue();
            if (done > 0) {
                getLogger().info("保留していた設定 " + done + " 件を書き込みました。");
            }
        }, interval, interval);

        // plugman load / reload で既に人がいる場合の取りこぼしを拾う
        for (Player p : Bukkit.getOnlinePlayers()) {
            service.loadAsync(p.getUniqueId());
        }

        if (getConfig().getBoolean("selftest.on-start", true)) {
            runSelfTestAsync();
        }

        getLogger().info("domsettings " + getPluginMeta().getVersion() + " を有効化しました。");
    }

    private SettingsStorage createFallback() {
        String fallback = getConfig().getString("database.fallback", "memory").toLowerCase(Locale.ROOT);
        if ("yaml".equals(fallback)) {
            return new YamlSettingsStorage(this, "settings-fallback.yml");
        }
        return new MemorySettingsStorage();
    }

    /**
     * domsettings 自身の設定。他のプラグインが1つも繋がっていなくても GUI を試せるように、
     * また「登録する側」の書き方の見本になるように2つだけ持っています。どちらも実際に使われます。
     */
    private void registerOwnSettings() {
        service.register(SettingDefinition.builder(KEY_GUI_SOUND)
                .owner(getName())
                .displayName("設定画面の操作音")
                .description("設定を切り替えたときにクリック音を鳴らします。")
                .category(SettingCategory.CONTROL)
                .defaultValue(true)
                .order(10)
                .build());

        service.register(SettingDefinition.builder(KEY_CHAT_FEEDBACK)
                .owner(getName())
                .displayName("切り替えをチャットに出す")
                .description("設定を切り替えたときに、結果をチャットへ1行出します。")
                .category(SettingCategory.CHAT)
                .defaultValue(true)
                .order(10)
                .build());
    }

    private void runSelfTestAsync() {
        Bukkit.getScheduler().runTaskAsynchronously(this, () -> {
            SelfTest.Result result = SelfTest.run(service);
            for (String f : result.failed) {
                getLogger().severe("自己検査 NG: " + f);
            }
            if (result.ok()) {
                getLogger().info("自己検査: " + result.passed.size() + "/" + result.total() + " 合格");
            } else {
                getLogger().severe("自己検査: " + result.passed.size() + "/" + result.total()
                        + " 合格（失敗 " + result.failed.size() + " 件）。"
                        + "設定の保存が正しく動いていない可能性があります。");
            }
        });
    }

    @Override
    public void onDisable() {
        if (retryTask != null) {
            retryTask.cancel();
            retryTask = null;
        }

        // 開いたままの GUI を閉じる。plugman unload の後にクリックされるとクラスが消えていて落ちる
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (p.getOpenInventory().getTopInventory().getHolder() instanceof SettingsMenuHolder) {
                p.closeInventory();
            }
        }

        if (service != null) {
            int left = service.drainRetryQueue();
            if (left > 0) {
                getLogger().info("終了前に保留分 " + left + " 件を書き込みました。");
            }
            if (service.pendingWrites() > 0) {
                getLogger().warning("書き込めなかった設定が " + service.pendingWrites()
                        + " 件あります（DB が落ちている可能性があります）。");
            }
            Bukkit.getServicesManager().unregister(DomSettingsApi.class, service);
        }
        DomSettings.setApi(null);

        if (storage != null) {
            storage.close();
            storage = null;
        }
        service = null;
        getLogger().info("domsettings を無効化しました。");
    }
}
