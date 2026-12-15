package com.auction.server.network;

import com.auction.common.exception.AuctionClosedException;
import com.auction.common.exception.DataAccessException;
import com.auction.common.exception.InvalidBidException;
import com.auction.server.concurrency.AuctionLockManager;
import com.auction.server.service.AutoBidService;
import com.auction.common.model.user.User;
import com.auction.common.protocol.Action;
import com.auction.common.protocol.ErrorCode;
import com.auction.common.protocol.ErrorInfo;
import com.auction.common.protocol.EventType;
import com.auction.common.protocol.Message;
import com.auction.server.pattern.observer.ClientBroadcaster;
import com.auction.server.service.AuctionReadService;
import com.auction.server.controller.*;
import static com.auction.server.controller.RequestData.asObject;
import static com.auction.server.controller.RequestData.getString;
import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import org.java_websocket.WebSocket;
import org.java_websocket.exceptions.WebsocketNotConnectedException;
import org.java_websocket.handshake.ClientHandshake;
import org.java_websocket.server.WebSocketServer;

import java.net.InetSocketAddress;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

public class AuctionWebSocketServer extends WebSocketServer {

    private final Object sessionLock = new Object();
    private final Gson gson = new Gson();
    private final AccountController accounts = new AccountController();
    private final ItemController items = new ItemController();
    private final AuctionController auctions;
    private final BidController bids;
    private final Map<WebSocket, AccountController.Session> sessions = new ConcurrentHashMap<>();
    private final Map<String, Set<WebSocket>> auctionRooms = new ConcurrentHashMap<>();

    public AuctionWebSocketServer(int port) {
        this(new InetSocketAddress(port));
    }

    public AuctionWebSocketServer(InetSocketAddress address) {
        super(address);
        var views = new AuctionReadService();
        var autoBids = new AutoBidService();
        var events = new ClientBroadcaster();
        bids = new BidController(autoBids, views, events);
        auctions = new AuctionController(views, autoBids);
        events.subscribe((auction, bid) -> broadcastToRoom(auction.id, EventType.BID_PLACED,
                BidController.eventData(auction, bid)));
    }

    @Override
    public void onOpen(WebSocket conn, ClientHandshake handshake) {
        System.out.println("Client connected: " + conn.getRemoteSocketAddress());
    }

    @Override
    public void onClose(WebSocket conn, int code, String reason, boolean remote) {
        synchronized (sessionLock) {
            sessions.remove(conn);
        }
        for (Set<WebSocket> subscribers : auctionRooms.values()) {
            subscribers.remove(conn);
        }
        System.out.println("Client disconnected: " + conn.getRemoteSocketAddress());
    }

    @Override
    public void onError(WebSocket conn, Exception ex) {
        System.err.println("WebSocket error: " + ex.getMessage());
    }

    @Override
    public void onStart() {
        System.out.println("Auction WebSocket Server started on port " + getPort());
    }

    @Override
    public void onMessage(WebSocket conn, String rawMessage) {
        Message req;
        try {
            req = gson.fromJson(rawMessage, Message.class);
            if (req == null || req.action == null) {
                sendError(conn, null, null, ErrorCode.BAD_REQUEST, "Tin nhắn JSON không hợp lệ hoặc thiếu action");
                return;
            }
        } catch (Exception e) {
            sendError(conn, null, null, ErrorCode.BAD_REQUEST, "Lỗi cú pháp JSON: " + e.getMessage());
            return;
        }

        try {
            switch (req.action) {
                case LOGIN, RESUME_SESSION -> handleLogin(conn, req);
                case REGISTER -> handleRegister(conn, req);
                case LOGOUT -> handleLogout(conn, req);
                case LIST_AUCTIONS -> handleListAuctions(conn, req);
                case GET_AUCTION -> withAuctionLock(req, () -> handleGetAuction(conn, req));
                case SUBSCRIBE -> handleSubscribe(conn, req);
                case UNSUBSCRIBE -> handleUnsubscribe(conn, req);
                case PLACE_BID, SET_AUTO_BID -> withAuctionLock(req, () -> handleBidRequest(conn, req));
                case CREATE_ITEM -> handleCreateItem(conn, req);
                case CREATE_AUCTION -> handleCreateAuction(conn, req);
                case PAY_AUCTION -> withAuctionLock(req, () -> handlePayAuction(conn, req));
                case CANCEL_AUCTION -> withAuctionLock(req, () -> handleCancelAuction(conn, req));
                case GET_BID_HISTORY -> handleGetBidHistory(conn, req);
                case DELETE_AUCTION -> withAuctionLock(req, () -> handleDeleteAuction(conn, req));
                default -> sendError(conn, req.id, req.action, ErrorCode.BAD_REQUEST, "Action chưa được hỗ trợ");
            }
        } catch (RequestFailure e) {
            sendError(conn, req.id, req.action, e.code, e.getMessage());
        } catch (AuctionClosedException e) {
            sendError(conn, req.id, req.action, ErrorCode.AUCTION_CLOSED, e.getMessage());
        } catch (InvalidBidException e) {
            sendError(conn, req.id, req.action, ErrorCode.INVALID_BID, e.getMessage());
        } catch (IllegalArgumentException | IllegalStateException e) {
            sendError(conn, req.id, req.action, ErrorCode.BAD_REQUEST, e.getMessage());
        } catch (Exception e) {
            sendError(conn, req.id, req.action, ErrorCode.INTERNAL_ERROR, "Lỗi hệ thống: " + e.getMessage());
        }
    }

