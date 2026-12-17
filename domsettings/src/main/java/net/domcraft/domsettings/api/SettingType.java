package net.domcraft.domsettings.api;

/**
 * 設定値の型。いまは真偽値だけです。
 *
 * <p>将来 ENUM（選択肢）や INT（数値）を足すときのために enum にしてあります。
 * 保存は型に関係なく文字列1本（VARCHAR(255)）なので、型が増えてもテーブルは変わりません。</p>
 */
public enum SettingType {
    BOOLEAN
}
