package net.domcraft.domsettings.command;

import net.domcraft.domsettings.DomSettingsPlugin;
import net.domcraft.domsettings.api.SettingCategory;
import net.domcraft.domsettings.api.SettingDefinition;
import net.domcraft.domsettings.core.SettingsService;
import net.domcraft.domsettings.gui.SettingsMenu;
import net.domcraft.domsettings.selftest.SelfTest;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/** <code>/settings</code>。引数なしなら GUI、それ以外は管理用。 */
public class SettingsCommand implements CommandExecutor, TabCompleter {

    private static final String PERM_ADMIN = "domsettings.admin";

    private final DomSettingsPlugin plugin;

    public SettingsCommand(DomSettingsPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command,
                             @NotNull String label, @NotNull String[] args) {
        SettingsService service = plugin.service();
        if (service == null) {
            sender.sendMessage(Component.text("domsettings はまだ準備できていません。", NamedTextColor.RED));
            return true;
        }

        if (args.length == 0) {
            openGui(sender, service);
            return true;
        }

        switch (args[0].toLowerCase(Locale.ROOT)) {
            case "list":
                doList(sender, service);
                return true;
            case "info":
                doInfo(sender, service);
                return true;
            case "selftest":
                if (!requireAdmin(sender)) {
                    return true;
                }
                doSelfTest(sender, service);
                return true;
            case "reload":
                if (!requireAdmin(sender)) {
                    return true;
                }
                plugin.reloadConfig();
                sender.sendMessage(Component.text(
                        "config.yml を読み直しました。保存先（database.type）の変更はサーバー再起動、"
                                + "または plugman reload domsettings で反映されます。", NamedTextColor.YELLOW));
                return true;
            case "get":
            case "set":
            case "reset":
                if (!requireAdmin(sender)) {
                    return true;
                }
                doValue(sender, service, args);
                return true;
            default:
                sender.sendMessage(Component.text(
                        "/settings [list|info|get <player> <key>|set <player> <key> <true|false>"
                                + "|reset <player> <key>|selftest|reload]", NamedTextColor.YELLOW));
                return true;
        }
    }

    private boolean requireAdmin(CommandSender sender) {
        if (sender.hasPermission(PERM_ADMIN)) {
            return true;
        }
        sender.sendMessage(Component.text("権限がありません（" + PERM_ADMIN + "）。", NamedTextColor.RED));
        return false;
    }

    private void openGui(CommandSender sender, SettingsService service) {
        if (!(sender instanceof Player player)) {
            // 完了条件3: コンソールからは開けない。開けないことをはっきり返す
            sender.sendMessage(Component.text(
                    "設定 GUI はプレイヤー専用です。コンソールからは開けません。"
                            + "登録されている項目は /settings list で確認できます。", NamedTextColor.YELLOW));
            return;
        }
        SettingCategory first = SettingsMenu.firstCategory(service, player);
        if (first == null) {
            player.sendMessage(Component.text(
                    "表示できる設定がありません（まだどのプラグインも設定を登録していません）。",
                    NamedTextColor.YELLOW));
            return;
        }
        SettingsMenu.open(service, player, first, 0);
    }

    private void doList(CommandSender sender, SettingsService service) {
        sender.sendMessage(Component.text("登録されている設定 " + service.registeredCount() + " 件",
                NamedTextColor.AQUA));
        for (SettingCategory c : SettingCategory.values()) {
            List<SettingDefinition> defs = service.definitions(c);
            if (defs.isEmpty()) {
                continue;
            }
            sender.sendMessage(Component.text("[" + c.displayName() + "]", NamedTextColor.GOLD));
            for (SettingDefinition d : defs) {
                sender.sendMessage(Component.text("  " + d.key(), NamedTextColor.WHITE)
                        .append(Component.text("  既定=" + d.defaultValue()
                                + "  提供=" + d.owner()
                                + (d.permission() == null ? "" : "  権限=" + d.permission()),
                                NamedTextColor.GRAY)));
            }
        }
    }

    private void doInfo(CommandSender sender, SettingsService service) {
        sender.sendMessage(Component.text("domsettings " + plugin.getPluginMeta().getVersion(), NamedTextColor.AQUA));
        sender.sendMessage(Component.text("  保存先: " + service.storage().describe(), NamedTextColor.GRAY));
        sender.sendMessage(Component.text("  保存先の状態: "
                + (service.isStorageHealthy() ? "正常" : "初期化に失敗（フォールバック中）"),
                service.isStorageHealthy() ? NamedTextColor.GREEN : NamedTextColor.RED));
        sender.sendMessage(Component.text("  登録件数: " + service.registeredCount()
                + " / キャッシュ中: " + service.cachedPlayers() + " 人", NamedTextColor.GRAY));
        sender.sendMessage(Component.text("  未保存の書き込み: " + service.pendingWrites()
                + " 件（累計失敗 " + service.saveFailureCount() + "）",
                service.pendingWrites() == 0 ? NamedTextColor.GRAY : NamedTextColor.YELLOW));
    }

