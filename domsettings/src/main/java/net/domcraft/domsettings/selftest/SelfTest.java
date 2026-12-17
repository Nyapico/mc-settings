package net.domcraft.domsettings.selftest;

import net.domcraft.domsettings.api.SettingCategory;
import net.domcraft.domsettings.api.SettingDefinition;
import net.domcraft.domsettings.api.UnknownSettingException;
import net.domcraft.domsettings.core.SettingsService;
import net.domcraft.domsettings.gui.MenuLayout;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * 自己検査。起動時（config の selftest.on-start）と <code>/settings selftest</code> で走ります。
 *
 * <p>プレイヤーがいなくても通せる範囲を全部見ます:
 * 登録・重複登録の拒否・既定値・未登録キーの扱い・キャッシュと保存の往復・
 * GUI の並び（分類・スロット・権限フィルタ・ページ分割）。</p>
 *
 * <p><b>必ず非同期スレッドから呼んでください。</b> ストレージへ同期で読み書きします。
 * 使ったテスト用の行とテスト用の登録は、成功しても失敗しても最後に片付けます。</p>
 */
public final class SelfTest {

    /** 実在しないプレイヤー。この UUID の行だけを作って消します。 */
    public static final UUID TEST_UUID = UUID.fromString("00000000-0000-0000-0000-0000feedface");

    private static final String KEY_A = "domsettings:selftest-a";
    private static final String KEY_B = "domsettings:selftest-b";
    private static final String KEY_MISSING = "domsettings:selftest-missing";
    private static final String TEST_PERMISSION = "domsettings.selftest.hidden";

    private SelfTest() {
    }

    public static final class Result {
        public final List<String> passed = new ArrayList<>();
        public final List<String> failed = new ArrayList<>();

        public boolean ok() {
            return failed.isEmpty();
        }

        public int total() {
            return passed.size() + failed.size();
        }
    }

    private static void check(Result r, String name, boolean condition) {
        if (condition) {
            r.passed.add(name);
        } else {
            r.failed.add(name);
        }
    }

