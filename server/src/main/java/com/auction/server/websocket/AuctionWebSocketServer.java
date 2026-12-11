package com.auction.server.websocket;

import com.auction.common.config.AppConfig;
import com.auction.common.exception.AuctionClosedException;
import com.auction.common.exception.AuthenticationException;
import com.auction.common.exception.InvalidBidException;
import com.auction.common.model.Auction;
import com.auction.common.model.AuctionStatus;
import com.auction.common.model.item.Item;
import com.auction.common.model.user.Admin;
import com.auction.common.model.user.Seller;
import com.auction.common.protocol.dto.ItemDTO;
import com.auction.common.protocol.dto.AuctionDTO;
import com.auction.server.dao.impl.AuctionDaoImpl;
import com.auction.server.dao.impl.ItemDaoImpl;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Map;
import java.util.HashMap;
import com.auction.common.model.user.Bidder;
import com.auction.common.model.user.User;
import com.auction.common.protocol.Action;
import com.auction.common.protocol.ErrorCode;
import com.auction.common.protocol.ErrorInfo;
import com.auction.common.protocol.EventType;
import com.auction.common.protocol.Message;
import com.auction.common.protocol.dto.BidDTO;
import com.auction.common.protocol.dto.UserDTO;
import com.auction.common.util.PasswordUtil;
import com.auction.server.dao.UserDao;
import com.auction.server.dao.impl.UserDaoImpl;
import com.auction.server.service.AuctionService;
import com.auction.server.service.AuctionLockManager;
import com.auction.server.service.AuctionScheduler;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.Strictness;
import org.java_websocket.WebSocket;
import org.java_websocket.drafts.Draft_6455;
import org.java_websocket.exceptions.WebsocketNotConnectedException;
import org.java_websocket.framing.CloseFrame;
import org.java_websocket.handshake.ClientHandshake;
import org.java_websocket.protocols.Protocol;
import org.java_websocket.server.WebSocketServer;

import java.net.BindException;
import java.net.InetSocketAddress;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.concurrent.ConcurrentHashMap;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

public final class AuctionWebSocketServer extends WebSocketServer {
    private static final System.Logger LOGGER = System.getLogger(AuctionWebSocketServer.class.getName());
    private static final int MAX_MESSAGE_BYTES = 64 * 1024;

    private final CompletableFuture<Void> startup = new CompletableFuture<>();
    private final Gson gson = new GsonBuilder().setStrictness(Strictness.STRICT).create();
    private final AuctionDaoImpl auctions = new AuctionDaoImpl();
    private final ItemDaoImpl items = new ItemDaoImpl();
    private final AuctionLockManager locks = AuctionLockManager.shared();
    private final AuctionService auctionService = new AuctionService(auctions, items, locks, this::publishStatus);
    private final AuctionScheduler scheduler = new AuctionScheduler(auctionService);
    private final UserDao userDao = new UserDaoImpl();
    private final AuctionPayloadMapper mapper = new AuctionPayloadMapper(userDao);

    public AuctionWebSocketServer(InetSocketAddress address) {
        super(address, List.of(new Draft_6455(List.of(), List.of(new Protocol("")), MAX_MESSAGE_BYTES)));
    }

    public static void main(String[] args) {
        int port = args.length == 0 ? AppConfig.serverPort() : Integer.parseInt(args[0]);
        AuctionWebSocketServer server = new AuctionWebSocketServer(new InetSocketAddress(AppConfig.serverHost(), port));
        server.start();
    }

    public void awaitStartup() throws InterruptedException, ExecutionException, TimeoutException {
        startup.get(5, TimeUnit.SECONDS);
    }

    @Override
    public void run() {
        try {
            super.run();
        } finally {
            scheduler.close();
        }
    }

    @Override
    public void onStart() {
        try {
            scheduler.start();
        } catch (RuntimeException e) {
            startup.completeExceptionally(e);
            throw e;
        }
        startup.complete(null);
        LOGGER.log(System.Logger.Level.INFO, "WebSocket đang lắng nghe tại {0}:{1}",
                getAddress().getHostString(), Integer.toString(getPort()));
    }

