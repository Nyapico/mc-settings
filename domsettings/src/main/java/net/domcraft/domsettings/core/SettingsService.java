package net.domcraft.domsettings.core;

import net.domcraft.domsettings.api.DomSettingsApi;
import net.domcraft.domsettings.api.SettingCategory;
import net.domcraft.domsettings.api.SettingDefinition;
import net.domcraft.domsettings.api.UnknownSettingException;
import net.domcraft.domsettings.storage.SettingsStorage;
import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * API の実装。登録簿・キャッシュ・保存キューをまとめて持ちます。
 *
 * <p>読み（{@link #get}）はキャッシュだけを見るので DB を待ちません。
 * 書き（{@link #set}）はキャッシュを即更新してから非同期に保存します。
 * 保存に失敗した分は再試行キューに残り、{@code retry-interval-seconds} ごとに書き直します。</p>
 */
public class SettingsService implements DomSettingsApi {

    private final Plugin plugin;
    private final SettingsStorage storage;
    private final boolean storageHealthy;

    /** キー -> 定義。登録順を保つ必要はない（GUI は category + order で並べる）。 */
    private final Map<String, SettingDefinition> registry = new ConcurrentHashMap<>();

    /** UUID -> (キー -> 値)。オンラインの人はここから即答する。 */
    private final Map<UUID, Map<String, String>> cache = new ConcurrentHashMap<>();

    /** 保存に失敗した書き込み。接続が戻ったら書き直す。 */
    private final ConcurrentLinkedQueue<PendingWrite> retryQueue = new ConcurrentLinkedQueue<>();

    /** 未登録キーの警告を1キーにつき1回だけ出すための記録。 */
    private final Set<String> warnedUnknownKeys = ConcurrentHashMap.newKeySet();

    private final AtomicInteger saveFailures = new AtomicInteger();

    public SettingsService(Plugin plugin, SettingsStorage storage, boolean storageHealthy) {
        this.plugin = plugin;
        this.storage = storage;
        this.storageHealthy = storageHealthy;
    }

    public SettingsStorage storage() {
        return storage;
    }

    public boolean isStorageHealthy() {
        return storageHealthy;
    }

    public int pendingWrites() {
        return retryQueue.size();
    }

    public int saveFailureCount() {
        return saveFailures.get();
    }

    // ------------------------------------------------------------------
    // 登録
    // ------------------------------------------------------------------

    @Override
    public void register(SettingDefinition definition) {
        Objects.requireNonNull(definition, "definition");
        SettingDefinition existing = registry.get(definition.key());
        if (existing != null) {
            if (sameDefinition(existing, definition)) {
                return; // まったく同じ再登録は黙って無視（reload で二重に呼ばれても困らないように）
            }
            throw new IllegalStateException("domsettings: 設定キー " + definition.key()
                    + " は既に " + existing.owner() + " が別の内容で登録しています"
                    + "（後勝ちにすると既定値がどちらか分からなくなるため拒否します）");
        }
        registry.put(definition.key(), definition);
        plugin.getLogger().info("設定を登録: " + definition.key()
                + "（" + definition.owner() + " / " + definition.category().displayName()
                + " / 既定 " + definition.defaultValue() + "）");
    }

    private static boolean sameDefinition(SettingDefinition a, SettingDefinition b) {
        return a.owner().equals(b.owner())
                && a.displayName().equals(b.displayName())
                && a.type() == b.type()
                && a.defaultValue() == b.defaultValue()
                && a.category() == b.category()
                && Objects.equals(a.permission(), b.permission());
    }

    @Override
    public boolean unregister(String key) {
        return registry.remove(SettingDefinition.normalizeKey(key)) != null;
    }

    @Override
    public int unregisterAll(String ownerPluginName) {
        if (ownerPluginName == null) {
            return 0;
        }
        int removed = 0;
        for (Map.Entry<String, SettingDefinition> e : new ArrayList<>(registry.entrySet())) {
            if (ownerPluginName.equalsIgnoreCase(e.getValue().owner())) {
                registry.remove(e.getKey());
                removed++;
            }
        }
        return removed;
    }

    @Override
    public boolean isRegistered(String key) {
        try {
            return registry.containsKey(SettingDefinition.normalizeKey(key));
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    @Override
    public SettingDefinition definition(String key) {
        try {
            return registry.get(SettingDefinition.normalizeKey(key));
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    @Override
    public Collection<SettingDefinition> definitions() {
        return Collections.unmodifiableCollection(registry.values());
    }

    @Override
    public List<SettingDefinition> definitions(SettingCategory category) {
        List<SettingDefinition> out = new ArrayList<>();
        for (SettingDefinition d : registry.values()) {
            if (d.category() == category) {
                out.add(d);
            }
        }
        out.sort(Comparator.comparingInt(SettingDefinition::order)
                .thenComparing(SettingDefinition::displayName)
                .thenComparing(SettingDefinition::key));
        return out;
    }

    // ------------------------------------------------------------------
    // 読み
    // ------------------------------------------------------------------

    private SettingDefinition require(String key) {
        String norm;
        try {
            norm = SettingDefinition.normalizeKey(key);
        } catch (IllegalArgumentException e) {
            throw new UnknownSettingException(String.valueOf(key));
        }
        SettingDefinition def = registry.get(norm);
        if (def == null) {
            throw new UnknownSettingException(norm);
        }
        return def;
    }

    @Override
    public boolean get(UUID uuid, String key) {
        SettingDefinition def = require(key);
        return readCached(uuid, def);
    }

    private boolean readCached(UUID uuid, SettingDefinition def) {
        Map<String, String> m = cache.get(uuid);
        if (m == null) {
            return def.defaultValue();
        }
        String raw = m.get(def.key());
        if (raw == null) {
            return def.defaultValue();
        }
        return parseBoolean(raw, def.defaultValue());
    }

    @Override
    public boolean getOrDefault(UUID uuid, String key, boolean fallback) {
        String norm;
        try {
            norm = SettingDefinition.normalizeKey(key);
        } catch (IllegalArgumentException e) {
            return fallback;
        }
        SettingDefinition def = registry.get(norm);
        if (def == null) {
            if (warnedUnknownKeys.add(norm)) {
                plugin.getLogger().warning("未登録の設定キーが読まれました: " + norm
                        + "（fallback=" + fallback + " を返します。register() を確認してください）");
            }
            return fallback;
        }
        return readCached(uuid, def);
    }

    @Override
    public boolean isCached(UUID uuid) {
        return cache.containsKey(uuid);
    }

    public static boolean parseBoolean(String raw, boolean fallback) {
        if (raw == null) {
            return fallback;
        }
        String v = raw.trim().toLowerCase(java.util.Locale.ROOT);
        switch (v) {
            case "true":
            case "1":
            case "on":
            case "yes":
                return true;
            case "false":
            case "0":
            case "off":
            case "no":
                return false;
            default:
                return fallback;
        }
    }

    // ------------------------------------------------------------------
    // 書き
    // ------------------------------------------------------------------

    @Override
    public void set(UUID uuid, String key, boolean value) {
        SettingDefinition def = require(key);
        // キャッシュは即。GUI がクリック直後に正しい色を出せるのはこれのおかげ
        cache.computeIfAbsent(uuid, k -> new ConcurrentHashMap<>()).put(def.key(), String.valueOf(value));
        writeAsync(new PendingWrite(uuid, def.key(), String.valueOf(value), false));
    }

    @Override
    public boolean toggle(UUID uuid, String key) {
        SettingDefinition def = require(key);
        boolean next = !readCached(uuid, def);
        set(uuid, def.key(), next);
        return next;
    }

    @Override
    public void reset(UUID uuid, String key) {
        SettingDefinition def = require(key);
        Map<String, String> m = cache.get(uuid);
        if (m != null) {
            m.remove(def.key());
        }
        writeAsync(new PendingWrite(uuid, def.key(), null, true));
    }

    private void writeAsync(PendingWrite write) {
        if (!plugin.isEnabled()) {
            // 無効化の最中（plugman unload / シャットダウン）はスケジューラを使えないので同期で書く
            applyWrite(write);
            return;
        }
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> applyWrite(write));
    }

    /** 実際にストレージへ書く。失敗したら再試行キューへ。非同期スレッドから呼ばれる。 */
    private void applyWrite(PendingWrite write) {
        boolean ok = write.delete
                ? storage.delete(write.uuid, write.key)
                : storage.save(write.uuid, write.key, write.value);
        if (!ok) {
            saveFailures.incrementAndGet();
            retryQueue.add(write);
        }
    }

    /**
     * 再試行キューを1周ぶん流します。非同期スレッドから呼んでください。
     *
     * @return 書けた件数
     */
    public int drainRetryQueue() {
        int done = 0;
        int size = retryQueue.size();
        for (int i = 0; i < size; i++) {
            PendingWrite w = retryQueue.poll();
            if (w == null) {
                break;
            }
            boolean ok = w.delete ? storage.delete(w.uuid, w.key) : storage.save(w.uuid, w.key, w.value);
            if (ok) {
                done++;
            } else {
                retryQueue.add(w); // まだ駄目。次の周回で
                break;             // 1件落ちるなら残りも落ちる。DB を叩き続けない
            }
        }
        return done;
    }

    // ------------------------------------------------------------------
    // 読み込み / 破棄
    // ------------------------------------------------------------------

    @Override
    public CompletableFuture<Boolean> loadAsync(UUID uuid) {
        CompletableFuture<Boolean> future = new CompletableFuture<>();
        Runnable job = () -> {
            try {
                Map<String, String> loaded = storage.load(uuid);
                if (loaded == null) {
                    // 読めなかった。キャッシュは作らない（＝既定値で動く）
                    future.complete(false);
                    return;
                }
                cache.put(uuid, new ConcurrentHashMap<>(loaded));
                future.complete(true);
            } catch (Exception e) {
                plugin.getLogger().warning("設定の読み込み中に例外（" + uuid + "）: " + e.getMessage());
                future.complete(false);
            }
        };
        if (plugin.isEnabled()) {
            Bukkit.getScheduler().runTaskAsynchronously(plugin, job);
        } else {
            job.run();
        }
        return future;
    }

    /** 同期版。自己検査とコンソールコマンドからだけ使います（メインスレッドから呼ばないこと）。 */
    public boolean loadBlocking(UUID uuid) {
        Map<String, String> loaded = storage.load(uuid);
        if (loaded == null) {
            return false;
        }
        cache.put(uuid, new ConcurrentHashMap<>(loaded));
        return true;
    }

    /** 同期版の書き込み。自己検査からだけ使います。 */
    public boolean setBlocking(UUID uuid, String key, boolean value) {
        SettingDefinition def = require(key);
        cache.computeIfAbsent(uuid, k -> new ConcurrentHashMap<>()).put(def.key(), String.valueOf(value));
        return storage.save(uuid, def.key(), String.valueOf(value));
    }

    /** 同期版の削除。自己検査の後片付け用。 */
    public boolean deleteBlocking(UUID uuid, String key) {
        String norm = SettingDefinition.normalizeKey(key);
        Map<String, String> m = cache.get(uuid);
        if (m != null) {
            m.remove(norm);
        }
        return storage.delete(uuid, norm);
    }

    @Override
    public void invalidate(UUID uuid) {
        cache.remove(uuid);
    }

    public int cachedPlayers() {
        return cache.size();
    }

    public int registeredCount() {
        return registry.size();
    }

    private static final class PendingWrite {
        final UUID uuid;
        final String key;
        final String value;
        final boolean delete;

        PendingWrite(UUID uuid, String key, String value, boolean delete) {
            this.uuid = uuid;
            this.key = key;
            this.value = value;
            this.delete = delete;
        }
    }
}