    public static Result run(SettingsService service) {
        Result r = new Result();
        boolean registeredA = false;
        boolean registeredB = false;
        try {
            // ---------------------------------------------------------
            // 1. 登録
            // ---------------------------------------------------------
            SettingDefinition defA = SettingDefinition.builder(KEY_A)
                    .owner("domsettings")
                    .displayName("自己検査A")
                    .description("自己検査用。通常は表示されません")
                    .category(SettingCategory.OTHER)
                    .defaultValue(true)
                    .permission(TEST_PERMISSION)
                    .order(9000)
                    .build();
            SettingDefinition defB = SettingDefinition.builder(KEY_B)
                    .owner("domsettings")
                    .displayName("自己検査B")
                    .category(SettingCategory.CHAT)
                    .defaultValue(false)
                    .permission(TEST_PERMISSION)
                    .order(9001)
                    .build();

            service.unregister(KEY_A);
            service.unregister(KEY_B);
            service.register(defA);
            registeredA = true;
            service.register(defB);
            registeredB = true;

            check(r, "登録できる", service.isRegistered(KEY_A) && service.isRegistered(KEY_B));
            check(r, "定義を引ける", service.definition(KEY_A) != null
                    && "自己検査A".equals(service.definition(KEY_A).displayName()));
            check(r, "キーは大文字小文字を区別しない", service.isRegistered("DomSettings:SelfTest-A"));

            // 同じ内容の再登録は通る（reload で二重に呼ばれても壊れない）
            boolean sameOk = true;
            try {
                service.register(defA);
            } catch (RuntimeException e) {
                sameOk = false;
            }
            check(r, "同内容の再登録は無視される", sameOk);

            // 違う内容の再登録は拒否される
            boolean rejected = false;
            try {
                service.register(SettingDefinition.builder(KEY_A)
                        .owner("someoneelse").displayName("別物").defaultValue(false).build());
            } catch (IllegalStateException e) {
                rejected = true;
            }
            check(r, "内容の違う重複登録を拒否する", rejected);

            // 不正なキーは弾く
            boolean badKeyRejected = false;
            try {
                SettingDefinition.builder("空白 入り").build();
            } catch (IllegalArgumentException e) {
                badKeyRejected = true;
            }
            check(r, "不正な文字のキーを弾く", badKeyRejected);

            boolean longKeyRejected = false;
            try {
                SettingDefinition.builder("a".repeat(SettingDefinition.MAX_KEY_LENGTH + 1)).build();
            } catch (IllegalArgumentException e) {
                longKeyRejected = true;
            }
            check(r, "64文字を超えるキーを弾く", longKeyRejected);

            // ---------------------------------------------------------
            // 2. 未登録キーの扱い
            // ---------------------------------------------------------
            boolean threw = false;
            try {
                service.get(TEST_UUID, KEY_MISSING);
            } catch (UnknownSettingException e) {
                threw = true;
            }
            check(r, "未登録キーの get は例外になる（黙って false を返さない）", threw);

            boolean setThrew = false;
            try {
                service.set(TEST_UUID, KEY_MISSING, true);
            } catch (UnknownSettingException e) {
                setThrew = true;
            }
            check(r, "未登録キーの set は例外になる", setThrew);

            check(r, "getOrDefault は未登録でも落ちず fallback を返す",
                    service.getOrDefault(TEST_UUID, KEY_MISSING, true)
                            && !service.getOrDefault(TEST_UUID, KEY_MISSING, false));

            // ---------------------------------------------------------
            // 3. 既定値
            // ---------------------------------------------------------
            service.invalidate(TEST_UUID);
            service.deleteBlocking(TEST_UUID, KEY_A);
            service.deleteBlocking(TEST_UUID, KEY_B);
            service.invalidate(TEST_UUID);
            check(r, "未設定なら既定値（true）が返る", service.get(TEST_UUID, KEY_A));
            check(r, "未設定なら既定値（false）が返る", !service.get(TEST_UUID, KEY_B));

            // ---------------------------------------------------------
            // 4. キャッシュ即反映
            // ---------------------------------------------------------
            boolean savedA = service.setBlocking(TEST_UUID, KEY_A, false);
            check(r, "set 直後にキャッシュから新しい値が読める", !service.get(TEST_UUID, KEY_A));
            check(r, "ストレージへの書き込みが成功する", savedA);

            // ---------------------------------------------------------
            // 5. 保存の往復（キャッシュを捨てて読み直す）
            // ---------------------------------------------------------
            service.invalidate(TEST_UUID);
            check(r, "invalidate でキャッシュが消える", !service.isCached(TEST_UUID));
            boolean loaded = service.loadBlocking(TEST_UUID);
            check(r, "ストレージから読み直せる", loaded);
            check(r, "読み直した値が set した値と一致する", !service.get(TEST_UUID, KEY_A));
            check(r, "保存していないキーは既定値のまま", !service.get(TEST_UUID, KEY_B));

            // ---------------------------------------------------------
            // 6. reset（保存を消して既定値へ）
            // ---------------------------------------------------------
            service.deleteBlocking(TEST_UUID, KEY_A);
            service.invalidate(TEST_UUID);
            service.loadBlocking(TEST_UUID);
            check(r, "保存を消すと既定値に戻る", service.get(TEST_UUID, KEY_A));

            // ---------------------------------------------------------
            // 7. GUI の並び
            // ---------------------------------------------------------
            Predicate<String> denyAll = perm -> false;
            Predicate<String> allowAll = perm -> true;

            List<SettingDefinition> hidden = MenuLayout.visibleItems(service, SettingCategory.OTHER, denyAll);
            check(r, "権限が無い項目は GUI に出ない", hidden.stream().noneMatch(d -> d.key().equals(KEY_A)));

            List<SettingDefinition> shown = MenuLayout.visibleItems(service, SettingCategory.OTHER, allowAll);
            check(r, "権限があれば GUI に出る", shown.stream().anyMatch(d -> d.key().equals(KEY_A)));

            check(r, "分類ごとに振り分けられる",
                    MenuLayout.visibleItems(service, SettingCategory.CHAT, allowAll).stream()
                            .anyMatch(d -> d.key().equals(KEY_B))
                            && MenuLayout.visibleItems(service, SettingCategory.CHAT, allowAll).stream()
                            .noneMatch(d -> d.key().equals(KEY_A)));

            check(r, "項目のある分類だけタブに出る",
                    MenuLayout.visibleCategories(service, allowAll).contains(SettingCategory.OTHER));
            check(r, "誰にも見えない分類はタブに出ない",
                    !MenuLayout.visibleCategories(service, denyAll).contains(SettingCategory.OTHER)
                            || MenuLayout.visibleItems(service, SettingCategory.OTHER, denyAll).size() > 0);

            Map<Integer, SettingDefinition> slots = MenuLayout.slotMap(shown, 0);
            check(r, "項目は 9 番スロットから並ぶ",
                    slots.isEmpty() || slots.keySet().iterator().next() == MenuLayout.ITEM_START);
            check(r, "項目がタブ行や下段に入らない",
                    slots.keySet().stream().allMatch(s -> s >= MenuLayout.ITEM_START && s <= MenuLayout.ITEM_END));

            List<SettingDefinition> many = new ArrayList<>();
            for (int i = 0; i < MenuLayout.ITEMS_PER_PAGE + 5; i++) {
                many.add(shown.isEmpty() ? defA : shown.get(0));
            }
            check(r, "37件以上は2ページに分かれる", MenuLayout.pageCount(many.size()) == 2
                    && MenuLayout.slotMap(many, 0).size() == MenuLayout.ITEMS_PER_PAGE
                    && MenuLayout.slotMap(many, 1).size() == 5);
            check(r, "0件でも1ページ扱い", MenuLayout.pageCount(0) == 1);

            // ---------------------------------------------------------
            // 8. 登録解除
            // ---------------------------------------------------------
            check(r, "unregister できる", service.unregister(KEY_B));
            registeredB = false;
            check(r, "解除後は未登録扱いになる", !service.isRegistered(KEY_B));

        } catch (RuntimeException e) {
            r.failed.add("自己検査そのものが例外で止まった: " + e);
        } finally {
            // 片付け。失敗しても必ず通る
            try {
                service.deleteBlocking(TEST_UUID, KEY_A);
                service.deleteBlocking(TEST_UUID, KEY_B);
            } catch (RuntimeException ignored) {
                // 片付けの失敗までは検査結果に混ぜない
            }
            service.invalidate(TEST_UUID);
            if (registeredA) {
                service.unregister(KEY_A);
            }
            if (registeredB) {
                service.unregister(KEY_B);
            }
        }
        return r;
    }
}
