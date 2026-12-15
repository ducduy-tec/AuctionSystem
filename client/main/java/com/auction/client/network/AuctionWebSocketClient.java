package com.auction.client.network;

import com.auction.common.config.AppConfig;
import com.auction.common.protocol.Action;
import com.auction.common.protocol.EventType;
import com.auction.common.protocol.Message;
import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import javafx.application.Platform;
import org.java_websocket.client.WebSocketClient;
import org.java_websocket.handshake.ServerHandshake;

import java.net.URI;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.function.BiConsumer;

public class AuctionWebSocketClient extends WebSocketClient {

    private static AuctionWebSocketClient instance;

    private final Gson gson = new Gson();
    private final Map<String, CompletableFuture<Message>> pendingRequests = new ConcurrentHashMap<>();
    private BiConsumer<EventType, JsonObject> eventListener;

    public AuctionWebSocketClient(URI serverUri) {
        super(serverUri);
    }

    public static synchronized AuctionWebSocketClient getInstance() {
        if (instance == null) {
            instance = new AuctionWebSocketClient(AppConfig.load().clientAddress());
        }
        return instance;
    }

    public static synchronized void resetInstance(String url) {
        try {
            if (instance != null && instance.isOpen()) {
                instance.close();
            }
            instance = new AuctionWebSocketClient(new URI(url));
        } catch (Exception e) {
            throw new RuntimeException("Lỗi cấu hình URL WebSocket: " + url, e);
        }
    }

    public void ensureConnected() throws InterruptedException {
        if (!isOpen()) {
            connectBlocking(5, TimeUnit.SECONDS);
        }
    }

    public void setEventListener(BiConsumer<EventType, JsonObject> listener) {
        this.eventListener = listener;
    }

    @Override
    public void onOpen(ServerHandshake handshakedata) {
        System.out.println("Connected to Auction Server!");
    }

    @Override
    public void onMessage(String rawMessage) {
        try {
            Message msg = gson.fromJson(rawMessage, Message.class);
            if (msg == null) return;

            if ("RESPONSE".equalsIgnoreCase(msg.type) && msg.id != null) {
                CompletableFuture<Message> future = pendingRequests.remove(msg.id);
                if (future != null) {
                    future.complete(msg);
                }
            } else if ("EVENT".equalsIgnoreCase(msg.type) && msg.event != null) {
                JsonObject data = (msg.payload != null && msg.payload.isJsonObject())
                        ? msg.payload.getAsJsonObject()
                        : new JsonObject();
                Platform.runLater(() -> {
                    if (eventListener != null) eventListener.accept(msg.event, data);
                });
            }
        } catch (Exception e) {
            System.err.println("Error parsing message from server: " + e.getMessage());
        }
    }

    @Override
    public void onClose(int code, String reason, boolean remote) {
        System.out.println("Disconnected from server: " + reason);
        pendingRequests.forEach((id, future) ->
                future.completeExceptionally(new RuntimeException("Mất kết nối tới máy chủ")));
        pendingRequests.clear();
    }

    @Override
    public void onError(Exception ex) {
        System.err.println("WebSocket client error: " + ex.getMessage());
    }

    public CompletableFuture<Message> sendRequest(Action action, JsonElement payload) {
        try {
            ensureConnected();
        } catch (Exception e) {
            CompletableFuture<Message> failed = new CompletableFuture<>();
            failed.completeExceptionally(new RuntimeException("Không thể kết nối tới server: " + e.getMessage()));
            return failed;
        }

        String requestId = UUID.randomUUID().toString();
        Message req = new Message();
        req.type = "REQUEST";
        req.id = requestId;
        req.action = action;
        req.payload = payload;

        CompletableFuture<Message> future = new CompletableFuture<>();
        pendingRequests.put(requestId, future);

        send(gson.toJson(req));

        return future.orTimeout(10, TimeUnit.SECONDS)
                .whenComplete((res, err) -> pendingRequests.remove(requestId));
    }

