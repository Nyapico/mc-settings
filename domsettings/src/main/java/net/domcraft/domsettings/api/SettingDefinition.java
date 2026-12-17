package net.domcraft.domsettings.api;

import org.bukkit.Material;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * 1つの設定の定義。各プラグインがこれを作って {@link DomSettingsApi#register} に渡します。
 *
 * <p>キーは <code>プラグイン名:項目名</code> の形を推奨します（例 <code>domauction:announce</code>）。
 * 衝突を避けるためで、必須ではありません。使える文字は英小文字・数字・<code>_ - : .</code> の
 * 64 文字までです。大文字は小文字に畳まれます。</p>
 */
public final class SettingDefinition {

    /** テーブルの setting_key が VARCHAR(64) なので、それを超えるキーは受け付けません。 */
    public static final int MAX_KEY_LENGTH = 64;

    private static final Pattern KEY_PATTERN = Pattern.compile("[a-z0-9_.:-]+");

    private final String key;
    private final String owner;
    private final String displayName;
    private final List<String> description;
    private final SettingType type;
    private final boolean defaultValue;
    private final SettingCategory category;
    private final String permission;
    private final Material icon;
    private final int order;

    private SettingDefinition(Builder b) {
        this.key = b.key;
        this.owner = b.owner;
        this.displayName = b.displayName;
        this.description = Collections.unmodifiableList(new ArrayList<>(b.description));
        this.type = b.type;
        this.defaultValue = b.defaultValue;
        this.category = b.category;
        this.permission = b.permission;
        this.icon = b.icon;
        this.order = b.order;
    }

    public String key() {
        return key;
    }

    /** どのプラグインの設定か。GUI の説明文に出ます。 */
    public String owner() {
        return owner;
    }

    public String displayName() {
        return displayName;
    }

    public List<String> description() {
        return description;
    }

    public SettingType type() {
        return type;
    }

    public boolean defaultValue() {
        return defaultValue;
    }

    public SettingCategory category() {
        return category;
    }

    /** null なら誰でも見られます。指定するとその権限を持つ人にだけ GUI に出ます。 */
    public String permission() {
        return permission;
    }

    /** null 可。指定すると ON/OFF のガラス板の代わりにこのアイテムで表示します。 */
    public Material icon() {
        return icon;
    }

    /** 同じ分類の中での並び順。小さいほど前。同値なら表示名順。 */
    public int order() {
        return order;
    }

    @Override
    public String toString() {
        return "SettingDefinition{" + key + " owner=" + owner + " cat=" + category.id()
                + " default=" + defaultValue + "}";
    }

    public static Builder builder(String key) {
        return new Builder(key);
    }

    /**
     * キーを正規化して検証します。不正なら {@link IllegalArgumentException}。
     * 登録側と読み書き側で同じ正規化を通すので、大文字で読んでも同じ設定に当たります。
     */
    public static String normalizeKey(String raw) {
        if (raw == null) {
            throw new IllegalArgumentException("domsettings: 設定キーが null です");
        }
        String key = raw.trim().toLowerCase(Locale.ROOT);
        if (key.isEmpty()) {
            throw new IllegalArgumentException("domsettings: 設定キーが空です");
        }
        if (key.length() > MAX_KEY_LENGTH) {
            throw new IllegalArgumentException("domsettings: 設定キーが長すぎます（"
                    + MAX_KEY_LENGTH + " 文字まで）: " + key);
        }
        if (!KEY_PATTERN.matcher(key).matches()) {
            throw new IllegalArgumentException(
                    "domsettings: 設定キーに使えない文字が含まれています（a-z 0-9 _ - : . のみ）: " + key);
        }
        return key;
    }

    public static final class Builder {
        private final String key;
        private String owner = "unknown";
        private String displayName;
        private final List<String> description = new ArrayList<>();
        private SettingType type = SettingType.BOOLEAN;
        private boolean defaultValue = true;
        private SettingCategory category = SettingCategory.OTHER;
        private String permission;
        private Material icon;
        private int order = 100;

        private Builder(String key) {
            this.key = normalizeKey(key);
        }

        /** どのプラグインの設定か。ふつうは plugin.getName()。 */
        public Builder owner(String owner) {
            this.owner = owner == null || owner.isBlank() ? "unknown" : owner;
            return this;
        }

        public Builder displayName(String displayName) {
            this.displayName = displayName;
            return this;
        }

        public Builder description(String... lines) {
            for (String line : lines) {
                if (line != null) {
                    this.description.add(line);
                }
            }
            return this;
        }

        public Builder description(List<String> lines) {
            if (lines != null) {
                for (String line : lines) {
                    if (line != null) {
                        this.description.add(line);
                    }
                }
            }
            return this;
        }

        public Builder type(SettingType type) {
            this.type = type == null ? SettingType.BOOLEAN : type;
            return this;
        }

        public Builder defaultValue(boolean defaultValue) {
            this.defaultValue = defaultValue;
            return this;
        }

        public Builder category(SettingCategory category) {
            this.category = category == null ? SettingCategory.OTHER : category;
            return this;
        }

        public Builder category(String categoryId) {
            this.category = SettingCategory.fromId(categoryId);
            return this;
        }

        /** この権限を持つ人にだけ GUI に出します。null で全員に見せます。 */
        public Builder permission(String permission) {
            this.permission = permission == null || permission.isBlank() ? null : permission;
            return this;
        }

        public Builder icon(Material icon) {
            this.icon = icon;
            return this;
        }

        public Builder order(int order) {
            this.order = order;
            return this;
        }

        public SettingDefinition build() {
            if (displayName == null || displayName.isBlank()) {
                displayName = key;
            }
            return new SettingDefinition(this);
        }
    }
}