    @Override
    public void onOpen(WebSocket connection, ClientHandshake handshake) {
        connection.setAttachment(new Session());
    }

    @Override
    public void onClose(WebSocket connection, int code, String reason, boolean remote) {
        connection.setAttachment(null);
    }

    @Override
    public void onError(WebSocket connection, Exception error) {
        if (connection == null && startup.completeExceptionally(error) && error instanceof BindException) {
            LOGGER.log(System.Logger.Level.INFO, "Cổng {0} đang được sử dụng.",
                    Integer.toString(getAddress().getPort()));
            return;
        }
        LOGGER.log(System.Logger.Level.WARNING, "Lỗi kết nối WebSocket", error);
    }

    @Override
    public void onMessage(WebSocket connection, ByteBuffer data) {
        connection.close(CloseFrame.REFUSE, "Expected a JSON text message");
    }

    // Gửi dữ liệu ban đầu của phiên và các sự kiện theo đúng thứ tự xử lý yêu cầu.
    @Override
    public void onMessage(WebSocket connection, String text) {
        Session session = connection.getAttachment();
        if (session == null) {
            return;
        }
        if (text.length() > MAX_MESSAGE_BYTES || text.getBytes(StandardCharsets.UTF_8).length > MAX_MESSAGE_BYTES) {
            connection.close(CloseFrame.TOOBIG, "Message too large");
            return;
        }

        Message response = new Message();
        response.kind = "RESPONSE";
        try {
            JsonObject json = gson.fromJson(text, JsonObject.class);
            if (json == null) {
                throw new IllegalArgumentException("Yêu cầu phải là một đối tượng JSON.");
            }
            response.id = requireString(json, "id");
            Message request = gson.fromJson(json, Message.class);
            response.action = request.action;
            if (!"REQUEST".equals(request.kind) || request.action == null) {
                throw new IllegalArgumentException("Yêu cầu cần kind là REQUEST và action hợp lệ.");
            }

            switch (request.action) {
                case GET_AUCTION, SUBSCRIBE, UNSUBSCRIBE, PLACE_BID, CANCEL_AUCTION, DELETE_AUCTION, PAY_AUCTION -> {
                    try (var guard = locks.acquire(auctionId(request.payload))) {
                        respond(connection, session, request, response);
                    }
                }
                default -> respond(connection, session, request, response);
            }
            return;
        } catch (JsonParseException e) {
            setError(response, ErrorCode.VALIDATION_ERROR, "Yêu cầu JSON không hợp lệ.");
        } catch (IllegalArgumentException e) {
            setError(response, ErrorCode.VALIDATION_ERROR, e.getMessage());
        } catch (AuthenticationException e) {
            setError(response, ErrorCode.AUTHENTICATION_FAILED, e.getMessage());
        } catch (InvalidBidException e) {
            setError(response, ErrorCode.INVALID_BID, e.getMessage());
        } catch (AuctionClosedException e) {
            setError(response, ErrorCode.AUCTION_CLOSED, e.getMessage());
        } catch (RequestException e) {
            setError(response, e.code, e.getMessage());
        } catch (RuntimeException e) {
            LOGGER.log(System.Logger.Level.ERROR, "Không thể xử lý yêu cầu WebSocket", e);
            setError(response, ErrorCode.SERVER_ERROR, "Máy chủ không thể xử lý yêu cầu.");
        }
        send(connection, gson.toJson(response));
    }

    private void respond(WebSocket connection, Session session, Message request, Message response) {
        response.payload = handle(session, request);
        response.status = "OK";
        send(connection, gson.toJson(response));
        if (response.action == Action.PLACE_BID) {
            broadcast(EventType.BID_PLACED, response.payload.getAsJsonObject().get("auctionId").getAsString(), response.payload);
        }
    }

