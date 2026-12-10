package com.auction.client.service;

import com.auction.client.websocket.AuctionWebSocketClient;
import com.auction.common.model.item.Item;
import com.auction.common.protocol.Action;
import com.auction.common.protocol.dto.*;
import com.google.gson.Gson;
import com.google.gson.JsonObject;
import javafx.application.Platform;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

public final class ClientAuctionService {
    private static final AuctionWebSocketClient SOCKET = AuctionWebSocketClient.shared();
    private static final Gson GSON = new Gson();

    private ClientAuctionService() {}

    public static <T> void display(CompletableFuture<T> request, Consumer<T> success, Consumer<String> failure) {
        request.whenCompleteAsync((result, error) -> {
            if (error == null) success.accept(result);
            else failure.accept(AuctionWebSocketClient.describeError(error));
        }, Platform::runLater);
    }

    public static CompletableFuture<UserDTO> login(String username, String password) {
        return SOCKET.login(username, password);
    }

    public static CompletableFuture<AuctionDTO> subscribe(String id) {
        return SOCKET.subscribe(id);
    }

    public static CompletableFuture<Void> unsubscribe(String id) {
        return SOCKET.unsubscribe(id);
    }

    public static CompletableFuture<BidDTO> placeBid(String id, long amount) {
        return SOCKET.placeBid(id, amount);
    }

    public static boolean isConnected() {
        return SOCKET.isConnected();
    }

    public static Runnable onBid(Consumer<BidDTO> listener) {
        return SOCKET.addBidListener(listener);
    }

    public static Runnable onStatus(Consumer<AuctionDTO> listener) {
        return SOCKET.addStatusListener(listener);
    }

    public static CompletableFuture<UserDTO> register(String username, String password, String email, String role) {
        JsonObject data = new JsonObject();
        data.addProperty("username", username);
        data.addProperty("password", password);
        data.addProperty("email", email);
        data.addProperty("role", role);
        return SOCKET.register(data);
    }

    public static CompletableFuture<AuctionDTO[]> list(boolean ownProducts) {
        return SOCKET.request(ownProducts ? Action.LIST_MY_ITEMS : Action.LIST_AUCTIONS, new JsonObject(), AuctionDTO[].class);
    }

    public static CompletableFuture<AuctionDTO> create(Item item, LocalDateTime start, LocalDateTime end) {
        JsonObject payload = new JsonObject();
        payload.add("item", GSON.toJsonTree(ItemDTO.fromItem(item)));
        payload.addProperty("startTime", start.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli());
        payload.addProperty("endTime", end.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli());
        return SOCKET.request(Action.CREATE_AUCTION, payload, AuctionDTO.class);
    }

    public static CompletableFuture<AuctionDTO> get(String id) {
        return SOCKET.request(Action.GET_AUCTION, byId(id), AuctionDTO.class);
    }

    public static CompletableFuture<Void> pay(String id) {
        return SOCKET.request(Action.PAY_AUCTION, byId(id), Void.class);
    }

    public static CompletableFuture<Void> cancel(String id) {
        return SOCKET.request(Action.CANCEL_AUCTION, byId(id), Void.class);
    }

    public static CompletableFuture<Void> delete(String id) {
        return SOCKET.request(Action.DELETE_AUCTION, byId(id), Void.class);
    }

    private static JsonObject byId(String id) {
        JsonObject payload = new JsonObject();
        payload.addProperty("auctionId", id);
        return payload;
    }
}
