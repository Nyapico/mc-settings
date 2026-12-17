package net.domcraft.domsettings.api;

import org.bukkit.Material;

/**
 * 設定の分類。GUI のタブはこの並び順で出ます。
 *
 * <p>分類を増やすと GUI のタブが増えるだけで、各プラグイン側の登録コードは変わりません。
 * タブは「その分類に、その人が見られる項目が1つ以上あるとき」だけ表示されます。</p>
 */
public enum SettingCategory {

    CHAT("chat", "チャット", Material.WRITABLE_BOOK),
    NOTIFY("notify", "通知", Material.BELL),
    DISPLAY("display", "表示", Material.ITEM_FRAME),
    TOWN("town", "町", Material.OAK_SIGN),
    CONTROL("control", "操作", Material.LEVER),
    OTHER("other", "その他", Material.CHEST);

    private final String id;
    private final String displayName;
    private final Material icon;

    SettingCategory(String id, String displayName, Material icon) {
        this.id = id;
        this.displayName = displayName;
        this.icon = icon;
    }

    public String id() {
        return id;
    }

    public String displayName() {
        return displayName;
    }

    public Material icon() {
        return icon;
    }

    /**
     * 文字列から分類を引きます。id でも enum 名でも受け付けます。
     * 該当が無ければ {@link #OTHER} を返します（登録が落ちるより出ているほうがましなため）。
     */
    public static SettingCategory fromId(String raw) {
        if (raw == null) {
            return OTHER;
        }
        String needle = raw.trim().toLowerCase(java.util.Locale.ROOT);
        for (SettingCategory c : values()) {
            if (c.id.equals(needle) || c.name().toLowerCase(java.util.Locale.ROOT).equals(needle)) {
                return c;
            }
        }
        return OTHER;
    }
}
