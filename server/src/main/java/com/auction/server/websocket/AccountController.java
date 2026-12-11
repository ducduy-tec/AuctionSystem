package com.auction.server.websocket;

import com.auction.common.model.user.Bidder;
import com.auction.common.model.user.User;
import com.auction.common.protocol.dto.UserDTO;
import com.auction.server.service.AccountService;
import com.google.gson.JsonObject;

import java.util.List;

import static com.auction.server.websocket.RequestPayload.requireString;

final class AccountController {
    private final AccountService accounts;

    AccountController(AccountService accounts) {
        this.accounts = accounts;
    }

    UserDTO register(ClientSession session, JsonObject data) {
        User user = accounts.register(requireString(data, "username").trim(), requireString(data, "password", true),
                requireString(data, "email").trim(), requireString(data, "role"));
        session.setUser(user);
        return userDto(user);
    }

    UserDTO login(ClientSession session, JsonObject data) {
        User user = accounts.login(requireString(data, "username").trim(), requireString(data, "password", true));
        session.setUser(user);
        return userDto(user);
    }

    JsonObject logout(ClientSession session) {
        session.setUser(null);
        return new JsonObject();
    }

    List<UserDTO> list(ClientSession session) {
        session.requireRole("ADMIN");
        return accounts.listUsers().stream().map(AccountController::userDto).toList();
    }

    private static UserDTO userDto(User user) {
        UserDTO result = new UserDTO();
        result.id = user.getId();
        result.username = user.getUsername();
        result.fullName = user.getFullName();
        result.role = user.getRole();
        if (user instanceof Bidder bidder) {
            result.balance = bidder.getBalance();
        }
        return result;
    }
}