    private void handleLogin(WebSocket conn, Message req) throws DataAccessException {
        authenticate(conn, req);
    }

    private void handleRegister(WebSocket conn, Message req) throws DataAccessException {
        authenticate(conn, req);
    }

    private void authenticate(WebSocket conn, Message req) {
        synchronized (sessionLock) {
            var session = accounts.authenticate(req.action, asObject(req.payload));
            var previous = sessions.get(conn);
            if (previous != null && !previous.token().equals(session.token())) {
                accounts.logout(previous.token());
            }
            disconnectOtherSessions(session.token(), conn);
            if (conn.isOpen()) sessions.put(conn, session);
            sendResponse(conn, req.id, req.action, accounts.response(session));
        }
    }

    private void handleLogout(WebSocket conn, Message req) {
        synchronized (sessionLock) {
            var session = sessions.remove(conn);
            String token = session == null ? getString(asObject(req.payload), "token") : session.token();
            accounts.logout(token);
            disconnectOtherSessions(token, conn);
            auctionRooms.values().forEach(room -> room.remove(conn));
        }
        sendResponse(conn, req.id, req.action, new JsonObject());
    }

    private void disconnectOtherSessions(String token, WebSocket current) {
        sessions.forEach((socket, session) -> {
            if (socket != current && session.token().equals(token)) {
                sessions.remove(socket);
                auctionRooms.values().forEach(room -> room.remove(socket));
                socket.close();
            }
        });
    }

    private void handleListAuctions(WebSocket conn, Message req) throws DataAccessException {
        sendResponse(conn, req.id, req.action, auctions.list(asObject(req.payload)));
    }

    private void handleGetAuction(WebSocket conn, Message req) throws DataAccessException {
        sendResponse(conn, req.id, req.action, auctions.get(auctionId(req), currentUser(conn)));
    }

    private void handleSubscribe(WebSocket conn, Message req) {
        JsonObject payload = asObject(req.payload);
        String auctionId = getString(payload, "auctionId");
        if (auctionId == null || auctionId.isBlank()) {
            sendError(conn, req.id, req.action, ErrorCode.BAD_REQUEST, "Thiếu auctionId");
            return;
        }
        auctionRooms.computeIfAbsent(auctionId, k -> ConcurrentHashMap.newKeySet()).add(conn);
        sendResponse(conn, req.id, req.action, new JsonObject());
    }

    private void handleUnsubscribe(WebSocket conn, Message req) {
        JsonObject payload = asObject(req.payload);
        String auctionId = getString(payload, "auctionId");
        if (auctionId != null && auctionRooms.containsKey(auctionId)) {
            auctionRooms.get(auctionId).remove(conn);
        }
        sendResponse(conn, req.id, req.action, new JsonObject());
    }

    private void withAuctionLock(Message req, Runnable action) {
        var lock = AuctionLockManager.lockFor(auctionId(req));
        lock.lock();
        try {
            action.run();
        } finally {
            lock.unlock();
        }
    }

    private void handleBidRequest(WebSocket conn, Message req) {
        User user = requireAuth(conn, req);
        if (user != null) bids.place(req.action, user, asObject(req.payload),
                data -> sendResponse(conn, req.id, req.action, data));
    }

    private void handleCreateItem(WebSocket conn, Message req) throws DataAccessException {
        User user = requireAuth(conn, req);
        if (user == null) return;
        sendResponse(conn, req.id, req.action, items.create(user, asObject(req.payload)));
    }

