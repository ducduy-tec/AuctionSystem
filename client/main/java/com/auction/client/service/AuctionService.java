package com.auction.client.service;

import com.auction.client.websocket.AuctionWebSocketClient;
import com.auction.common.model.item.Item;
import com.auction.common.protocol.Action;
import com.auction.common.protocol.dto.AuctionDTO;
import com.google.gson.JsonObject;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

public final class AuctionService {
    private static final AuctionWebSocketClient SOCKET = AuctionWebSocketClient.shared();

    private AuctionService() {}

    public static CompletableFuture<AuctionDTO[]> list() {
        return SOCKET.request(Action.LIST_AUCTIONS, new JsonObject(), AuctionDTO[].class);
    }

    public static CompletableFuture<AuctionDTO> get(String id) {
        return SOCKET.request(Action.GET_AUCTION, RequestPayloads.byId("auctionId", id), AuctionDTO.class);
    }

    public static CompletableFuture<AuctionDTO> create(Item item, LocalDateTime start, LocalDateTime end) {
        return createAuction(RequestPayloads.item(item), start, end);
    }

    public static CompletableFuture<AuctionDTO> createForItem(String itemId, LocalDateTime start, LocalDateTime end) {
        return createAuction(RequestPayloads.byId("itemId", itemId), start, end);
    }

    private static CompletableFuture<AuctionDTO> createAuction(JsonObject payload, LocalDateTime start, LocalDateTime end) {
        payload.addProperty("startTime", start.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli());
        payload.addProperty("endTime", end.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli());
        return SOCKET.request(Action.CREATE_AUCTION, payload, AuctionDTO.class);
    }

    public static CompletableFuture<AuctionDTO> subscribe(String id) {
        return SOCKET.subscribe(id);
    }

    public static CompletableFuture<Void> unsubscribe(String id) {
        return SOCKET.unsubscribe(id);
    }

    public static Runnable onStatus(Consumer<AuctionDTO> listener) {
        return SOCKET.addStatusListener(listener);
    }

    public static CompletableFuture<Void> pay(String id) {
        return SOCKET.request(Action.PAY_AUCTION, RequestPayloads.byId("auctionId", id), Void.class);
    }

    public static CompletableFuture<Void> cancel(String id) {
        return SOCKET.request(Action.CANCEL_AUCTION, RequestPayloads.byId("auctionId", id), Void.class);
    }

    public static CompletableFuture<Void> delete(String id) {
        return SOCKET.request(Action.DELETE_AUCTION, RequestPayloads.byId("auctionId", id), Void.class);
    }
}