    private JsonElement handle(Session session, Message request) {
        return switch (request.action) {
            case PING -> new JsonObject();
            case REGISTER -> gson.toJsonTree(register(session, requireObject(request.payload)));
            case LOGIN -> gson.toJsonTree(login(session, requireObject(request.payload)));
            case LOGOUT -> {
                session.user = null;
                yield new JsonObject();
            }
            case LIST_AUCTIONS -> gson.toJsonTree(auctionService.getAllAuctions().stream()
                    .map(a -> currentSnapshot(a.getId())).filter(java.util.Objects::nonNull).toList());
            case GET_AUCTION -> gson.toJsonTree(mapper.toDto(findAuction(auctionId(request.payload))));
            case SUBSCRIBE -> {
                Auction auction = findAuction(auctionId(request.payload));
                AuctionDTO snapshot = mapper.toDto(auction);
                snapshot.history = mapper.history(auction.getId());
                session.subscriptions.add(auction.getId());
                yield gson.toJsonTree(snapshot);
            }
            case UNSUBSCRIBE -> {
                session.subscriptions.remove(auctionId(request.payload));
                yield new JsonObject();
            }
            case CREATE_ITEM, UPDATE_ITEM -> {
                User seller = requireRole(session, "SELLER");
                JsonObject data = requireObject(requireObject(request.payload).get("item"));
                Item item = gson.fromJson(data, ItemDTO.class).toItem(seller.getId());
                if (request.action == Action.CREATE_ITEM) {
                    items.insert(item);
                } else {
                    requireOwnedItem(requireId(data, "id"), seller);
                    requireUnlisted(items.updateUnlisted(item));
                }
                yield gson.toJsonTree(ItemDTO.fromItem(item));
            }
            case DELETE_ITEM -> {
                User seller = requireRole(session, "SELLER");
                String id = requireId(requireObject(request.payload), "itemId");
                requireOwnedItem(id, seller);
                requireUnlisted(items.deleteUnlisted(id, seller.getId()));
                yield new JsonObject();
            }
            case LIST_MY_ITEMS -> {
                User seller = requireRole(session, "SELLER");
                Map<String, Auction> byItem = new HashMap<>();
                for (Auction auction : auctions.findAll()) {
                    if (seller.getId().equals(auction.getSellerId())) byItem.putIfAbsent(auction.getItemId(), auction);
                }
                yield gson.toJsonTree(items.findBySellerId(seller.getId()).stream().map(item -> {
                    Auction auction = byItem.get(item.getId());
                    if (auction != null) return currentSnapshot(auction.getId());
                    AuctionDTO product = new AuctionDTO();
                    product.item = ItemDTO.fromItem(item);
                    return product;
                }).filter(java.util.Objects::nonNull).toList());
            }
            case CREATE_AUCTION -> {
                User seller = requireRole(session, "SELLER");
                JsonObject data = requireObject(request.payload);
                LocalDateTime start = timestamp(data, "startTime");
                LocalDateTime end = timestamp(data, "endTime");
                if (!end.isAfter(start) || !end.isAfter(LocalDateTime.now())) {
                    throw new IllegalArgumentException("Thời gian kết thúc không hợp lệ.");
                }
                if (data.has("itemId")) {
                    if (data.has("item")) throw new IllegalArgumentException("Chỉ chọn một trong item và itemId.");
                    String id = requireId(data, "itemId");
                    requireOwnedItem(id, seller);
                    yield gson.toJsonTree(mapper.toDto(auctions.createForItem(id, seller.getId(), start, end)));
                }
                ItemDTO dto = gson.fromJson(requireObject(data.get("item")), ItemDTO.class);
                yield gson.toJsonTree(mapper.toDto(auctions.createWithItem(dto.toItem(seller.getId()), start, end)));
            }
            case LIST_USERS -> {
                requireRole(session, "ADMIN");
                yield gson.toJsonTree(userDao.findAll().stream().map(AuctionWebSocketServer::userDto).toList());
            }
            case CANCEL_AUCTION, DELETE_AUCTION, PAY_AUCTION -> {
                boolean payment = request.action == Action.PAY_AUCTION;
                User actor = requireRole(session, payment ? "BIDDER" : "ADMIN");
                Auction auction = findAuction(auctionId(request.payload));
                if (payment && !actor.getId().equals(auction.getCurrentWinnerId())) {
                    throw new RequestException(ErrorCode.UNAUTHORIZED, "Chỉ người thắng mới được thanh toán.");
                }
                if (request.action == Action.DELETE_AUCTION) {
                    auctions.deleteWithItem(auction);
                    auction.setStatus(AuctionStatus.CANCELED);
                    publishStatus(auction);
                } else {
                    if (!payment && auction.getStatus() == AuctionStatus.CANCELED) {
                        throw new AuctionClosedException("Trạng thái phiên không cho phép thao tác này.");
                    }
                    try {
                        if (payment) auctionService.markAsPaid(auction.getId());
                        else auctionService.cancelAuction(auction.getId());
                    } catch (IllegalStateException ex) {
                        throw new AuctionClosedException(ex.getMessage());
                    }
                }
                yield new JsonObject();
            }
            case PLACE_BID -> gson.toJsonTree(placeBid(session, requireObject(request.payload)));
            case SET_AUTO_BID, CANCEL_AUTO_BID ->
                    throw new IllegalArgumentException("Máy chủ chưa hỗ trợ thao tác " + request.action + ".");
        };
    }

