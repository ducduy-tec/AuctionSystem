package com.auction.server.network;

import com.auction.common.exception.AuctionClosedException;
import com.auction.common.exception.DataAccessException;
import com.auction.common.exception.InvalidBidException;
import com.auction.common.dto.BidUpdateEvent;
import com.auction.common.model.Auction;
import com.auction.common.model.AutoBid;
import com.auction.common.model.AuctionStatus;
import com.auction.server.concurrency.AuctionLockManager;
import com.auction.server.service.AutoBidService;
import com.auction.common.model.BidTransaction;
import com.auction.common.model.item.Art;
import com.auction.common.model.item.Electronics;
import com.auction.common.model.item.Item;
import com.auction.common.model.item.Vehicle;
import com.auction.common.model.user.Admin;
import com.auction.common.model.user.Bidder;
import com.auction.common.model.user.Seller;
import com.auction.common.model.user.User;
import com.auction.common.protocol.Action;
import com.auction.common.protocol.ErrorCode;
import com.auction.common.protocol.ErrorInfo;
import com.auction.common.protocol.EventType;
import com.auction.common.protocol.Message;
import com.auction.common.protocol.dto.AuctionDTO;
import com.auction.common.protocol.dto.BidDTO;
import com.auction.common.protocol.dto.ItemDTO;
import com.auction.common.protocol.dto.UserDTO;
import com.auction.server.dao.BidDao;
import com.auction.server.dao.ItemDao;
import com.auction.server.dao.UserDao;
import com.auction.server.dao.impl.BidDaoImpl;
import com.auction.server.dao.impl.ItemDaoImpl;
import com.auction.server.dao.impl.UserDaoImpl;
import com.auction.server.pattern.observer.AuctionSubject;
import com.auction.server.pattern.observer.ClientBroadcaster;
import com.auction.server.service.AuctionService;
import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import org.java_websocket.WebSocket;
import org.java_websocket.exceptions.WebsocketNotConnectedException;
import org.java_websocket.handshake.ClientHandshake;
import org.java_websocket.server.WebSocketServer;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class AuctionWebSocketServer extends WebSocketServer {

    private final Gson gson = new Gson();
    private final AuctionService auctionService;
    private final AutoBidService autoBidService = new AutoBidService();
    private final UserDao userDao;
    private final ItemDao itemDao;
    private final BidDao bidDao;
    private final AuctionSubject bidEvents = new ClientBroadcaster();

    private final Map<WebSocket, User> authenticatedUsers = new ConcurrentHashMap<>();
    private final Map<String, Set<WebSocket>> auctionRooms = new ConcurrentHashMap<>();

    public AuctionWebSocketServer(int port) {
        this(new InetSocketAddress(port));
    }

    public AuctionWebSocketServer(InetSocketAddress address) {
        super(address);
        this.auctionService = new AuctionService();
        this.userDao = new UserDaoImpl();
        this.itemDao = new ItemDaoImpl();
        this.bidDao = new BidDaoImpl();
        bidEvents.subscribe(this::broadcastBidPlaced);
    }

    @Override
    public void onOpen(WebSocket conn, ClientHandshake handshake) {
        System.out.println("Client connected: " + conn.getRemoteSocketAddress());
    }

    @Override
    public void onClose(WebSocket conn, int code, String reason, boolean remote) {
        authenticatedUsers.remove(conn);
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
                case LOGIN -> handleLogin(conn, req);
                case REGISTER -> handleRegister(conn, req);
                case LOGOUT -> handleLogout(conn, req);
                case LIST_AUCTIONS -> handleListAuctions(conn, req);
                case GET_AUCTION -> withAuctionLock(req, () -> handleGetAuction(conn, req));
                case SUBSCRIBE -> handleSubscribe(conn, req);
                case UNSUBSCRIBE -> handleUnsubscribe(conn, req);
                case PLACE_BID, SET_AUTO_BID -> withAuctionLock(req, () -> handleBidRequest(conn, req));
                case CREATE_ITEM -> handleCreateItem(conn, req);
                case CREATE_AUCTION -> handleCreateAuction(conn, req);
                case CANCEL_AUCTION -> withAuctionLock(req, () -> handleCancelAuction(conn, req));
                case GET_BID_HISTORY -> handleGetBidHistory(conn, req);
                default -> sendError(conn, req.id, req.action, ErrorCode.BAD_REQUEST, "Action chưa được hỗ trợ");
            }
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
        JsonObject payload = asObject(req.payload);
        String username = getString(payload, "username");
        String password = getString(payload, "password");

        if (username == null || password == null) {
            sendError(conn, req.id, req.action, ErrorCode.BAD_REQUEST, "Thiếu username hoặc password");
            return;
        }

        User user = userDao.findByUsername(username);
        if (user == null || !verifyPassword(password, user.getPasswordHash())) {
            sendError(conn, req.id, req.action, ErrorCode.UNAUTHORIZED, "Sai tên đăng nhập hoặc mật khẩu");
            return;
        }

        authenticatedUsers.put(conn, user);
        JsonObject data = new JsonObject();
        data.addProperty("token", UUID.randomUUID().toString());
        data.add("user", gson.toJsonTree(toUserDTO(user)));
        sendResponse(conn, req.id, req.action, data);
    }

    private void handleRegister(WebSocket conn, Message req) throws DataAccessException {
        JsonObject payload = asObject(req.payload);
        String username = getString(payload, "username");
        String password = getString(payload, "password");
        String role = getString(payload, "role");
        String fullName = getString(payload, "fullName");
        String email = getString(payload, "email");

        if (username == null || username.isBlank() || password == null || password.isBlank()) {
            sendError(conn, req.id, req.action, ErrorCode.BAD_REQUEST, "Username và password không được để trống");
            return;
        }

        if (userDao.findByUsername(username) != null) {
            sendError(conn, req.id, req.action, ErrorCode.BAD_REQUEST, "Tên đăng nhập đã tồn tại");
            return;
        }

        String normalizedRole = (role == null || role.isBlank()) ? "BIDDER" : role.toUpperCase();
        String id = UUID.randomUUID().toString();
        String hashed = hashSha256(password);
        String safeFullName = (fullName != null) ? fullName : username;
        String safeEmail = (email != null) ? email : username + "@auction.local";

       User newUser = switch (normalizedRole) {
            case "SELLER" -> new Seller(id, username, hashed, safeFullName, safeEmail, safeFullName + " Store");
            case "ADMIN" -> new Admin(id, username, hashed, safeFullName, safeEmail, 1);
            default -> new Bidder(id, username, hashed, safeFullName, safeEmail, 0.0, "");
        };
        
        userDao.insert(newUser);
        authenticatedUsers.put(conn, newUser);

        JsonObject data = new JsonObject();
        data.addProperty("token", UUID.randomUUID().toString());
        data.add("user", gson.toJsonTree(toUserDTO(newUser)));
        sendResponse(conn, req.id, req.action, data);
    }

    private void handleLogout(WebSocket conn, Message req) {
        authenticatedUsers.remove(conn);
        sendResponse(conn, req.id, req.action, new JsonObject());
    }

    private void handleListAuctions(WebSocket conn, Message req) throws DataAccessException {
        JsonObject payload = asObject(req.payload);
        String statusFilter = getString(payload, "status");
        String keyword = getString(payload, "keyword");

        List<Auction> auctions = auctionService.getAllAuctions();
        List<AuctionDTO> result = new ArrayList<>();

        for (Auction a : auctions) {
            if (statusFilter != null && !statusFilter.isBlank()
                    && !a.getStatus().name().equalsIgnoreCase(statusFilter)) {
                continue;
            }
            AuctionDTO dto = toAuctionDTO(a);
            if (keyword != null && !keyword.isBlank()) {
                String kw = keyword.toLowerCase();
                String itemName = (dto.item != null && dto.item.name != null) ? dto.item.name.toLowerCase() : "";
                if (!itemName.contains(kw)) {
                    continue;
                }
            }
            result.add(dto);
        }

        JsonObject data = new JsonObject();
        data.add("auctions", gson.toJsonTree(result));
        sendResponse(conn, req.id, req.action, data);
    }

    private void handleGetAuction(WebSocket conn, Message req) throws DataAccessException {
        JsonObject payload = asObject(req.payload);
        String auctionId = getString(payload, "auctionId");
        Auction auction = auctionService.getAuctionById(auctionId);

        List<BidTransaction> bids = bidDao.findByAuctionId(auctionId);
        List<BidDTO> bidDTOs = new ArrayList<>();
        for (BidTransaction b : bids) {
            bidDTOs.add(toBidDTO(b));
        }

        JsonObject data = new JsonObject();
        data.add("auction", gson.toJsonTree(toAuctionDTO(auction)));
        data.add("recentBids", gson.toJsonTree(bidDTOs));
        User user = authenticatedUsers.get(conn);
        if (user != null) addAutoBidSettings(data, auctionId, user.getId());
        sendResponse(conn, req.id, req.action, data);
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
        var lock = AuctionLockManager.lockFor(getString(asObject(req.payload), "auctionId"));
        lock.lock();
        try {
            action.run();
        } finally {
            lock.unlock();
        }
    }

    private void addAutoBidSettings(JsonObject data, String auctionId, String bidderId) {
        AutoBid rule = autoBidService.getAutoBid(auctionId, bidderId);
        if (rule == null) return;
        JsonObject settings = new JsonObject();
        settings.addProperty("maxBid", (long) rule.getMaxBid());
        settings.addProperty("increment", (long) rule.getIncrement());
        data.add("autoBid", settings);
    }

    private void handleBidRequest(WebSocket conn, Message req) {
        User user = requireAuth(conn, req);
        if (user == null) return;
        JsonObject payload = asObject(req.payload);
        String auctionId = getString(payload, "auctionId");
        JsonObject response = new JsonObject();
        BidUpdateEvent update;
        if (req.action == Action.PLACE_BID) {
            update = autoBidService.placeBidAndResolve(auctionId, user.getId(), getLong(payload, "amount", 0));
        } else {
            if (payload.has("enabled") && !payload.get("enabled").getAsBoolean()) {
                autoBidService.disableAutoBid(auctionId, user.getId());
                sendResponse(conn, req.id, req.action, response);
                return;
            }
            update = autoBidService.enableAutoBid(auctionId, user.getId(),
                    getLong(payload, "maxBid", 0), getLong(payload, "increment", 0));
            addAutoBidSettings(response, auctionId, user.getId());
        }

        Auction auction = auctionService.getAuctionById(auctionId);
        List<BidTransaction> newBids = update.getNewBids();
        if (req.action == Action.PLACE_BID) {
            response.add("bid", gson.toJsonTree(toBidDTO(newBids.getFirst())));
        }
        response.add("auction", gson.toJsonTree(toAuctionDTO(auction)));
        try {
            sendResponse(conn, req.id, req.action, response);
        } catch (WebsocketNotConnectedException ignored) {
            // The bids are committed even if the requester has disconnected.
        }

        for (BidTransaction bid : newBids) {
            bidEvents.notifyBidPlaced(auction, bid);
        }
    }

    private void broadcastBidPlaced(Auction auction, BidTransaction transaction) {
        BidDTO bid = toBidDTO(transaction);
        JsonObject data = new JsonObject();
        data.addProperty("auctionId", auction.getId());
        data.add("bid", gson.toJsonTree(bid));
        data.addProperty("newPrice", bid.amount);
        data.addProperty("leaderId", bid.bidderId);
        data.addProperty("leaderName", bid.bidderName);
        data.addProperty("endTime", toEpochMillis(auction.getEndTime()));
        broadcastToRoom(auction.getId(), EventType.BID_PLACED, data);
    }

    private void handleCreateItem(WebSocket conn, Message req) throws DataAccessException {
        User currentUser = requireAuth(conn, req);
        if (currentUser == null) return;

        if (!"SELLER".equalsIgnoreCase(currentUser.getRole()) && !"ADMIN".equalsIgnoreCase(currentUser.getRole())) {
            sendError(conn, req.id, req.action, ErrorCode.FORBIDDEN, "Chỉ SELLER mới có quyền tạo sản phẩm");
            return;
        }

        JsonObject payload = asObject(req.payload);
        String type = getString(payload, "type");
        String name = getString(payload, "name");
        String description = getString(payload, "description");
        long startingPrice = getLong(payload, "startingPrice", 0L);

        if (name == null || name.isBlank() || startingPrice <= 0) {
            sendError(conn, req.id, req.action, ErrorCode.BAD_REQUEST, "Tên sản phẩm và giá khởi điểm không hợp lệ");
            return;
        }

        String id = UUID.randomUUID().toString();
        String category = (type == null || type.isBlank()) ? "ELECTRONICS" : type.toUpperCase();
        Item item = switch (category) {
            case "ART" -> new Art();
            case "VEHICLE" -> new Vehicle();
            default -> new Electronics();
        };
        item.setId(id);
        item.setTitle(name);
        item.setDescription(description != null ? description : "");
        item.setStartingPrice(startingPrice);
        item.setSellerId(currentUser.getId());

        itemDao.insert(item);

        JsonObject data = new JsonObject();
        data.add("item", gson.toJsonTree(toItemDTO(item)));
        sendResponse(conn, req.id, req.action, data);
    }

    private void handleCreateAuction(WebSocket conn, Message req) throws DataAccessException {
        User currentUser = requireAuth(conn, req);
        if (currentUser == null) return;

        JsonObject payload = asObject(req.payload);
        String itemId = getString(payload, "itemId");
        long stepPrice = getLong(payload, "stepPrice", 10000L);
        long startMillis = getLong(payload, "startTime", System.currentTimeMillis());
        long endMillis = getLong(payload, "endTime", startMillis + 3600_000L);

        Item item = itemDao.findById(itemId);
        if (item == null) {
            sendError(conn, req.id, req.action, ErrorCode.NOT_FOUND, "Không tìm thấy sản phẩm");
            return;
        }

        LocalDateTime startTime = fromEpochMillis(startMillis);
        LocalDateTime endTime = fromEpochMillis(endMillis);

        Auction auction = auctionService.createAuction(
                itemId, currentUser.getId(), item.getStartingPrice(), stepPrice, startTime, endTime
        );
        auctionService.startAuction(auction.getId());
        Auction runningAuction = auctionService.getAuctionById(auction.getId());

        JsonObject data = new JsonObject();
        data.add("auction", gson.toJsonTree(toAuctionDTO(runningAuction)));
        sendResponse(conn, req.id, req.action, data);
    }

    private void handleCancelAuction(WebSocket conn, Message req) throws DataAccessException {
        User currentUser = requireAuth(conn, req);
        if (currentUser == null) return;

        JsonObject payload = asObject(req.payload);
        String auctionId = getString(payload, "auctionId");
        Auction auction = auctionService.getAuctionById(auctionId);

        if (!"ADMIN".equalsIgnoreCase(currentUser.getRole()) && !currentUser.getId().equals(auction.getSellerId())) {
            sendError(conn, req.id, req.action, ErrorCode.FORBIDDEN, "Bạn không có quyền hủy phiên đấu giá này");
            return;
        }

        auctionService.cancelAuction(auctionId);
        sendResponse(conn, req.id, req.action, new JsonObject());

        JsonObject eventData = new JsonObject();
        eventData.addProperty("auctionId", auctionId);
        eventData.addProperty("status", "CANCELED");
        broadcastToRoom(auctionId, EventType.AUCTION_STATUS_CHANGED, eventData);
    }

    private void handleGetBidHistory(WebSocket conn, Message req) throws DataAccessException {
        JsonObject payload = asObject(req.payload);
        String auctionId = getString(payload, "auctionId");
        List<BidTransaction> bids = bidDao.findByAuctionId(auctionId);

        List<BidDTO> bidDTOs = new ArrayList<>();
        for (BidTransaction b : bids) {
            bidDTOs.add(toBidDTO(b));
        }

        JsonObject data = new JsonObject();
        data.add("bids", gson.toJsonTree(bidDTOs));
        sendResponse(conn, req.id, req.action, data);
    }

    public void checkAndBroadcastExpiredAuctions() {
        try {
            List<Auction> running = auctionService.getRunningAuctions();
            LocalDateTime now = LocalDateTime.now();
            for (Auction a : running) {
                if (a.getEndTime() == null || now.isBefore(a.getEndTime())) continue;
                var lock = AuctionLockManager.lockFor(a.getId());
                lock.lock();
                try {
                    Auction fresh = auctionService.getAuctionById(a.getId());
                    if (fresh.getStatus() == AuctionStatus.RUNNING && !now.isBefore(fresh.getEndTime())) {
                        endAndBroadcastAuction(fresh.getId());
                    }
                } finally {
                    lock.unlock();
                }
            }
        } catch (Exception e) {
            System.err.println("Error checking expired auctions: " + e.getMessage());
        }
    }

    private void endAndBroadcastAuction(String auctionId) {
        auctionService.endAuction(auctionId);
        Auction ended = auctionService.getAuctionById(auctionId);

        String winnerName = null;
        if (ended.getCurrentWinnerId() != null) {
            User winner = userDao.findById(ended.getCurrentWinnerId());
            if (winner != null) winnerName = winner.getUsername();
        }

        JsonObject eventData = new JsonObject();
        eventData.addProperty("auctionId", ended.getId());
        eventData.addProperty("winnerId", ended.getCurrentWinnerId());
        eventData.addProperty("winnerName", winnerName);
        eventData.addProperty("finalPrice", (long) ended.getCurrentPrice());
        broadcastToRoom(ended.getId(), EventType.AUCTION_ENDED, eventData);
    }

    private void broadcastToRoom(String auctionId, EventType eventType, JsonObject data) {
        Set<WebSocket> subscribers = auctionRooms.get(auctionId);
        if (subscribers == null || subscribers.isEmpty()) return;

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
        conn.send(gson.toJson(res));
    }

    private void sendError(WebSocket conn, String id, Action action, ErrorCode code, String message) {
        Message res = new Message();
        res.type = "RESPONSE";
        res.id = id;
        res.action = action;
        res.ok = false;
        res.error = new ErrorInfo(code, message);
        conn.send(gson.toJson(res));
    }

    private User requireAuth(WebSocket conn, Message req) {
        User user = authenticatedUsers.get(conn);
        if (user == null) {
            sendError(conn, req.id, req.action, ErrorCode.UNAUTHORIZED, "Vui lòng đăng nhập trước khi thực hiện thao tác này");
        }
        return user;
    }

    private UserDTO toUserDTO(User user) {
        UserDTO dto = new UserDTO();
        dto.id = user.getId();
        dto.username = user.getUsername();
        dto.role = user.getRole();
        dto.balance = 0L;
        return dto;
    }

    private ItemDTO toItemDTO(Item item) {
        ItemDTO dto = new ItemDTO();
        dto.id = item.getId();
        dto.type = item.getCategory();
        dto.name = item.getTitle();
        dto.description = item.getDescription();
        dto.startingPrice = (long) item.getStartingPrice();
        dto.sellerId = item.getSellerId();
        dto.attributes = new HashMap<>();
        return dto;
    }

    private AuctionDTO toAuctionDTO(Auction a) throws DataAccessException {
        AuctionDTO dto = new AuctionDTO();
        dto.id = a.getId();
        Item item = itemDao.findById(a.getItemId());
        if (item != null) {
            dto.item = toItemDTO(item);
        }
        dto.status = a.getStatus().name();
        dto.stepPrice = (long) a.getStepPrice();
        dto.currentPrice = (long) a.getCurrentPrice();
        dto.leaderId = a.getCurrentWinnerId();
        if (a.getCurrentWinnerId() != null) {
            User leader = userDao.findById(a.getCurrentWinnerId());
            if (leader != null) {
                dto.leaderName = leader.getUsername();
            }
        }
        dto.startTime = toEpochMillis(a.getStartTime());
        dto.endTime = toEpochMillis(a.getEndTime());
        dto.bidCount = bidDao.findByAuctionId(a.getId()).size();
        return dto;
    }

    private BidDTO toBidDTO(BidTransaction b) throws DataAccessException {
        BidDTO dto = new BidDTO();
        dto.id = b.getId();
        dto.auctionId = b.getAuctionId();
        dto.bidderId = b.getBidderId();
        User bidder = userDao.findById(b.getBidderId());
        dto.bidderName = (bidder != null) ? bidder.getUsername() : "Unknown";
        dto.amount = (long) b.getBidAmount();
        dto.timestamp = toEpochMillis(b.getBidTime());
        dto.auto = b.isAutomatic();
        return dto;
    }

    private JsonObject asObject(JsonElement el) {
        return (el != null && el.isJsonObject()) ? el.getAsJsonObject() : new JsonObject();
    }

    private String getString(JsonObject obj, String key) {
        return (obj.has(key) && !obj.get(key).isJsonNull()) ? obj.get(key).getAsString() : null;
    }

    private long getLong(JsonObject obj, String key, long defaultVal) {
        return (obj.has(key) && !obj.get(key).isJsonNull()) ? obj.get(key).getAsLong() : defaultVal;
    }

    private long toEpochMillis(LocalDateTime time) {
        if (time == null) return 0L;
        return time.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
    }

    private LocalDateTime fromEpochMillis(long millis) {
        return Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).toLocalDateTime();
    }

    private boolean verifyPassword(String rawPassword, String storedHash) {
        if (storedHash == null) return false;
        return storedHash.equals(rawPassword) || storedHash.equalsIgnoreCase(hashSha256(rawPassword));
    }

    private String hashSha256(String input) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] hash = md.digest(input.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (byte b : hash) {
                sb.append(String.format("%02x", b));
            }
            return sb.toString();
        } catch (Exception e) {
            return input;
        }
    }
}
