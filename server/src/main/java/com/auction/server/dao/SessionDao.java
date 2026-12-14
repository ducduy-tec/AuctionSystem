package com.auction.server.dao;

import com.auction.common.exception.DataAccessException;
import com.auction.server.pattern.singleton.DatabaseConnection;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.SQLException;
import java.time.Duration;
import java.util.HexFormat;
import java.util.UUID;

public class SessionDao {
    private static final long LIFETIME_MS = Duration.ofHours(12).toMillis();

    public String issue(String userId) {
        String token = UUID.randomUUID().toString();
        long now = System.currentTimeMillis();
        try (var conn = DatabaseConnection.getInstance().getConnection();
             var purge = conn.prepareStatement("DELETE FROM websocket_sessions WHERE expires_at <= ?");
             var insert = conn.prepareStatement(
                     "INSERT INTO websocket_sessions(token_hash, user_id, expires_at) VALUES (?, ?, ?)")) {
            purge.setLong(1, now);
            purge.executeUpdate();
            insert.setString(1, digest(token));
            insert.setString(2, userId);
            insert.setLong(3, now + LIFETIME_MS);
            insert.executeUpdate();
            return token;
        } catch (SQLException e) {
            throw new DataAccessException("Không thể cấp phiên kết nối", e);
        }
    }

    public String userId(String token) {
        try (var conn = DatabaseConnection.getInstance().getConnection();
             var query = conn.prepareStatement(
                     "SELECT user_id FROM websocket_sessions WHERE token_hash = ? AND expires_at > ?")) {
            query.setString(1, digest(token));
            query.setLong(2, System.currentTimeMillis());
            try (var result = query.executeQuery()) {
                return result.next() ? result.getString(1) : null;
            }
        } catch (SQLException e) {
            throw new DataAccessException("Không thể khôi phục phiên kết nối", e);
        }
    }

    public void revoke(String token) {
        try (var conn = DatabaseConnection.getInstance().getConnection();
             var delete = conn.prepareStatement("DELETE FROM websocket_sessions WHERE token_hash = ?")) {
            delete.setString(1, digest(token));
            delete.executeUpdate();
        } catch (SQLException e) {
            throw new DataAccessException("Không thể thu hồi phiên kết nối", e);
        }
    }

    private static String digest(String token) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(token.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
