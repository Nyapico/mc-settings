# domsettings

プレイヤー個人の設定を1か所に集める**土台プラグイン**です。
このプラグイン自体はほとんど何もしません。各プラグインが API で自分の設定を登録し、
`/settings` の GUI に**自動で並びます**。

- 保存は **1テーブルだけ**（`player_settings`）。hub / Main / Sigen が同じ DB を見るので、
  設定は**鯖をまたいで共有**されます
- DB に繋がらないときは**既定値で動き、サーバーを壊しません**
- GUI は登録されたものを並べるだけ。**項目をベタ書きしていない**ので、
  後からプラグインが増えても GUI を直す必要がありません

なぜ要るか: 本番のプラグインは設定の現在値を外へ出していないため、
`/ah announce` のようなトグル専用コマンドは「いまどちらか」が読めません。
読めないと GUI はボタン置き場にしかならないので、**自作プラグインは設定をここへ寄せます**。

## 構成

```
domsettings/
  build.sh                        ビルド（Gradle 不使用）
  dist/domsettings-0.1.0.jar      成果物
  domsettings/src/main/java/net/domcraft/domsettings/
    DomSettingsPlugin.java        入口。保存先の決定・サービス公開・自前設定2つの登録
    api/                          ★他プラグインが使うのはここだけ
      DomSettings.java            静的アクセサ DomSettings.api()
      DomSettingsApi.java         登録・読み・書きの窓口
      SettingDefinition.java      設定の定義（Builder）
      SettingCategory.java        分類（チャット/通知/表示/町/操作/その他）
      SettingType.java            型（いまは BOOLEAN のみ）
      UnknownSettingException.java 未登録キーを読んだときの例外
    core/SettingsService.java     登録簿・キャッシュ・保存キュー
    storage/                      SettingsStorage / MySql / Yaml / Memory
    gui/                          MenuLayout（並びの計算）/ SettingsMenu / SettingsMenuHolder
    listener/                     SettingsGuiListener / PlayerCacheListener
    command/SettingsCommand.java  /settings
    selftest/SelfTest.java        自己検査 30 項目
```

ビルド: `bash build.sh` → `dist/domsettings-<version>.jar`
（JDK 21。purpur-api / adventure / guava は `/opt/minecraft/libraries` から自動で拾います）

## 他プラグインからの使い方

### 1. plugin.yml に softdepend を足す（depend にしない）

```yaml
softdepend: [domsettings]
```

domsettings が無くても自分のプラグインは動かなければいけません。
API が取れなければ**自前の既定値**で動いてください。

### 2. onEnable で登録する

```java
import net.domcraft.domsettings.api.*;

private DomSettingsApi settings;   // 取れなければ null のまま

@Override
public void onEnable() {
    if (Bukkit.getPluginManager().isPluginEnabled("domsettings")) {
        settings = DomSettings.api();                 // Bukkit.getServicesManager().load(DomSettingsApi.class) でも可
    }
    if (settings != null) {
        settings.register(SettingDefinition.builder("domauction:announce")
                .owner(getName())                     // どのプラグインの設定か（GUI の説明に出る）
                .displayName("オークションの出品通知")
                .description("誰かが出品したときにチャットへ流します。")
                .category(SettingCategory.NOTIFY)     // チャット/通知/表示/町/操作/その他
                .defaultValue(true)                   // 未設定のときの値
                .permission(null)                     // 権限を書くと、その権限の人にだけ GUI に出る
                .order(10)                            // 同じ分類の中の並び順（小さいほど前）
                .build());
    }
}

@Override
public void onDisable() {
    if (settings != null) {
        settings.unregisterAll(getName());            // plugman reload のときに二重登録にならないように
    }
}
```

キーは `プラグイン名:項目名` を推奨します。使えるのは `a-z 0-9 _ - : .` の **64 文字まで**
（大文字は小文字に畳まれます）。

### 3. 読む

```java
// 登録済みのキーを読む。オンラインの人はキャッシュから即答（DB を待たない）
boolean announce = settings.get(uuid, "domauction:announce");

// domsettings が無いかもしれない経路
boolean announce = (settings == null)
        ? true                                              // 自前の既定値
        : settings.getOrDefault(uuid, "domauction:announce", true);
```

- `get()` は**未登録のキーだと `UnknownSettingException`** を投げます。
  黙って false を返さないのは、「設定が効いていない」のか「キーを間違えた」のかを
  区別できるようにするためです
- `getOrDefault()` は未登録でも落ちず fallback を返し、警告を1度だけログに出します
- オフラインでキャッシュに載っていない人は**既定値**が返ります。実値が要るときは
  `settings.loadAsync(uuid).thenAccept(...)` してから読んでください

### 4. 書く

```java
settings.set(uuid, "domauction:announce", false);   // キャッシュは即。保存は非同期
boolean now = settings.toggle(uuid, "domauction:announce");
settings.reset(uuid, "domauction:announce");        // 保存を消して既定値に戻す
```

保存に失敗した書き込みは再試行キューに積まれ、`database.retry-interval-seconds` ごとに書き直されます。
たまり具合は `/settings info` で見られます。

## コマンド

