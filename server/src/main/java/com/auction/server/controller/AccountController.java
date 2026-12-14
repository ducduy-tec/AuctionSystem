package com.auction.server.controller;

import com.auction.common.model.user.User;
import com.auction.common.protocol.Action;
import com.auction.common.protocol.ErrorCode;
import com.auction.common.protocol.dto.UserDTO;
import com.auction.server.service.AccountService;
import com.google.gson.JsonObject;

import static com.auction.server.controller.RequestData.*;

public class AccountController {
    private final AccountService accounts = new AccountService();

    public record Session(User user, String token) {}

    public Session authenticate(Action action, JsonObject data) {
        if (action == Action.RESUME_SESSION) {
            String token = getString(data, "token");
            User user = accounts.resume(token);
            if (user == null) throw new RequestFailure(ErrorCode.UNAUTHORIZED, "Phiên kết nối đã hết hạn");
            return new Session(user, token);
        }
        User user = action == Action.LOGIN ? login(data) : register(data);
        return new Session(user, accounts.issueSession(user));
    }

    public void logout(String token) {
        accounts.revoke(token);
    }

    private User login(JsonObject data) {
        User user = accounts.authenticate(getString(data, "username"), getString(data, "password"));
        if (user == null) throw new RequestFailure(ErrorCode.UNAUTHORIZED, "Sai tên đăng nhập hoặc mật khẩu");
        return user;
    }

    private User register(JsonObject data) {
        return accounts.register(getString(data, "username"), getString(data, "password"),
                getString(data, "role"), getString(data, "fullName"), getString(data, "email"));
    }

    public JsonObject response(Session session) {
        JsonObject result = new JsonObject();
        result.addProperty("token", session.token());
        result.add("user", gson.toJsonTree(toUserDTO(session.user())));
        return result;
    }

    private UserDTO toUserDTO(User user) {
        UserDTO dto = new UserDTO();
        dto.id = user.getId();
        dto.username = user.getUsername();
        dto.role = user.getRole();
        dto.balance = 0L;
        return dto;
    }
}
