package net.domcraft.domsettings.gui;

import net.domcraft.domsettings.api.SettingCategory;
import net.domcraft.domsettings.api.SettingDefinition;
import net.domcraft.domsettings.core.SettingsService;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

/**
 * GUI の並びを決めるところ。<b>Bukkit のインベントリに触りません</b>。
 *
 * <p>ここを分けてあるのは、プレイヤーがいないコンソールでも自己検査で
 * 「登録した項目が正しい分類・正しいスロットに並ぶか」を検証できるようにするためです。</p>
 *
 * <pre>
 *  行0 (0-8)    分類タブ（見られる項目が1つ以上ある分類だけ）
 *  行1-4 (9-44) 設定項目。1ページ36件
 *  行5 (45-53)  45=前ページ / 49=閉じる / 53=次ページ
 * </pre>
 */
public final class MenuLayout {

    public static final int SIZE = 54;
    public static final int TAB_ROW_START = 0;
    public static final int TAB_ROW_END = 8;
    public static final int ITEM_START = 9;
    public static final int ITEM_END = 44;
    public static final int ITEMS_PER_PAGE = ITEM_END - ITEM_START + 1; // 36
    public static final int SLOT_PREV = 45;
    public static final int SLOT_CLOSE = 49;
    public static final int SLOT_NEXT = 53;

    private MenuLayout() {
    }

    /** その人に見せる分類（項目が1つも無い分類は出さない）。並びは enum の宣言順。 */
    public static List<SettingCategory> visibleCategories(SettingsService service, Predicate<String> hasPermission) {
        List<SettingCategory> out = new ArrayList<>();
        for (SettingCategory c : SettingCategory.values()) {
            if (!visibleItems(service, c, hasPermission).isEmpty()) {
                out.add(c);
            }
        }
        return out;
    }

    /** その分類でその人に見せる項目。order → 表示名 → キーの順。 */
    public static List<SettingDefinition> visibleItems(SettingsService service, SettingCategory category,
                                                       Predicate<String> hasPermission) {
        List<SettingDefinition> out = new ArrayList<>();
        for (SettingDefinition d : service.definitions(category)) {
            if (d.permission() == null || hasPermission.test(d.permission())) {
                out.add(d);
            }
        }
        return out;
    }

    public static int pageCount(int itemCount) {
        if (itemCount <= 0) {
            return 1;
        }
        return (itemCount + ITEMS_PER_PAGE - 1) / ITEMS_PER_PAGE;
    }

    /** そのページのスロット -> 定義。行1-4に左詰めで置く。 */
    public static Map<Integer, SettingDefinition> slotMap(List<SettingDefinition> items, int page) {
        Map<Integer, SettingDefinition> out = new LinkedHashMap<>();
        int from = page * ITEMS_PER_PAGE;
        for (int i = 0; i < ITEMS_PER_PAGE; i++) {
            int idx = from + i;
            if (idx >= items.size()) {
                break;
            }
            out.put(ITEM_START + i, items.get(idx));
        }
        return out;
    }

    /** タブのスロット -> 分類。行0に左詰め。9分類を超えたぶんは出ない（現状6分類）。 */
    public static Map<Integer, SettingCategory> tabMap(List<SettingCategory> categories) {
        Map<Integer, SettingCategory> out = new LinkedHashMap<>();
        for (int i = 0; i < categories.size() && TAB_ROW_START + i <= TAB_ROW_END; i++) {
            out.put(TAB_ROW_START + i, categories.get(i));
        }
        return out;
    }
}
