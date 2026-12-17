package net.domcraft.domsettings.storage;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.Plugin;

import java.io.File;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.locks.ReentrantLock;

/**
 * 1ファイルに全員分を書く保存先。開発サーバーや単体テスト用。
 *
 * <p><b>本番では使わないでください。</b> hub / Main / Sigen がそれぞれ別のファイルを持つので、
 * 設定が鯖ごとに食い違います（この土台を作った目的そのものが崩れます）。</p>
 */
public class YamlSettingsStorage implements SettingsStorage {

    private final Plugin plugin;
    private final File file;
    private final ReentrantLock lock = new ReentrantLock();
    private YamlConfiguration yaml;

    public YamlSettingsStorage(Plugin plugin, String fileName) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), fileName);
    }

    @Override
    public boolean init() {
        lock.lock();
        try {
            if (!plugin.getDataFolder().exists() && !plugin.getDataFolder().mkdirs()) {
                plugin.getLogger().warning("データフォルダを作れませんでした: " + plugin.getDataFolder());
                return false;
            }
            if (!file.exists()) {
                try {
                    if (!file.createNewFile()) {
                        plugin.getLogger().warning("設定保存ファイルを作れませんでした: " + file);
                        return false;
                    }
                } catch (IOException e) {
                    plugin.getLogger().warning("設定保存ファイルを作れませんでした: " + e.getMessage());
                    return false;
                }
            }
            yaml = YamlConfiguration.loadConfiguration(file);
            return true;
        } finally {
            lock.unlock();
        }
    }

    @Override
    public Map<String, String> load(UUID uuid) {
        lock.lock();
        try {
            Map<String, String> out = new HashMap<>();
            if (yaml == null) {
                return out;
            }
            ConfigurationSection sec = yaml.getConfigurationSection(uuid.toString());
            if (sec == null) {
                return out;
            }
            for (String key : sec.getKeys(false)) {
                // キーに '.' が入るとネストとして扱われるので、保存時に '__' へ逃がしてある
                out.put(unescape(key), String.valueOf(sec.get(key)));
            }
            return out;
        } finally {
            lock.unlock();
        }
    }

    @Override
    public boolean save(UUID uuid, String key, String value) {
        lock.lock();
        try {
            if (yaml == null) {
                return false;
            }
            yaml.set(uuid + "." + escape(key), value);
            return flush();
        } finally {
            lock.unlock();
        }
    }

    @Override
    public boolean delete(UUID uuid, String key) {
        lock.lock();
        try {
            if (yaml == null) {
                return false;
            }
            yaml.set(uuid + "." + escape(key), null);
            return flush();
        } finally {
            lock.unlock();
        }
    }

    private boolean flush() {
        try {
            yaml.save(file);
            return true;
        } catch (IOException e) {
            plugin.getLogger().warning("設定を保存できませんでした: " + e.getMessage());
            return false;
        }
    }

    private static String escape(String key) {
        return key.replace(".", "__");
    }

    private static String unescape(String key) {
        return key.replace("__", ".");
    }

    @Override
    public void close() {
        lock.lock();
        try {
            if (yaml != null) {
                flush();
            }
        } finally {
            lock.unlock();
        }
    }

    @Override
    public String describe() {
        return "yaml（" + file.getName() + "・このサーバー内でのみ共有）";
    }
}
