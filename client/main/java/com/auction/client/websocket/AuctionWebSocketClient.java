package com.auction.client.websocket;

import com.auction.common.protocol.Action;
import com.auction.common.protocol.EventType;
import com.auction.common.protocol.Message;
import com.auction.common.protocol.dto.AuctionDTO;
import com.auction.common.protocol.dto.BidDTO;
import com.auction.common.protocol.dto.UserDTO;
import com.google.gson.Gson;
import com.google.gson.JsonObject;
import org.java_websocket.client.WebSocketClient;
import org.java_websocket.drafts.Draft_6455;
import org.java_websocket.exceptions.WebsocketNotConnectedException;
import org.java_websocket.framing.CloseFrame;
import org.java_websocket.handshake.ServerHandshake;

import java.net.URI;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Consumer;

public final class AuctionWebSocketClient {
    public static final URI DEFAULT_ADDRESS = URI.create("ws://127.0.0.1:8080");

    private static final int TIMEOUT_SECONDS = 5;
    private static final Gson GSON = new Gson();
    private static final AuctionWebSocketClient SHARED = new AuctionWebSocketClient(
            URI.create(System.getProperty("auction.websocket.url", DEFAULT_ADDRESS.toString())));

    private final URI address;
    private final CopyOnWriteArrayList<Consumer<BidDTO>> bidListeners = new CopyOnWriteArrayList<>();
    private final CopyOnWriteArrayList<Consumer<AuctionDTO>> statusListeners = new CopyOnWriteArrayList<>();
    private volatile Connection connection;

    public Runnable addStatusListener(Consumer<AuctionDTO> listener) {
        statusListeners.add(listener);
        return () -> statusListeners.remove(listener);
    }

    public CompletableFuture<UserDTO> register(JsonObject data) {
        Connection socket = connect();
        return socket.opened.thenCompose(ignored -> socket.request(Action.REGISTER, data, UserDTO.class));
    }

    public AuctionWebSocketClient(URI address) {
        this.address = address;
    }

    public static AuctionWebSocketClient shared() {
        return SHARED;
    }

    public URI getAddress() {
        return address;
    }

    public CompletableFuture<Void> ping() {
        Connection socket = connect();
        return socket.opened.thenCompose(ignored -> socket.request(Action.PING, new JsonObject(), Void.class));
    }

    public CompletableFuture<UserDTO> login(String username, String password) {
        JsonObject payload = new JsonObject();
        payload.addProperty("username", username);
        payload.addProperty("password", password);
        Connection socket = connect();
        return socket.opened.thenCompose(ignored -> socket.request(Action.LOGIN, payload, UserDTO.class));
    }

    public CompletableFuture<AuctionDTO> subscribe(String auctionId) {
        return request(Action.SUBSCRIBE, auctionPayload(auctionId), AuctionDTO.class);
    }

    public CompletableFuture<Void> unsubscribe(String auctionId) {
        return request(Action.UNSUBSCRIBE, auctionPayload(auctionId), Void.class);
    }

    public CompletableFuture<BidDTO> placeBid(String auctionId, long amount) {
        JsonObject payload = auctionPayload(auctionId);
        payload.addProperty("amount", amount);
        return request(Action.PLACE_BID, payload, BidDTO.class);
    }

    public Runnable addBidListener(Consumer<BidDTO> listener) {
        bidListeners.add(listener);
        return () -> bidListeners.remove(listener);
    }

    public boolean isConnected() {
        Connection socket = connection;
        return socket != null && socket.isOpen();
    }

    public synchronized void disconnect() {
        Connection socket = connection;
        connection = null;
        if (socket != null) {
            socket.close();
        }
    }

    public static String describeError(Throwable error) {
        Throwable cause = error instanceof CompletionException ? error.getCause() : error;
        if (cause instanceof TimeoutException) {
            return "Máy chủ phản hồi quá chậm.";
        }
        return cause.getMessage() != null ? cause.getMessage() : "Không thể xử lý yêu cầu.";
    }

    private synchronized Connection connect() {
        if (connection == null || connection.isClosed() || connection.isClosing()
                || connection.opened.isCompletedExceptionally()) {
            connection = new Connection();
            connection.connect();
        }
        return connection;
    }

