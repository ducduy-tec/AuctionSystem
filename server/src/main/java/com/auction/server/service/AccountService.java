package com.auction.server.service;

import com.auction.common.model.user.Admin;
import com.auction.common.model.user.Bidder;
import com.auction.common.model.user.Seller;
import com.auction.common.model.user.User;
import com.auction.server.dao.SessionDao;
import com.auction.server.dao.UserDao;
import com.auction.server.dao.impl.UserDaoImpl;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Objects;
import java.util.UUID;

public class AccountService {
    private final UserDao userDao;
    private final SessionDao sessions = new SessionDao();

    public AccountService() {
        this(new UserDaoImpl());
    }

    AccountService(UserDao userDao) {
        this.userDao = Objects.requireNonNull(userDao, "userDao");
    }

    public String issueSession(User user) {
        return sessions.issue(user.getId());
    }

    public User resume(String token) {
        String userId = token == null ? null : sessions.userId(token);
        return userId == null ? null : userDao.findById(userId);
    }

    public void revoke(String token) {
        if (token != null) sessions.revoke(token);
    }

    public User authenticate(String username, String password) {
        if (username == null || password == null) {
            throw new IllegalArgumentException("Thiếu username hoặc password");
        }
        User user = userDao.findByUsername(username);
        return user != null && verifyPassword(password, user.getPasswordHash()) ? user : null;
    }

    public User register(String username, String password, String role, String fullName, String email) {
        if (username == null || username.isBlank() || password == null || password.isBlank()) {
            throw new IllegalArgumentException("Username và password không được để trống");
        }
        if (userDao.findByUsername(username) != null) {
            throw new IllegalArgumentException("Tên đăng nhập đã tồn tại");
        }
        String normalizedRole = (role == null || role.isBlank()) ? "BIDDER" : role.toUpperCase();
        String id = UUID.randomUUID().toString();
        String hashed = hashSha256(password);
        String safeFullName = (fullName != null) ? fullName : username;
        String safeEmail = (email != null) ? email : username + "@auction.local";

        User newUser = switch (normalizedRole) {
            case "SELLER" -> new Seller(id, username, hashed, safeFullName, safeEmail, safeFullName + " Store");
            case "ADMIN" -> new Admin(id, username, hashed, safeFullName, safeEmail, 1);
            default -> new Bidder(id, username, hashed, safeFullName, safeEmail, 0.0, "");
        };

        userDao.insert(newUser);
        return newUser;
    }

    private boolean verifyPassword(String rawPassword, String storedHash) {
        if (storedHash == null) return false;
        return storedHash.equals(rawPassword) || storedHash.equalsIgnoreCase(hashSha256(rawPassword));
    }

    private String hashSha256(String input) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] hash = md.digest(input.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (byte b : hash) {
                sb.append(String.format("%02x", b));
            }
            return sb.toString();
        } catch (Exception e) {
            return input;
        }
    }
}
