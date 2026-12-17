package net.domcraft.domsettings.storage;

import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.plugin.Plugin;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 本番の保存先。hub / Main / Sigen が同じ DB の同じテーブルを見るので、設定は鯖をまたいで共有されます。
 *
 * <pre>
 * player_settings(
 *   uuid        CHAR(36)     NOT NULL,
 *   setting_key VARCHAR(64)  NOT NULL,
 *   value       VARCHAR(255) NOT NULL,
 *   updated_at  DATETIME     NOT NULL,
 *   PRIMARY KEY (uuid, setting_key)
 * )
 * </pre>
 *
 * <p>コネクションは使い回します（CookingPlugin と同じ簡易プール）。
 * characterEncoding は <b>UTF-8</b>。MySQL 側の名前 utf8mb4 を書くと
 * 「Unsupported character encoding」で接続できません。</p>
 */
public class MySqlSettingsStorage implements SettingsStorage {

    private static final int MAX_POOL_SIZE = 3;

    private final Plugin plugin;
    private final String url;
    private final String username;
    private final String password;
    private final String table;

    private final Deque<Connection> pool = new ArrayDeque<>();
    private volatile boolean closed = false;

    public MySqlSettingsStorage(Plugin plugin) {
        this.plugin = plugin;
        FileConfiguration config = plugin.getConfig();
        String host = config.getString("database.host", "localhost");
        int port = config.getInt("database.port", 3306);
        String db = config.getString("database.database", "minecraft");
        this.table = sanitizeTableName(config.getString("database.table", "player_settings"));

        boolean useSsl = config.getBoolean("database.useSSL", false);
        boolean allowPublicKeyRetrieval = config.getBoolean("database.allowPublicKeyRetrieval", true);
        // JDBC は Java 側の名前を要求する。utf8mb4 と書くと接続できない（既知の罠）
        String charset = config.getString("database.characterEncoding", "UTF-8");
        String timezone = config.getString("database.serverTimezone", "Asia/Tokyo");

        this.url = "jdbc:mysql://" + host + ":" + port + "/" + db
                + "?useSSL=" + useSsl
                + "&allowPublicKeyRetrieval=" + allowPublicKeyRetrieval
                + "&useUnicode=true"
                + "&characterEncoding=" + charset
                + "&serverTimezone=" + timezone
                + "&connectTimeout=" + config.getInt("database.connect-timeout-ms", 5000)
                + "&socketTimeout=" + config.getInt("database.socket-timeout-ms", 15000);
        this.username = config.getString("database.username", "");
        this.password = config.getString("database.password", "");
    }

    /** テーブル名は識別子なので prepared statement に載せられない。使える文字だけに絞る。 */
    private static String sanitizeTableName(String raw) {
        if (raw == null || !raw.matches("[A-Za-z0-9_]{1,64}")) {
            return "player_settings";
        }
        return raw;
    }

    public String table() {
        return table;
    }

    @Override
    public boolean init() {
        try {
            Class.forName("com.mysql.cj.jdbc.Driver");
        } catch (ClassNotFoundException e) {
            plugin.getLogger().info("MySQL ドライバを明示ロードできませんでした。ServiceLoader に任せます。");
        }

        Connection conn = null;
        try {
            conn = borrow();
            try (Statement stmt = conn.createStatement()) {
                stmt.execute("CREATE TABLE IF NOT EXISTS " + table + " ("
                        + "uuid CHAR(36) NOT NULL, "
                        + "setting_key VARCHAR(64) NOT NULL, "
                        + "value VARCHAR(255) NOT NULL, "
                        + "updated_at DATETIME NOT NULL, "
                        + "PRIMARY KEY (uuid, setting_key)"
                        + ") DEFAULT CHARSET=utf8mb4");
            }
            return true;
        } catch (SQLException e) {
            plugin.getLogger().severe("DB に接続できませんでした: " + e.getMessage());
            return false;
        } finally {
            release(conn);
        }
    }

