package net.domcraft.domsettings.api;

import java.util.Collection;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * 他のプラグインから使う窓口。
 *
 * <p>取り方は2通りあります。どちらも domsettings が入っていなければ null / 空になるので、
 * softdepend のまま「無ければ自前の既定値で動く」書き方ができます。</p>
 *
 * <pre>
 *   DomSettingsApi api = DomSettings.api();              // 静的アクセサ
 *   // または
 *   Bukkit.getServicesManager().load(DomSettingsApi.class);
 * </pre>
 *
 * <p>読み書きはメインスレッドから呼んで構いません。
 * {@link #get} はキャッシュだけを見るので DB を待ちません。
 * {@link #set} はキャッシュを即更新し、保存は非同期で行います。</p>
 */
public interface DomSettingsApi {

    // ------------------------------------------------------------------
    // 登録
    // ------------------------------------------------------------------

    /**
     * 設定を登録します。ふつうは自分の onEnable で呼びます。
     *
     * <p>同じキーを違う定義で2度登録すると
     * {@link IllegalStateException} になります（どちらの既定値が効いているか
     * 分からない状態を作らないため）。まったく同じ定義の再登録は無視されます。
     * reload などで登録し直したいときは {@link #unregister} してから呼んでください。</p>
     */
    void register(SettingDefinition definition);

    /** 登録を取り消します。自分の onDisable で呼んでください。保存済みの値は消しません。 */
    boolean unregister(String key);

    /** そのプラグインが登録した設定をまとめて取り消します。戻り値は取り消した件数。 */
    int unregisterAll(String ownerPluginName);

    boolean isRegistered(String key);

    /** 未登録なら null。 */
    SettingDefinition definition(String key);

    /** 登録済みの全定義（読み取り専用）。 */
    Collection<SettingDefinition> definitions();

    /** 指定分類の定義を並び順で。 */
    List<SettingDefinition> definitions(SettingCategory category);

    // ------------------------------------------------------------------
    // 読み
    // ------------------------------------------------------------------

    /**
     * 値を読みます。保存されていなければ登録時の既定値。
     *
     * <p>オンラインのプレイヤーはログイン時に読み込んだキャッシュから即答します。
     * オフラインでキャッシュに無い人は既定値を返します
     * （待たせないため。実値が要るときは {@link #loadAsync} してから読んでください）。</p>
     *
     * @throws UnknownSettingException 未登録のキーのとき
     */
    boolean get(UUID uuid, String key);

    /**
     * 未登録でも落ちない版。未登録なら fallback をそのまま返し、警告を1度だけログに出します。
     * 「domsettings が入っていないかもしれない」経路で使ってください。
     */
    boolean getOrDefault(UUID uuid, String key, boolean fallback);

    /** その人の値がキャッシュに載っているか（＝実値を返せるか）。 */
    boolean isCached(UUID uuid);

    // ------------------------------------------------------------------
    // 書き
    // ------------------------------------------------------------------

    /**
     * 値を書きます。キャッシュは即座に変わり、保存は非同期で行われます。
     * 保存に失敗した分は再試行キューに積まれ、接続が戻り次第書かれます。
     *
     * @throws UnknownSettingException 未登録のキーのとき
     */
    void set(UUID uuid, String key, boolean value);

    /** 現在値を反転して、反転後の値を返します。 */
    boolean toggle(UUID uuid, String key);

    /** 保存済みの値を消して既定値に戻します。 */
    void reset(UUID uuid, String key);

    // ------------------------------------------------------------------
    // 読み込み / 破棄
    // ------------------------------------------------------------------

    /**
     * その人の設定をストレージから読み、キャッシュに載せます。
     * ログイン時はプラグインが自動で行うので、ふつう呼ぶ必要はありません。
     * オフラインの人の実値が要るときだけ使ってください。
     *
     * @return 読めたら true。ストレージが使えないときは false（既定値で動きます）
     */
    CompletableFuture<Boolean> loadAsync(UUID uuid);

    /** キャッシュから落とします（保存はしません。set 時点で保存済みのため）。 */
    void invalidate(UUID uuid);
}