    private void doSelfTest(CommandSender sender, SettingsService service) {
        sender.sendMessage(Component.text("自己検査を実行します…", NamedTextColor.YELLOW));
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            SelfTest.Result result = SelfTest.run(service);
            Bukkit.getScheduler().runTask(plugin, () -> {
                for (String f : result.failed) {
                    sender.sendMessage(Component.text("  NG " + f, NamedTextColor.RED));
                }
                sender.sendMessage(Component.text(
                        "自己検査: " + result.passed.size() + "/" + result.total() + " 合格"
                                + (result.ok() ? "" : "（失敗 " + result.failed.size() + " 件）"),
                        result.ok() ? NamedTextColor.GREEN : NamedTextColor.RED));
            });
        });
    }

    private void doValue(CommandSender sender, SettingsService service, String[] args) {
        String sub = args[0].toLowerCase(Locale.ROOT);
        int needed = sub.equals("set") ? 4 : 3;
        if (args.length < needed) {
            sender.sendMessage(Component.text("引数が足りません。/settings " + sub
                    + " <player> <key>" + (sub.equals("set") ? " <true|false>" : ""), NamedTextColor.RED));
            return;
        }
        UUID uuid = resolve(args[1]);
        if (uuid == null) {
            sender.sendMessage(Component.text(
                    "プレイヤーが見つかりません: " + args[1] + "（オンラインの名前か UUID を指定してください）",
                    NamedTextColor.RED));
            return;
        }
        String key = args[2];
        if (!service.isRegistered(key)) {
            sender.sendMessage(Component.text("未登録の設定キーです: " + key
                    + "（/settings list で確認してください）", NamedTextColor.RED));
            return;
        }

        boolean cached = service.isCached(uuid);
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            if (!cached) {
                service.loadBlocking(uuid);
            }
            String message;
            NamedTextColor color = NamedTextColor.GREEN;
            try {
                switch (sub) {
                    case "get":
                        message = key + " = " + service.get(uuid, key);
                        break;
                    case "set": {
                        boolean value = Boolean.parseBoolean(args[3]);
                        service.setBlocking(uuid, key, value);
                        message = key + " を " + value + " にしました。";
                        break;
                    }
                    default:
                        service.deleteBlocking(uuid, key);
                        message = key + " を既定値に戻しました。";
                        break;
                }
            } catch (RuntimeException e) {
                message = "失敗: " + e.getMessage();
                color = NamedTextColor.RED;
            }
            if (!cached) {
                // オフラインの人をキャッシュに残さない
                service.invalidate(uuid);
            }
            final String msg = message;
            final NamedTextColor c = color;
            Bukkit.getScheduler().runTask(plugin, () -> sender.sendMessage(Component.text(msg, c)));
        });
    }

    /** オンラインの名前か UUID 文字列だけを受け付けます（オフライン名の解決で待たせないため）。 */
    private UUID resolve(String raw) {
        Player online = Bukkit.getPlayerExact(raw);
        if (online != null) {
            return online.getUniqueId();
        }
        try {
            return UUID.fromString(raw);
        } catch (IllegalArgumentException ignored) {
            // UUID でもない
        }
        OfflinePlayer cachedPlayer = Bukkit.getOfflinePlayerIfCached(raw);
        return cachedPlayer == null ? null : cachedPlayer.getUniqueId();
    }

    @Override
    public List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command,
                                      @NotNull String alias, @NotNull String[] args) {
        SettingsService service = plugin.service();
        List<String> out = new ArrayList<>();
        if (service == null) {
            return out;
        }
        if (args.length == 1) {
            for (String s : new String[]{"list", "info", "get", "set", "reset", "selftest", "reload"}) {
                if (s.startsWith(args[0].toLowerCase(Locale.ROOT))) {
                    out.add(s);
                }
            }
        } else if (args.length == 2) {
            for (Player p : Bukkit.getOnlinePlayers()) {
                if (p.getName().toLowerCase(Locale.ROOT).startsWith(args[1].toLowerCase(Locale.ROOT))) {
                    out.add(p.getName());
                }
            }
        } else if (args.length == 3) {
            for (SettingDefinition d : service.definitions()) {
                if (d.key().startsWith(args[2].toLowerCase(Locale.ROOT))) {
                    out.add(d.key());
                }
            }
        } else if (args.length == 4) {
            out.add("true");
            out.add("false");
        }
        return out;
    }
}