    private void requireOwnedItem(String id, User seller) {
        Item item = items.findById(id);
        if (item == null) throw new RequestException(ErrorCode.NOT_FOUND, "Không tìm thấy sản phẩm.");
        if (!seller.getId().equals(item.getSellerId())) {
            throw new RequestException(ErrorCode.UNAUTHORIZED, "Sản phẩm thuộc người bán khác.");
        }
    }

    private static void requireUnlisted(boolean changed) {
        if (!changed) throw new IllegalArgumentException("Chỉ được sửa hoặc xóa sản phẩm chưa gắn với phiên đấu giá.");
    }

    private synchronized UserDTO register(Session session, JsonObject data) {
        String username = requireString(data, "username").trim();
        String password = requireString(data, "password", true);
        String email = requireString(data, "email").trim();
        String role = requireString(data, "role");
        if (password.length() < 6 || !email.contains("@")) throw new IllegalArgumentException("Email hoặc mật khẩu không hợp lệ.");
        if ("admin".equalsIgnoreCase(username) || userDao.findByUsername(username) != null) {
            throw new IllegalArgumentException("Tên đăng nhập đã được sử dụng.");
        }
        String hash = PasswordUtil.hash(password);
        User user = switch (role) {
            case "SELLER" -> new Seller(null, username, hash, username, email, "");
            case "BIDDER" -> new Bidder(null, username, hash, username, email, 0, "");
            default -> throw new IllegalArgumentException("Vai trò không hợp lệ.");
        };
        userDao.insert(user);
        return authenticate(session, user);
    }

    private static User requireRole(Session session, String role) {
        if (session.user == null || !role.equals(session.user.getRole())) {
            throw new RequestException(ErrorCode.UNAUTHORIZED, "Tài khoản không có quyền thực hiện thao tác.");
        }
        return session.user;
    }

