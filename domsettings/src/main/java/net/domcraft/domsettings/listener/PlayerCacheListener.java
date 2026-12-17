package net.domcraft.domsettings.listener;

import net.domcraft.domsettings.DomSettingsPlugin;
import net.domcraft.domsettings.core.SettingsService;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.AsyncPlayerPreLoginEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;

import java.util.UUID;

/**
 * ログイン時にキャッシュへ載せ、ログアウト時に落とします。
 *
 * <p>読み込みは {@link AsyncPlayerPreLoginEvent}（既に非同期スレッド）で行います。
 * ここで読んでおけば、join した瞬間に他プラグインが get() してもキャッシュに載っています。
 * 読めなかった場合でも接続は止めません（既定値で動く）。</p>
 */
public class PlayerCacheListener implements Listener {

    private final DomSettingsPlugin plugin;

    public PlayerCacheListener(DomSettingsPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onPreLogin(AsyncPlayerPreLoginEvent event) {
        SettingsService service = plugin.service();
        if (service == null || event.getLoginResult() != AsyncPlayerPreLoginEvent.Result.ALLOWED) {
            return;
        }
        UUID uuid = event.getUniqueId();
        try {
            if (!service.loadBlocking(uuid)) {
                plugin.getLogger().warning("設定を読めませんでした（" + uuid + "）。既定値で続行します。");
            }
        } catch (Exception e) {
            plugin.getLogger().warning("設定の読み込みで例外（" + uuid + "）: " + e.getMessage());
        }
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        SettingsService service = plugin.service();
        if (service == null) {
            return;
        }
        // PreLogin を通らない経路（/reload・plugman load 中の在席者など）の取りこぼしを拾う
        if (!service.isCached(event.getPlayer().getUniqueId())) {
            service.loadAsync(event.getPlayer().getUniqueId());
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        SettingsService service = plugin.service();
        if (service != null) {
            service.invalidate(event.getPlayer().getUniqueId());
        }
    }
}