    public <T> CompletableFuture<T> request(Action action, JsonObject payload, Class<T> type) {
        Connection socket = connection;
        if (socket == null) {
            return CompletableFuture.failedFuture(disconnected());
        }
        return socket.request(action, payload, type);
    }

    private static JsonObject auctionPayload(String auctionId) {
        JsonObject payload = new JsonObject();
        payload.addProperty("auctionId", auctionId);
        return payload;
    }

    private static IllegalStateException disconnected() {
        return new IllegalStateException("Mất kết nối với máy chủ đấu giá. Hãy đăng nhập lại.");
    }

    private final class Connection extends WebSocketClient {
        private final CompletableFuture<Void> opened = new CompletableFuture<>();
        private final Map<String, CompletableFuture<Message>> pending = new ConcurrentHashMap<>();

        private Connection() {
            super(address, new Draft_6455(), null, TIMEOUT_SECONDS * 1000);
            setDaemon(true);
            opened.orTimeout(TIMEOUT_SECONDS, TimeUnit.SECONDS).whenComplete((ignored, error) -> {
                if (error instanceof TimeoutException) {
                    closeConnection(CloseFrame.ABNORMAL_CLOSE, "Connection timed out");
                }
            });
        }

        private <T> CompletableFuture<T> request(Action action, JsonObject payload, Class<T> type) {
            Message request = new Message();
            request.kind = "REQUEST";
            request.id = UUID.randomUUID().toString();
            request.action = action;
            request.payload = payload;

            CompletableFuture<Message> response = new CompletableFuture<>();
            pending.put(request.id, response);
            response.orTimeout(TIMEOUT_SECONDS, TimeUnit.SECONDS)
                    .whenComplete((ignored, error) -> pending.remove(request.id, response));
            try {
                send(GSON.toJson(request));
            } catch (WebsocketNotConnectedException e) {
                response.completeExceptionally(disconnected());
            }
            return response.thenApply(reply -> {
                if (reply.action != action) {
                    throw new IllegalStateException("Phản hồi không khớp với yêu cầu.");
                }
                if (!"OK".equals(reply.status)) {
                    String message = reply.error != null ? reply.error.message : "Máy chủ từ chối yêu cầu.";
                    throw new IllegalStateException(message);
                }
                if (type == Void.class) return null;
                T value = GSON.fromJson(reply.payload, type);
                if (value == null) {
                    throw new IllegalStateException("Máy chủ trả về dữ liệu trống.");
                }
                return value;
            });
        }

        @Override
        public void onOpen(ServerHandshake handshake) {
            if (connection == this) {
                opened.complete(null);
            } else {
                close();
            }
        }

        @Override
        public void onMessage(String text) {
            if (connection != this) {
                return;
            }
            Message message = GSON.fromJson(text, Message.class);
            if (message == null) {
                return;
            }
            if ("RESPONSE".equals(message.kind) && message.id != null) {
                CompletableFuture<Message> response = pending.remove(message.id);
                if (response != null) {
                    response.complete(message);
                }
            } else if ("EVENT".equals(message.kind) && message.event == EventType.AUCTION_STATUS_CHANGED) {
                AuctionDTO snapshot = GSON.fromJson(message.payload, AuctionDTO.class);
                statusListeners.forEach(listener -> listener.accept(snapshot));
            } else if ("EVENT".equals(message.kind) && message.event == EventType.BID_PLACED) {
                BidDTO bid = GSON.fromJson(message.payload, BidDTO.class);
                if (bid != null) {
                    bidListeners.forEach(listener -> listener.accept(bid));
                }
            }
        }

        @Override
        public void onClose(int code, String reason, boolean remote) {
            opened.completeExceptionally(new IllegalStateException("Không thể kết nối với máy chủ đấu giá."));
            pending.values().forEach(response -> response.completeExceptionally(disconnected()));
        }

        @Override
        public void onError(Exception error) {
            opened.completeExceptionally(new IllegalStateException("Không thể kết nối với máy chủ đấu giá.", error));
        }
    }
}
