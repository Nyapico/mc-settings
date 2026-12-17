package net.domcraft.domsettings.storage;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * どこにも書かない保存先。DB に繋がらなかったときの既定のフォールバックです。
 *
 * <p>「サーバーを壊さない」ことだけを担保します。その場の変更は効きますが、
 * 再起動で消えて既定値に戻ります。ローカルに書き残して 3 台で食い違うより、
 * 全員が既定値に戻るほうが原因を追いやすいので、こちらを既定にしています。
 * 開発サーバーなどで残したいときは config の <code>database.fallback: yaml</code>。</p>
 */
public class MemorySettingsStorage implements SettingsStorage {

    private final Map<UUID, Map<String, String>> data = new ConcurrentHashMap<>();

    @Override
    public boolean init() {
        return true;
    }

    @Override
    public Map<String, String> load(UUID uuid) {
        Map<String, String> m = data.get(uuid);
        return m == null ? new HashMap<>() : new HashMap<>(m);
    }

    @Override
    public boolean save(UUID uuid, String key, String value) {
        data.computeIfAbsent(uuid, k -> new ConcurrentHashMap<>()).put(key, value);
        return true;
    }

    @Override
    public boolean delete(UUID uuid, String key) {
        Map<String, String> m = data.get(uuid);
        if (m != null) {
            m.remove(key);
        }
        return true;
    }

    @Override
    public void close() {
        data.clear();
    }

    @Override
    public String describe() {
        return "memory（保存しません。再起動で既定値に戻ります）";
    }
}
