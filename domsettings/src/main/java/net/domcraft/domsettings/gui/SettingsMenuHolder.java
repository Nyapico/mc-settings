package net.domcraft.domsettings.gui;

import net.domcraft.domsettings.api.SettingCategory;
import net.domcraft.domsettings.api.SettingDefinition;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.jetbrains.annotations.NotNull;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 「この画面は domsettings のものだ」という目印。
 *
 * <p>タイトル文字列で判定すると、リソースパックや翻訳で表示が変わったときに壊れます。
 * simplephone と同じく InventoryHolder で見分けます。</p>
 *
 * <p>スロット -> 定義の対応もここに持たせます。クリック時に並びを作り直すと、
 * 別スレッドで登録が増えていた場合に押した場所と違う設定が切り替わる恐れがあるためです。</p>
 */
public class SettingsMenuHolder implements InventoryHolder {

    private final SettingCategory category;
    private final int page;
    private final Map<Integer, SettingDefinition> slots = new LinkedHashMap<>();
    private final Map<Integer, SettingCategory> tabs = new LinkedHashMap<>();
    private Inventory inventory;

    public SettingsMenuHolder(SettingCategory category, int page) {
        this.category = category;
        this.page = page;
    }

    public SettingCategory category() {
        return category;
    }

    public int page() {
        return page;
    }

    public Map<Integer, SettingDefinition> slots() {
        return slots;
    }

    public Map<Integer, SettingCategory> tabs() {
        return tabs;
    }

    @Override
    public @NotNull Inventory getInventory() {
        return inventory;
    }

    public void setInventory(Inventory inventory) {
        this.inventory = inventory;
    }
}
