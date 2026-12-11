package com.auction.server.service;

import com.auction.common.exception.AuthenticationException;
import com.auction.common.model.user.Admin;
import com.auction.common.model.user.Bidder;
import com.auction.common.model.user.Seller;
import com.auction.common.model.user.User;
import com.auction.common.util.PasswordUtil;
import com.auction.server.dao.UserDao;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.List;

public final class AccountService {
    private final UserDao userDao;

    public AccountService(UserDao userDao) {
        this.userDao = userDao;
    }

    public synchronized User register(String username, String password, String email, String role) {
        if (password.length() < 6 || !email.contains("@")) throw new IllegalArgumentException("Email hoặc mật khẩu không hợp lệ.");
        if ("admin".equalsIgnoreCase(username) || userDao.findByUsername(username) != null) {
            throw new IllegalArgumentException("Tên đăng nhập đã được sử dụng.");
        }
        String hash = PasswordUtil.hash(password);
        User user = switch (role) {
            case "SELLER" -> new Seller(null, username, hash, username, email, "");
            case "BIDDER" -> new Bidder(null, username, hash, username, email, 0, "");
            default -> throw new IllegalArgumentException("Vai trò không hợp lệ.");
        };
        userDao.insert(user);
        return user;
    }

    public synchronized User login(String username, String password) {
        User user = userDao.findByUsername(username);
        String initialPassword = System.getenv("AUCTION_ADMIN_PASSWORD");
        if (user == null && "admin".equals(username) && initialPassword != null && !initialPassword.isBlank()
                && MessageDigest.isEqual(initialPassword.getBytes(StandardCharsets.UTF_8), password.getBytes(StandardCharsets.UTF_8))) {
            user = new Admin(null, username, PasswordUtil.hash(password), "Admin", "", 1);
            userDao.insert(user);
        }
        byte[] inputHash = PasswordUtil.hash(password).getBytes(StandardCharsets.UTF_8);
        if (user == null || !MessageDigest.isEqual(inputHash, user.getPasswordHash().getBytes(StandardCharsets.UTF_8))) {
            throw new AuthenticationException("Tên đăng nhập hoặc mật khẩu không đúng.");
        }
        return user;
    }

    public List<User> listUsers() {
        return userDao.findAll();
    }
}