| コマンド | 権限 | 何をするか |
|---|---|---|
| `/settings` | `domsettings.use`（既定 true） | GUI を開く。**プレイヤー専用**（コンソールからは開けません） |
| `/settings list` | 同上 | 登録されている設定を分類ごとに一覧 |
| `/settings info` | 同上 | 保存先・登録件数・キャッシュ人数・未保存の件数 |
| `/settings get <player> <key>` | `domsettings.admin` | 他人の値を見る（オンライン名か UUID） |
| `/settings set <player> <key> <true\|false>` | `domsettings.admin` | 他人の値を変える |
| `/settings reset <player> <key>` | `domsettings.admin` | 既定値に戻す |
| `/settings selftest` | `domsettings.admin` | 自己検査（30 項目）を走らせる |
| `/settings reload` | `domsettings.admin` | config.yml の読み直し（保存先の変更は再読込が必要） |

エイリアス: `/domsettings` `/dset`

## GUI

```
 行0 (0-8)     分類タブ。項目が1つ以上ある分類だけ出る
 行1-4 (9-44)  設定項目。1ページ 36 件
 行5           45=前ページ / 49=閉じる / 53=次ページ
```

- ON = **緑のガラス板**、OFF = **灰色のガラス板**。定義で `icon(Material)` を指定すると
  そのアイテムになり、ON/OFF は表示名の色と説明の「現在: ON/OFF」で表します
- クリックでその場で切り替わり、押したマスだけ描き直します
- `permission` を付けた項目は、その権限を持つ人にしか出ません（スタッフ用の項目を隠せます）

## 設定（config.yml）

| キー | 既定 | 意味 |
|---|---|---|
| `database.type` | `mysql` | `mysql` / `yaml`（単体サーバー用）/ `memory`（保存しない） |
| `database.host` / `port` / `database` | localhost / 3306 / `minecraft` | 接続先 |
| `database.table` | `player_settings` | テーブル名 |
| `database.username` / `password` | `CHANGE_ME` | **実値は書いていません**。下記参照 |
| `database.fallback` | `memory` | mysql に繋がらなかったときの受け皿 |
| `database.characterEncoding` | `UTF-8` | **`utf8mb4` と書くと接続できません**（JDBC は Java 側の名前を要求する） |
| `database.retry-interval-seconds` | 60 | 保存に失敗した分を書き直す間隔 |
| `selftest.on-start` | true | 起動時に自己検査を走らせる |

### 資格情報

`username` / `password` は **`CHANGE_ME` のまま**にしてあります。
本番では **CookingPlugin の `config.yml` の `database:` と同じ値**を使ってください。
配置する人が手で書き写します（リポジトリにも既定値にも実値を置きません）。

### テーブル

起動時に無ければ自動で作られます。**手で作る必要はありません。**

```sql
CREATE TABLE IF NOT EXISTS player_settings (
  uuid        CHAR(36)     NOT NULL,
  setting_key VARCHAR(64)  NOT NULL,
  value       VARCHAR(255) NOT NULL,
  updated_at  DATETIME     NOT NULL,
  PRIMARY KEY (uuid, setting_key)
) DEFAULT CHARSET=utf8mb4;
```

型が増えても（数値・選択肢）`value` は文字列 1 本なので、テーブルは変わりません。

### DB が落ちたときの挙動

1. 起動時に繋がらない → `database.fallback`（既定 `memory`）に切り替えて **有効化は続行**。
   全員が既定値から始まります。ログに `severe` が出ます。サーバーは止まりません
2. 稼働中に落ちた → 読みは既定値、書きは再試行キューに残り、復旧後に書き直されます
3. `fallback: yaml` にするとローカルに残りますが、**3台で食い違う**ので本番では使いません

## 自己検査

起動時（`selftest.on-start`）と `/settings selftest` で **30 項目**走ります。
実在しないプレイヤー UUID `00000000-0000-0000-0000-0000feedface` の行を作って消すだけで、
実プレイヤーのデータには触れません。見ているのは:

登録できる / キーの大小文字が同一視される / 同内容の再登録は無視される /
内容の違う重複登録を拒否する / 不正な文字と 64 文字超のキーを弾く /
未登録キーの `get`・`set` が例外になる / `getOrDefault` が fallback を返す /
未設定なら既定値が返る / `set` 直後にキャッシュから新しい値が読める /
キャッシュを捨てて読み直しても同じ値 / 保存を消すと既定値に戻る /
権限のない項目が GUI に出ない / 分類ごとに振り分けられる /
項目が 9 番スロットから並びタブ行や下段に入らない / 37 件以上が 2 ページに分かれる

## 戻し方

**本番には配置していません。** 開発サーバー（`/opt/minecraft`）にだけ置いてあります。

```bash
# 開発サーバーから外す
screen -S mc-test -X stuff "plugman unload domsettings\n"
mv /opt/minecraft/plugins/domsettings-0.1.0.jar /opt/minecraft/plugins/domsettings-0.1.0.jar.bak-YYYYMMDD
mv /opt/minecraft/plugins/domsettings      /opt/minecraft/plugins/domsettings.bak-YYYYMMDD
```

- **他のプラグインは一切変更していません。** domsettings を外しても、
  どのプラグインの動きも変わりません（まだ誰も API を使っていないため）
- 保存したデータを消したいときは `DROP TABLE player_settings;`。
  このテーブルは domsettings 以外どこからも参照されていません
- 検証に使った開発 DB のスキーマ `domsettings_dev` とユーザー `dsettings_dev` は
  **作業後に削除済み**です。いまの開発サーバーは `database.type: yaml`
  （`plugins/domsettings/settings.yml`）で動いています