    public CompletableFuture<Message> login(String username, String password) {
        JsonObject payload = new JsonObject();
        payload.addProperty("username", username);
        payload.addProperty("password", password);
        return sendRequest(Action.LOGIN, payload);
    }

    public CompletableFuture<Message> register(String username, String password, String role, String fullName, String email) {
        JsonObject payload = new JsonObject();
        payload.addProperty("username", username);
        payload.addProperty("password", password);
        payload.addProperty("role", role);
        payload.addProperty("fullName", fullName);
        payload.addProperty("email", email);
        return sendRequest(Action.REGISTER, payload);
    }

    public CompletableFuture<Message> listAuctions(String status, String keyword) {
        JsonObject payload = new JsonObject();
        if (status != null) payload.addProperty("status", status);
        if (keyword != null) payload.addProperty("keyword", keyword);
        return sendRequest(Action.LIST_AUCTIONS, payload);
    }

    public CompletableFuture<Message> getAuction(String auctionId) {
        JsonObject payload = new JsonObject();
        payload.addProperty("auctionId", auctionId);
        return sendRequest(Action.GET_AUCTION, payload);
    }

    public CompletableFuture<Message> subscribe(String auctionId) {
        JsonObject payload = new JsonObject();
        payload.addProperty("auctionId", auctionId);
        return sendRequest(Action.SUBSCRIBE, payload);
    }

    public CompletableFuture<Message> unsubscribe(String auctionId) {
        JsonObject payload = new JsonObject();
        payload.addProperty("auctionId", auctionId);
        return sendRequest(Action.UNSUBSCRIBE, payload);
    }

    public CompletableFuture<Message> setAutoBid(String auctionId, boolean enabled, long maxBid, long increment) {
        JsonObject payload = new JsonObject();
        payload.addProperty("auctionId", auctionId);
        payload.addProperty("enabled", enabled);
        if (enabled) {
            payload.addProperty("maxBid", maxBid);
            payload.addProperty("increment", increment);
        }
        return sendRequest(Action.SET_AUTO_BID, payload);
    }

    public CompletableFuture<Message> placeBid(String auctionId, long amount) {
        JsonObject payload = new JsonObject();
        payload.addProperty("auctionId", auctionId);
        payload.addProperty("amount", amount);
        return sendRequest(Action.PLACE_BID, payload);
    }

    public CompletableFuture<Message> createItem(String type, String name, String description, long startingPrice) {
        JsonObject payload = new JsonObject();
        payload.addProperty("type", type);
        payload.addProperty("name", name);
        payload.addProperty("description", description);
        payload.addProperty("startingPrice", startingPrice);
        return sendRequest(Action.CREATE_ITEM, payload);
    }

    public CompletableFuture<Message> createAuction(String itemId, long stepPrice, long startTime, long endTime) {
        JsonObject payload = new JsonObject();
        payload.addProperty("itemId", itemId);
        payload.addProperty("stepPrice", stepPrice);
        payload.addProperty("startTime", startTime);
        payload.addProperty("endTime", endTime);
        return sendRequest(Action.CREATE_AUCTION, payload);
    }

    public CompletableFuture<Message> payAuction(String auctionId) {
        JsonObject payload = new JsonObject();
        payload.addProperty("auctionId", auctionId);
        return sendRequest(Action.PAY_AUCTION, payload);
    }

    public CompletableFuture<Message> cancelAuction(String auctionId) {
        JsonObject payload = new JsonObject();
        payload.addProperty("auctionId", auctionId);
        return sendRequest(Action.CANCEL_AUCTION, payload);
    }
    public CompletableFuture<Message> deleteAuction(String auctionId) {
        JsonObject payload = new JsonObject();
        payload.addProperty("auctionId", auctionId);
        return sendRequest(Action.DELETE_AUCTION, payload);
    }
}
