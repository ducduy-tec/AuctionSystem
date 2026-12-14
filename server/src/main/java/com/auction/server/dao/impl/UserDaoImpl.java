package com.auction.server.dao.impl;

import com.auction.common.exception.DataAccessException;
import com.auction.common.model.user.Admin;
import com.auction.common.model.user.Bidder;
import com.auction.common.model.user.Seller;
import com.auction.common.model.user.User;
import com.auction.server.dao.UserDao;
import com.auction.server.pattern.singleton.DatabaseConnection;

import java.sql.*;
import java.util.ArrayList;
import java.util.List;

public class UserDaoImpl implements UserDao {

    private static final String INSERT_SQL =
            "INSERT INTO users (username, password_hash, full_name, email, role, extra_info) " +
            "VALUES (?, ?, ?, ?, ?, ?)";
    private static final String SELECT_BY_ID_SQL       = "SELECT * FROM users WHERE id = ?";
    private static final String SELECT_BY_USERNAME_SQL = "SELECT * FROM users WHERE username = ?";
    private static final String SELECT_ALL_SQL         = "SELECT * FROM users";
    private static final String UPDATE_SQL =
            "UPDATE users SET username = ?, password_hash = ?, full_name = ?, email = ?, " +
            "role = ?, extra_info = ? WHERE id = ?";
    private static final String DELETE_SQL = "DELETE FROM users WHERE id = ?";

    @Override
    public void insert(User user) throws DataAccessException {
        try (Connection conn = DatabaseConnection.getInstance().getConnection();
             PreparedStatement ps = conn.prepareStatement(INSERT_SQL)) {
            ps.setString(1, user.getUsername());
            ps.setString(2, user.getPasswordHash());
            ps.setString(3, user.getFullName());
            ps.setString(4, user.getEmail());
            ps.setString(5, user.getRole());
            ps.setString(6, toExtraInfo(user));
            ps.executeUpdate();

            try (Statement st = conn.createStatement();
                 ResultSet keys = st.executeQuery("SELECT last_insert_rowid()")) {
                if (keys.next()) {
                    user.setId(String.valueOf(keys.getLong(1)));
                }
            }
        } catch (SQLException e) {
            throw new DataAccessException("Không thể thêm người dùng: " + user.getUsername(), e);
        }
    }

    @Override
    public User findById(String id) throws DataAccessException {
        try (Connection conn = DatabaseConnection.getInstance().getConnection()) {
            return findById(conn, id);
        } catch (SQLException e) {
            throw new DataAccessException("Cannot read User: " + id, e);
        }
    }

    public User findById(Connection conn, String id) {
        try (PreparedStatement ps = conn.prepareStatement(SELECT_BY_ID_SQL)) {
            ps.setString(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? mapRow(rs) : null;
            }
        } catch (SQLException e) {
            throw new DataAccessException("Không thể tìm người dùng có id = " + id, e);
        }
    }

    @Override
    public User findByUsername(String username) throws DataAccessException {
        try (Connection conn = DatabaseConnection.getInstance().getConnection();
             PreparedStatement ps = conn.prepareStatement(SELECT_BY_USERNAME_SQL)) {
            ps.setString(1, username);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? mapRow(rs) : null;
            }
        } catch (SQLException e) {
            throw new DataAccessException("Không thể tìm người dùng: " + username, e);
        }
    }

    @Override
    public List<User> findAll() throws DataAccessException {
        List<User> users = new ArrayList<>();
        try (Connection conn = DatabaseConnection.getInstance().getConnection();
             PreparedStatement ps = conn.prepareStatement(SELECT_ALL_SQL);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) users.add(mapRow(rs));
            return users;
        } catch (SQLException e) {
            throw new DataAccessException("Không thể lấy danh sách người dùng", e);
        }
    }

    @Override
    public void update(User user) throws DataAccessException {
        try (Connection conn = DatabaseConnection.getInstance().getConnection();
             PreparedStatement ps = conn.prepareStatement(UPDATE_SQL)) {
            ps.setString(1, user.getUsername());
            ps.setString(2, user.getPasswordHash());
            ps.setString(3, user.getFullName());
            ps.setString(4, user.getEmail());
            ps.setString(5, user.getRole());
            ps.setString(6, toExtraInfo(user));
            ps.setString(7, user.getId());
            if (ps.executeUpdate() == 0) {
                throw new DataAccessException("Không tìm thấy người dùng có id = " + user.getId());
            }
        } catch (SQLException e) {
            throw new DataAccessException("Không thể cập nhật người dùng id = " + user.getId(), e);
        }
    }

    @Override
    public void delete(String id) throws DataAccessException {
        try (Connection conn = DatabaseConnection.getInstance().getConnection();
             PreparedStatement ps = conn.prepareStatement(DELETE_SQL)) {
            ps.setString(1, id);
            if (ps.executeUpdate() == 0) {
                throw new DataAccessException("Không tìm thấy người dùng có id = " + id);
            }
        } catch (SQLException e) {
            throw new DataAccessException("Không thể xóa người dùng id = " + id, e);
        }
    }

    private String toExtraInfo(User user) {
        return switch (user) {
            case Bidder b  -> "balance=" + b.getBalance() + ";address=" + b.getShippingAddress();
            case Seller s  -> "rating=" + s.getRating() + ";bank=" + s.getBankAccountNumber();
            case Admin a   -> "permissionLevel=" + a.getPermissionLevel();
            default        -> "";
        };
    }

    private User mapRow(ResultSet rs) throws SQLException {
        String id           = String.valueOf(rs.getLong("id"));
        String username     = rs.getString("username");
        String passwordHash = rs.getString("password_hash");
        String fullName     = rs.getString("full_name");
        String email        = rs.getString("email");
        String role         = rs.getString("role");
        String extra        = rs.getString("extra_info");

        return switch (role) {
            case "BIDDER" -> {
                double balance  = parseDouble(parseExtra(extra, "balance"));
                String address  = parseExtra(extra, "address");
                yield new Bidder(id, username, passwordHash, fullName, email, balance, address);
            }
            case "SELLER" -> {
                String bank = parseExtra(extra, "bank");
                Seller s = new Seller(id, username, passwordHash, fullName, email, bank);
                s.setRating(parseDouble(parseExtra(extra, "rating")));
                yield s;
            }
            case "ADMIN" -> {
                int level = parseInt(parseExtra(extra, "permissionLevel"));
                yield new Admin(id, username, passwordHash, fullName, email, level);
            }
            default -> throw new SQLException("Role không hợp lệ trong database: " + role);
        };
    }

    private String parseExtra(String extra, String key) {
        if (extra == null) return "";
        for (String pair : extra.split(";")) {
            String[] kv = pair.split("=", 2);
            if (kv.length == 2 && kv[0].equals(key)) return kv[1];
        }
        return "";
    }

    private int parseInt(String s) {
        try { return Integer.parseInt(s); } catch (NumberFormatException e) { return 0; }
    }

    private double parseDouble(String s) {
        try { return Double.parseDouble(s); } catch (NumberFormatException e) { return 0.0; }
    }
}
