package net.domcraft.domsettings.listener;

import net.domcraft.domsettings.DomSettingsPlugin;
import net.domcraft.domsettings.api.SettingCategory;
import net.domcraft.domsettings.api.SettingDefinition;
import net.domcraft.domsettings.core.SettingsService;
import net.domcraft.domsettings.gui.MenuLayout;
import net.domcraft.domsettings.gui.SettingsMenu;
import net.domcraft.domsettings.gui.SettingsMenuHolder;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.InventoryHolder;

/** GUI のクリック処理。 */
public class SettingsGuiListener implements Listener {

    private final DomSettingsPlugin plugin;

    public SettingsGuiListener(DomSettingsPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler
    public void onDrag(InventoryDragEvent event) {
        if (event.getInventory().getHolder() instanceof SettingsMenuHolder) {
            // ドラッグでアイテムを持ち出されないように
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        InventoryHolder holder = event.getInventory().getHolder();
        if (!(holder instanceof SettingsMenuHolder menu)) {
            return;
        }
        // 下のインベントリへの shift クリックも含めて、この画面が開いている間は一切動かさない
        event.setCancelled(true);

        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }
        int raw = event.getRawSlot();
        if (raw < 0 || raw >= MenuLayout.SIZE) {
            return;
        }

        SettingsService service = plugin.service();
        if (service == null) {
            return;
        }

        // --- 閉じる / ページ送り ---
        if (raw == MenuLayout.SLOT_CLOSE) {
            player.closeInventory();
            return;
        }
        if (raw == MenuLayout.SLOT_PREV && menu.page() > 0) {
            SettingsMenu.open(service, player, menu.category(), menu.page() - 1);
            return;
        }
        if (raw == MenuLayout.SLOT_NEXT) {
            SettingsMenu.open(service, player, menu.category(), menu.page() + 1);
            return;
        }

        // --- タブ ---
        SettingCategory tab = menu.tabs().get(raw);
        if (tab != null) {
            if (tab != menu.category()) {
                SettingsMenu.open(service, player, tab, 0);
            }
            return;
        }

        // --- 設定項目 ---
        SettingDefinition def = menu.slots().get(raw);
        if (def == null) {
            return;
        }
        // 開いたあとに権限を剥がされた場合に備えて、押された瞬間にもう一度見る
        if (def.permission() != null && !player.hasPermission(def.permission())) {
            player.sendMessage(Component.text("この設定を変更する権限がありません。", NamedTextColor.RED));
            return;
        }

        boolean next;
        try {
            next = service.toggle(player.getUniqueId(), def.key());
        } catch (RuntimeException e) {
            // 登録が消えた直後など。画面を作り直して知らせる
            player.sendMessage(Component.text("この設定はもう存在しません: " + def.key(), NamedTextColor.RED));
            SettingsMenu.open(service, player, menu.category(), menu.page());
            return;
        }

        // その場で反映（キャッシュは既に更新済みなので、作り直すのは押したマスだけでよい）
        event.getInventory().setItem(raw, SettingsMenu.renderSetting(service, player, def));

        if (service.getOrDefault(player.getUniqueId(), DomSettingsPlugin.KEY_GUI_SOUND, true)) {
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, next ? 1.4f : 0.8f);
        }
        if (service.getOrDefault(player.getUniqueId(), DomSettingsPlugin.KEY_CHAT_FEEDBACK, true)) {
            player.sendMessage(Component.text(def.displayName() + " を ", NamedTextColor.GRAY)
                    .append(Component.text(next ? "ON" : "OFF", next ? NamedTextColor.GREEN : NamedTextColor.RED))
                    .append(Component.text(" にしました。", NamedTextColor.GRAY)));
        }
    }
}