    private static LocalDateTime timestamp(JsonObject data, String key) {
        JsonElement value = data.get(key);
        if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isNumber()) {
            throw new IllegalArgumentException("Thiếu thời gian " + key);
        }
        return LocalDateTime.ofInstant(Instant.ofEpochMilli(value.getAsLong()), ZoneId.systemDefault());
    }

    private synchronized UserDTO login(Session session, JsonObject payload) {
        String username = requireString(payload, "username").trim();
        String password = requireString(payload, "password", true);
        User user = userDao.findByUsername(username);
        String initialPassword = System.getenv("AUCTION_ADMIN_PASSWORD");
        if (user == null && "admin".equals(username) && initialPassword != null && !initialPassword.isBlank()
                && MessageDigest.isEqual(initialPassword.getBytes(StandardCharsets.UTF_8), password.getBytes(StandardCharsets.UTF_8))) {
            user = new Admin(null, username, PasswordUtil.hash(password), "Admin", "", 1);
            userDao.insert(user);
        }
        byte[] inputHash = PasswordUtil.hash(password).getBytes(StandardCharsets.UTF_8);
        if (user == null || !MessageDigest.isEqual(inputHash, user.getPasswordHash().getBytes(StandardCharsets.UTF_8))) {
            throw new AuthenticationException("Tên đăng nhập hoặc mật khẩu không đúng.");
        }
        return authenticate(session, user);
    }

    private UserDTO authenticate(Session session, User user) {
        session.user = user;
        return userDto(user);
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

    private BidDTO placeBid(Session session, JsonObject payload) {
        User bidder = requireRole(session, "BIDDER");
        String id = auctionId(payload);
        JsonElement amount = payload.get("amount");
        if (amount == null || !amount.isJsonPrimitive() || !amount.getAsJsonPrimitive().isNumber()) {
            throw new IllegalArgumentException("amount phải là một số.");
        }
        findAuction(id);
        AuctionService.PlacedBid placed = auctionService.placeBidWithDeadline(
                id, bidder.getId(), amount.getAsDouble());
        return AuctionPayloadMapper.toDto(
                placed.bid(), AuctionPayloadMapper.displayName(bidder), placed.endTime(), placed.extended());
    }

    private void publishStatus(Auction auction) {
        if (getConnections().isEmpty()) return;
        JsonElement snapshot = gson.toJsonTree(mapper.toDto(auction));
        broadcast(EventType.AUCTION_STATUS_CHANGED, auction.getId(), snapshot);
        if (auction.getStatus() == AuctionStatus.FINISHED) {
            broadcast(EventType.AUCTION_ENDED, auction.getId(), snapshot);
        }
    }

    private void broadcast(EventType type, String auctionId, JsonElement payload) {
        Message event = new Message();
        event.kind = "EVENT";
        event.event = type;
        event.payload = payload;
        String message = gson.toJson(event);
        for (WebSocket subscriber : getConnections()) {
            Session subscriberSession = subscriber.getAttachment();
            if (subscriberSession != null && subscriberSession.subscriptions.contains(auctionId)) {
                send(subscriber, message);
            }
        }
    }

    private Auction findAuction(String id) {
        try {
            return auctionService.getAuctionById(id);
        } catch (IllegalArgumentException e) {
            throw new RequestException(ErrorCode.NOT_FOUND, e.getMessage());
        }
    }

    private AuctionDTO currentSnapshot(String id) {
        try (var guard = locks.acquire(id)) {
            Auction auction = auctionService.findCurrentAuction(id);
            return auction == null ? null : mapper.toDto(auction);
        }
    }

    private static String auctionId(JsonElement data) {
        return requireId(requireObject(data), "auctionId");
    }

    private static String requireId(JsonObject data, String field) {
        String id = requireString(data, field);
        if (!id.matches("[1-9][0-9]{0,18}")) {
            throw new IllegalArgumentException(field + " phải là mã hợp lệ.");
        }
        return id;
    }

    private static JsonObject requireObject(JsonElement data) {
        if (data == null || !data.isJsonObject()) {
            throw new IllegalArgumentException("payload phải là một đối tượng JSON.");
        }
        return data.getAsJsonObject();
    }

    private static String requireString(JsonObject object, String name) {
        return requireString(object, name, false);
    }

    private static String requireString(JsonObject object, String name, boolean allowBlank) {
        JsonElement value = object.get(name);
        if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString()
                || value.getAsString().isEmpty() || (!allowBlank && value.getAsString().isBlank())) {
            throw new IllegalArgumentException(name + " phải là chuỗi có nội dung.");
        }
        return value.getAsString();
    }

    private static void setError(Message response, ErrorCode code, String message) {
        response.status = "ERROR";
        response.error = new ErrorInfo(code, message);
    }

    private static void send(WebSocket connection, String message) {
        try {
            connection.send(message);
        } catch (WebsocketNotConnectedException ignored) {
            // Kết nối có thể đóng trong lúc xử lý yêu cầu.
        }
    }

    private static final class Session {
        private final Set<String> subscriptions = ConcurrentHashMap.newKeySet();
        private User user;
    }

    private static final class RequestException extends RuntimeException {
        private final ErrorCode code;

        private RequestException(ErrorCode code, String message) {
            super(message);
            this.code = code;
        }
    }
}