    private void handleCreateAuction(WebSocket conn, Message req) throws DataAccessException {
        User user = requireAuth(conn, req);
        if (user == null) return;
        JsonObject created = auctions.create(user, asObject(req.payload));
        sendResponse(conn, req.id, req.action, created);
        broadcastEvent(getConnections(), EventType.AUCTION_CREATED, created);
    }

    private void handlePayAuction(WebSocket conn, Message req) {
        User user = requireAuth(conn, req);
        if (user == null) return;
        String id = auctionId(req);
        boolean changed = auctions.pay(id, user);
        sendResponse(conn, req.id, req.action, new JsonObject());
        if (changed) broadcastStatus(id, "PAID");
    }

    private void broadcastStatus(String id, String status) {
        JsonObject event = new JsonObject();
        event.addProperty("auctionId", id);
        event.addProperty("status", status);
        broadcastToRoom(id, EventType.AUCTION_STATUS_CHANGED, event);
    }

    private void handleCancelAuction(WebSocket conn, Message req) throws DataAccessException {
        User user = requireAuth(conn, req);
        if (user == null) return;
        String id = auctionId(req);
        JsonObject event = auctions.cancel(id, user);
        sendResponse(conn, req.id, req.action, new JsonObject());
        broadcastToRoom(id, EventType.AUCTION_STATUS_CHANGED, event);
    }

    private void handleGetBidHistory(WebSocket conn, Message req) throws DataAccessException {
        sendResponse(conn, req.id, req.action, bids.history(auctionId(req)));
    }

    public void checkAndBroadcastExpiredAuctions() {
        auctions.expire((id, event) -> broadcastToRoom(id, EventType.AUCTION_ENDED, event),
                id -> broadcastStatus(id, "CANCELED"));
    }
    private void handleDeleteAuction(WebSocket conn, Message req) {
        User user = requireAuth(conn, req);
        if (user == null) return;
        String id = auctionId(req);
        auctions.delete(id, user);
        sendResponse(conn, req.id, req.action, new JsonObject());
        broadcastStatus(id, "CANCELED");
        JsonObject event = new JsonObject();
        event.addProperty("auctionId", id);
        broadcastEvent(getConnections(), EventType.AUCTION_DELETED, event);
        auctionRooms.remove(id);
    }

    private void broadcastToRoom(String auctionId, EventType eventType, JsonObject data) {
        Set<WebSocket> subscribers = auctionRooms.get(auctionId);
        if (subscribers == null || subscribers.isEmpty()) return;
        broadcastEvent(subscribers, eventType, data);
    }

    private void broadcastEvent(Iterable<WebSocket> subscribers, EventType eventType, JsonObject data) {
        Message eventMsg = new Message();
        eventMsg.type = "EVENT";
        eventMsg.event = eventType;
        eventMsg.payload = data;

        String json = gson.toJson(eventMsg);
        for (WebSocket client : subscribers) {
            if (client.isOpen()) {
                try {
                    client.send(json);
                } catch (WebsocketNotConnectedException ignored) {
                    // The connection closed between isOpen() and send().
                }
            }
        }
    }

    private void sendResponse(WebSocket conn, String id, Action action, JsonElement payload) {
        Message res = new Message();
        res.type = "RESPONSE";
        res.id = id;
        res.action = action;
        res.ok = true;
        res.payload = payload;
        try {
            conn.send(gson.toJson(res));
        } catch (WebsocketNotConnectedException ignored) {
            // The requester disconnected before receiving the response.
        }
    }

    private void sendError(WebSocket conn, String id, Action action, ErrorCode code, String message) {
        Message res = new Message();
        res.type = "RESPONSE";
        res.id = id;
        res.action = action;
        res.ok = false;
        res.error = new ErrorInfo(code, message);
        try {
            conn.send(gson.toJson(res));
        } catch (WebsocketNotConnectedException ignored) {
            // The requester disconnected before receiving the response.
        }
    }

    private String auctionId(Message req) {
        return getString(asObject(req.payload), "auctionId");
    }

    private User currentUser(WebSocket conn) {
        var session = sessions.get(conn);
        return session == null ? null : session.user();
    }

    private User requireAuth(WebSocket conn, Message req) {
        User user = currentUser(conn);
        if (user == null) {
            sendError(conn, req.id, req.action, ErrorCode.UNAUTHORIZED, "Vui lòng đăng nhập trước khi thực hiện thao tác này");
        }
        return user;
    }

}
