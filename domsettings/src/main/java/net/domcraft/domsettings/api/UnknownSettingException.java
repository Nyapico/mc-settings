package net.domcraft.domsettings.api;

/**
 * 登録されていないキーを読み書きしようとしたときに投げられます。
 *
 * <p>黙って false を返すと「設定が効いていない」のか「キーを間違えた」のかが
 * 区別できなくなるため、既定では例外にしています。
 * 落としたくない場面では {@link DomSettingsApi#getOrDefault(java.util.UUID, String, boolean)}
 * を使ってください。</p>
 */
public class UnknownSettingException extends IllegalArgumentException {

    private static final long serialVersionUID = 1L;

    private final String key;

    public UnknownSettingException(String key) {
        super("domsettings: 未登録の設定キーです: " + key
                + "（register() を onEnable で呼んでいるか、キーの綴りを確認してください）");
        this.key = key;
    }

    public String key() {
        return key;
    }
}
