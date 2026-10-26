package com.auction.server.pattern.singleton;

import com.auction.common.exception.DataAccessException;
import org.sqlite.SQLiteDataSource;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;

/**
 * Singleton quản lý kết nối SQLite cho toàn bộ server.
 * Sử dụng SQLiteDataSource để tương thích try-with-resources.
 */
public class DatabaseConnection {

    private static final String DB_URL = "jdbc:sqlite:auction.db";
    private static volatile DatabaseConnection instance;
    private final SQLiteDataSource dataSource;

    private DatabaseConnection() {
        dataSource = new SQLiteDataSource();
        dataSource.setUrl(DB_URL);
        initSchema();
    }

    public static DatabaseConnection getInstance() {
        if (instance == null) {
            synchronized (DatabaseConnection.class) {
                if (instance == null) {
                    instance = new DatabaseConnection();
                }
            }
        }
        return instance;
    }

    public Connection getConnection() throws SQLException {
        return dataSource.getConnection();
    }

    /** Chạy schema.sql khi khởi động lần đầu. */
    private void initSchema() {
        try (InputStream is = getClass().getResourceAsStream("/schema.sql")) {
            if (is == null) return;
            String sql = new String(is.readAllBytes(), StandardCharsets.UTF_8);
            try (Connection conn = dataSource.getConnection();
                 Statement stmt = conn.createStatement()) {
                for (String statement : sql.split(";")) {
                    String trimmed = statement.trim();
                    if (!trimmed.isEmpty()) {
                        stmt.execute(trimmed);
                    }
                }
            }
        } catch (IOException | SQLException e) {
            throw new DataAccessException("Không thể khởi tạo schema database", e);
        }
    }
}