    @Override
    public Map<String, String> load(UUID uuid) {
        Connection conn = null;
        try {
            conn = borrow();
            try (PreparedStatement ps = conn.prepareStatement(
                    "SELECT setting_key, value FROM " + table + " WHERE uuid = ?")) {
                ps.setString(1, uuid.toString());
                try (ResultSet rs = ps.executeQuery()) {
                    Map<String, String> out = new HashMap<>();
                    while (rs.next()) {
                        out.put(rs.getString(1), rs.getString(2));
                    }
                    return out;
                }
            }
        } catch (SQLException e) {
            plugin.getLogger().warning("設定の読み込みに失敗しました（" + uuid + "）: " + e.getMessage());
            return null;
        } finally {
            release(conn);
        }
    }

    @Override
    public boolean save(UUID uuid, String key, String value) {
        Connection conn = null;
        try {
            conn = borrow();
            try (PreparedStatement ps = conn.prepareStatement(
                    "INSERT INTO " + table + " (uuid, setting_key, value, updated_at) "
                            + "VALUES (?, ?, ?, NOW()) "
                            + "ON DUPLICATE KEY UPDATE value = VALUES(value), updated_at = NOW()")) {
                ps.setString(1, uuid.toString());
                ps.setString(2, key);
                ps.setString(3, value);
                ps.executeUpdate();
            }
            return true;
        } catch (SQLException e) {
            plugin.getLogger().warning("設定の保存に失敗しました（" + uuid + " / " + key + "）: " + e.getMessage());
            return false;
        } finally {
            release(conn);
        }
    }

    @Override
    public boolean delete(UUID uuid, String key) {
        Connection conn = null;
        try {
            conn = borrow();
            try (PreparedStatement ps = conn.prepareStatement(
                    "DELETE FROM " + table + " WHERE uuid = ? AND setting_key = ?")) {
                ps.setString(1, uuid.toString());
                ps.setString(2, key);
                ps.executeUpdate();
            }
            return true;
        } catch (SQLException e) {
            plugin.getLogger().warning("設定の削除に失敗しました（" + uuid + " / " + key + "）: " + e.getMessage());
            return false;
        } finally {
            release(conn);
        }
    }

    // ------------------------------------------------------------------
    // 簡易コネクションプール
    // ------------------------------------------------------------------

    private Connection borrow() throws SQLException {
        while (true) {
            Connection conn;
            synchronized (pool) {
                conn = pool.pollFirst();
            }
            if (conn == null) {
                break;
            }
            try {
                if (conn.isValid(1)) {
                    return conn;
                }
            } catch (SQLException ignored) {
                // 検証に失敗したものは捨てて開き直す
            }
            closeQuietly(conn);
        }
        return DriverManager.getConnection(url, username, password);
    }

    private void release(Connection conn) {
        if (conn == null) {
            return;
        }
        try {
            if (conn.isClosed()) {
                return;
            }
            conn.setAutoCommit(true);
        } catch (SQLException e) {
            closeQuietly(conn);
            return;
        }
        synchronized (pool) {
            if (!closed && pool.size() < MAX_POOL_SIZE) {
                pool.addFirst(conn);
                return;
            }
        }
        closeQuietly(conn);
    }

    private void closeQuietly(Connection conn) {
        try {
            conn.close();
        } catch (SQLException ignored) {
            // 閉じられないものは放っておくしかない
        }
    }

    @Override
    public void close() {
        closed = true;
        List<Connection> remaining;
        synchronized (pool) {
            remaining = new ArrayList<>(pool);
            pool.clear();
        }
        for (Connection conn : remaining) {
            closeQuietly(conn);
        }
    }

    @Override
    public String describe() {
        // URL には資格情報を含めない（ホストと DB 名だけ出す）
        int q = url.indexOf('?');
        return "mysql（" + (q > 0 ? url.substring(0, q) : url) + " / " + table + "）";
    }
}
