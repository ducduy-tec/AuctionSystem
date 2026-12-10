package com.auction.client.service;

import com.auction.client.websocket.AuctionWebSocketClient;
import com.auction.common.protocol.Action;
import com.auction.common.protocol.dto.UserDTO;
import com.google.gson.JsonObject;

import java.util.concurrent.CompletableFuture;

public final class UserService {
    private static final AuctionWebSocketClient SOCKET = AuctionWebSocketClient.shared();

    private UserService() {}

    public static CompletableFuture<UserDTO> login(String username, String password) {
        return SOCKET.login(username, password);
    }

    public static CompletableFuture<UserDTO> register(String username, String password, String email, String role) {
        JsonObject data = new JsonObject();
        data.addProperty("username", username);
        data.addProperty("password", password);
        data.addProperty("email", email);
        data.addProperty("role", role);
        return SOCKET.register(data);
    }

    public static CompletableFuture<UserDTO[]> listUsers() {
        return SOCKET.request(Action.LIST_USERS, new JsonObject(), UserDTO[].class);
    }
}
