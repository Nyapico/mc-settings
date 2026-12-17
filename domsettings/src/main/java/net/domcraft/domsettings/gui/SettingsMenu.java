package net.domcraft.domsettings.gui;

import net.domcraft.domsettings.api.SettingCategory;
import net.domcraft.domsettings.api.SettingDefinition;
import net.domcraft.domsettings.core.SettingsService;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 設定 GUI の組み立て。<b>ここに設定項目をベタ書きしません</b>。
 * 並ぶのは {@link SettingsService} に登録されているものだけなので、
 * 後からプラグインが増えても GUI 側を直す必要はありません。
 */
public final class SettingsMenu {

    private SettingsMenu() {
    }

    /** 最初に開く分類（見せられる分類の先頭）。1つも無ければ null。 */
    public static SettingCategory firstCategory(SettingsService service, Player player) {
        List<SettingCategory> cats = MenuLayout.visibleCategories(service, player::hasPermission);
        return cats.isEmpty() ? null : cats.get(0);
    }

    public static void open(SettingsService service, Player player, SettingCategory category, int page) {
        player.openInventory(build(service, player, category, page));
    }

    public static Inventory build(SettingsService service, Player player, SettingCategory category, int page) {
        List<SettingCategory> categories = MenuLayout.visibleCategories(service, player::hasPermission);
        List<SettingDefinition> items = MenuLayout.visibleItems(service, category, player::hasPermission);
        int pages = MenuLayout.pageCount(items.size());
        if (page < 0) {
            page = 0;
        }
        if (page >= pages) {
            page = pages - 1;
        }

        SettingsMenuHolder holder = new SettingsMenuHolder(category, page);
        holder.tabs().putAll(MenuLayout.tabMap(categories));
        holder.slots().putAll(MenuLayout.slotMap(items, page));

        Component title = Component.text("設定 - " + category.displayName(), NamedTextColor.DARK_AQUA)
                .append(pages > 1
                        ? Component.text("  (" + (page + 1) + "/" + pages + ")", NamedTextColor.GRAY)
                        : Component.empty());

        Inventory inv = Bukkit.createInventory(holder, MenuLayout.SIZE, title);
        holder.setInventory(inv);

        // --- 枠 ---
        ItemStack filler = simple(Material.BLACK_STAINED_GLASS_PANE, Component.empty());
        for (int i = MenuLayout.TAB_ROW_START; i <= MenuLayout.TAB_ROW_END; i++) {
            inv.setItem(i, filler);
        }
        for (int i = 45; i < MenuLayout.SIZE; i++) {
            inv.setItem(i, filler);
        }

        // --- タブ ---
        for (Map.Entry<Integer, SettingCategory> e : holder.tabs().entrySet()) {
            SettingCategory c = e.getValue();
            boolean selected = c == category;
            List<Component> lore = new ArrayList<>();
            lore.add(line(selected ? "▶ 表示中" : "クリックで切り替え",
                    selected ? NamedTextColor.GREEN : NamedTextColor.GRAY));
            ItemStack tab = new ItemStack(c.icon());
            ItemMeta meta = tab.getItemMeta();
            if (meta != null) {
                meta.displayName(line(c.displayName(), selected ? NamedTextColor.YELLOW : NamedTextColor.WHITE));
                meta.lore(lore);
                tab.setItemMeta(meta);
            }
            inv.setItem(e.getKey(), tab);
        }

        // --- 設定項目 ---
        for (Map.Entry<Integer, SettingDefinition> e : holder.slots().entrySet()) {
            inv.setItem(e.getKey(), renderSetting(service, player, e.getValue()));
        }

        // --- 下段 ---
        if (page > 0) {
            inv.setItem(MenuLayout.SLOT_PREV, simple(Material.ARROW, line("前のページ", NamedTextColor.YELLOW)));
        }
        if (page + 1 < pages) {
            inv.setItem(MenuLayout.SLOT_NEXT, simple(Material.ARROW, line("次のページ", NamedTextColor.YELLOW)));
        }
        inv.setItem(MenuLayout.SLOT_CLOSE, simple(Material.BARRIER, line("閉じる", NamedTextColor.RED)));

        return inv;
    }

    /**
     * 1項目のアイコン。ON は緑のガラス板、OFF は灰色のガラス板。
     * 定義で icon を指定していればそのアイテムを使い、色は表示名と説明文で表します。
     */
    public static ItemStack renderSetting(SettingsService service, Player player, SettingDefinition def) {
        boolean on = service.get(player.getUniqueId(), def.key());
        Material mat = def.icon() != null
                ? def.icon()
                : (on ? Material.LIME_STAINED_GLASS_PANE : Material.GRAY_STAINED_GLASS_PANE);

        ItemStack item = new ItemStack(mat);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(line(def.displayName(), on ? NamedTextColor.GREEN : NamedTextColor.GRAY));
            List<Component> lore = new ArrayList<>();
            for (String d : def.description()) {
                lore.add(line(d, NamedTextColor.GRAY));
            }
            if (!def.description().isEmpty()) {
                lore.add(Component.empty());
            }
            lore.add(line("現在: ", NamedTextColor.DARK_GRAY)
                    .append(Component.text(on ? "ON" : "OFF", on ? NamedTextColor.GREEN : NamedTextColor.RED)
                            .decoration(TextDecoration.ITALIC, false)));
            lore.add(line("クリックで切り替え", NamedTextColor.YELLOW));
            lore.add(Component.empty());
            lore.add(line(def.owner() + " / " + def.key(), NamedTextColor.DARK_GRAY));
            meta.lore(lore);
            item.setItemMeta(meta);
        }
        return item;
    }

    private static ItemStack simple(Material mat, Component name) {
        ItemStack item = new ItemStack(mat);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(name);
            item.setItemMeta(meta);
        }
        return item;
    }

    /** バニラのアイテム名は斜体になるので必ず消す。 */
    private static Component line(String text, NamedTextColor color) {
        return Component.text(text, color).decoration(TextDecoration.ITALIC, false);
    }
}
