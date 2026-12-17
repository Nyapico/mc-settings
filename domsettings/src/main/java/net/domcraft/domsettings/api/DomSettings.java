package net.domcraft.domsettings.api;

/**
 * 静的アクセサ。domsettings が入っていない・まだ有効化されていないときは null を返します。
 *
 * <pre>
 *   DomSettingsApi api = DomSettings.api();
 *   boolean announce = (api == null) ? true : api.getOrDefault(uuid, "domauction:announce", true);
 * </pre>
 *
 * <p>softdepend で参照する側は、このクラスに触れるだけでは NoClassDefFoundError になりません
 * （domsettings の jar が無ければ null 判定にすら到達しないため、
 * 呼び出しは try/catch か isPluginEnabled のガードの内側に置いてください）。
 * 一番安全なのは {@code Bukkit.getPluginManager().isPluginEnabled("domsettings")} で
 * 囲ってから触ることです。</p>
 */
public final class DomSettings {

    private static volatile DomSettingsApi api;

    private DomSettings() {
    }

    public static DomSettingsApi api() {
        return api;
    }

    /** domsettings 本体が呼びます。他のプラグインから呼ばないでください。 */
    public static void setApi(DomSettingsApi impl) {
        api = impl;
    }
}
