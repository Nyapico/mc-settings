package net.domcraft.domsettings.storage;

import java.util.Map;
import java.util.UUID;

/**
 * 保存先。実装は MySQL / YAML / メモリの3つ。
 *
 * <p>ここのメソッドは全部「非同期スレッドから呼ばれる」前提です。
 * Bukkit API を触ってはいけません。</p>
 */
public interface SettingsStorage {

    /** 使えるようにする。テーブル作成など。失敗したら false（呼び側がフォールバックする）。 */
    boolean init();

    /** 1人分を全部読む。読めなければ null（＝既定値で動く）。空の Map は「保存が1件も無い」。 */
    Map<String, String> load(UUID uuid);

    /** 1件書く。成功したら true。false なら呼び側が再試行キューに積む。 */
    boolean save(UUID uuid, String key, String value);

    /** 1件消す（既定値に戻す）。 */
    boolean delete(UUID uuid, String key);

    void close();

    /** ログ・/settings info 用の表示名。 */
    String describe();
}
