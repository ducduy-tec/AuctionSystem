package com.auction.server.service;

import com.auction.common.exception.AuthenticationException;
import com.auction.common.exception.DataAccessException;
import com.auction.common.model.user.Bidder;
import com.auction.common.model.user.Seller;
import com.auction.common.model.user.User;
import com.auction.server.dao.UserDao;
import com.auction.server.util.PasswordHasher;

import java.util.UUID;

public class AuthService {
    private final UserDao userDao;

    public AuthService(UserDao userDao) {
        this.userDao = userDao;
    }

    /**
     * Logic đăng nhập hệ thống
     */
    public User login(String username, String password) throws AuthenticationException {
        if (username == null || username.trim().isEmpty() || password == null || password.trim().isEmpty()) {
            throw new AuthenticationException("Tên đăng nhập và mật khẩu không được để trống");
        }

        try {
            User user = userDao.findByUsername(username.trim());
            if (user == null) {
                throw new AuthenticationException("Tài khoản không tồn tại");
            }

            if (!PasswordHasher.checkPassword(password, user.getPasswordHash())) {
                throw new AuthenticationException("Mật khẩu không chính xác");
            }

            return user;
        } catch (DataAccessException e) {
            throw new AuthenticationException("Lỗi cơ sở dữ liệu khi đăng nhập: " + e.getMessage(), e);
        }
    }

    /**
     * Logic đăng ký cho Người mua / Đấu giá (Bidder)
     */
    public Bidder registerBidder(String username, String password, String fullName, String email,
                                 double initialBalance, String shippingAddress) throws AuthenticationException {
        validateCommonRegistration(username, password, fullName, email);

        if (initialBalance < 0) {
            throw new AuthenticationException("Số dư khởi tạo không hợp lệ");
        }

        String userId = UUID.randomUUID().toString();
        String hashedPassword = PasswordHasher.hashPassword(password);

        Bidder newBidder = new Bidder(userId, username.trim(), hashedPassword, fullName.trim(),
                email.trim(), initialBalance, shippingAddress);

        try {
            userDao.insert(newBidder);
            return newBidder;
        } catch (DataAccessException e) {
            throw new AuthenticationException("Lỗi cơ sở dữ liệu khi tạo tài khoản: " + e.getMessage(), e);
        }
    }

    /**
     * Logic đăng ký cho Người bán (Seller)
     */
    public Seller registerSeller(String username, String password, String fullName, String email,
                                 String bankAccountNumber) throws AuthenticationException {
        validateCommonRegistration(username, password, fullName, email);

        if (bankAccountNumber == null || bankAccountNumber.trim().isEmpty()) {
            throw new AuthenticationException("Số tài khoản ngân hàng không được để trống");
        }

        String userId = UUID.randomUUID().toString();
        String hashedPassword = PasswordHasher.hashPassword(password);

        Seller newSeller = new Seller(userId, username.trim(), hashedPassword, fullName.trim(),
                email.trim(), bankAccountNumber.trim());

        try {
            userDao.insert(newSeller);
            return newSeller;
        } catch (DataAccessException e) {
            throw new AuthenticationException("Lỗi cơ sở dữ liệu khi tạo tài khoản: " + e.getMessage(), e);
        }
    }

    /**
     * Xác thực hợp lệ thông tin cơ bản
     */
    private void validateCommonRegistration(String username, String password, String fullName, String email)
            throws AuthenticationException {
        if (username == null || username.trim().length() < 3) {
            throw new AuthenticationException("Tên đăng nhập phải có ít nhất 3 ký tự");
        }
        if (password == null || password.length() < 6) {
            throw new AuthenticationException("Mật khẩu phải có ít nhất 6 ký tự");
        }
        if (fullName == null || fullName.trim().isEmpty()) {
            throw new AuthenticationException("Họ và tên không được để trống");
        }
        if (email == null || !email.matches("^[A-Za-z0-9+_.-]+@(.+)$")) {
            throw new AuthenticationException("Định dạng email không hợp lệ");
        }

        try {
            if (userDao.findByUsername(username.trim()) != null) {
                throw new AuthenticationException("Tên đăng nhập đã tồn tại trên hệ thống");
            }
        } catch (DataAccessException e) {
            throw new AuthenticationException("Lỗi kết nối khi kiểm tra tên đăng nhập: " + e.getMessage(), e);
        }
    }
}