package com.auction.server.websocket;

import com.auction.common.config.AppConfig;
import com.auction.common.model.Auction;
import com.auction.common.model.AuctionStatus;
import com.auction.common.protocol.EventType;
import com.auction.common.protocol.Message;
import com.auction.server.dao.impl.AuctionDaoImpl;
import com.auction.server.dao.impl.ItemDaoImpl;
import com.auction.server.dao.impl.UserDaoImpl;
import com.auction.server.pattern.observer.ClientBroadcaster;
import com.auction.server.service.AccountService;
import com.auction.server.service.AuctionLockManager;
import com.auction.server.service.AuctionScheduler;
import com.auction.server.service.AuctionService;
import com.auction.server.service.ItemService;
import com.auction.server.service.AuctionManagementService;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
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
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

public final class AuctionWebSocketServer extends WebSocketServer {
    private static final System.Logger LOGGER = System.getLogger(AuctionWebSocketServer.class.getName());
    private static final int MAX_MESSAGE_BYTES = 64 * 1024;

    private final CompletableFuture<Void> startup = new CompletableFuture<>();
    private final Gson gson = new GsonBuilder().setStrictness(Strictness.STRICT).create();
    private final RequestRouter router;
    private final AuctionScheduler scheduler;
    private final AuctionPayloadMapper mapper;

    public AuctionWebSocketServer(InetSocketAddress address) {
        super(address, List.of(new Draft_6455(List.of(), List.of(new Protocol("")), MAX_MESSAGE_BYTES)));
        var auctions = new AuctionDaoImpl();
        var items = new ItemDaoImpl();
        var users = new UserDaoImpl();
        var locks = AuctionLockManager.shared();
        var broadcaster = new ClientBroadcaster();
        var lifecycle = new AuctionService(auctions, items, locks, this::publishStatus, broadcaster);
        scheduler = new AuctionScheduler(lifecycle);
        mapper = new AuctionPayloadMapper(users, lifecycle, locks);
        var catalog = new ItemService(items, auctions);
        var management = new AuctionManagementService(catalog, auctions, lifecycle, this::publishStatus);
        var bids = new BidController(lifecycle.bids(),
                bid -> broadcast(EventType.BID_PLACED, bid.auctionId, gson.toJsonTree(bid)));
        broadcaster.subscribe(bids);
        router = new RequestRouter(gson, locks, new AccountController(new AccountService(users)),
                new ItemController(catalog, mapper, gson), new AuctionController(management, lifecycle, mapper, gson), bids);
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
        connection.setAttachment(new ClientSession());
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
        ClientSession session = connection.getAttachment();
        if (session == null) {
            return;
        }
        if (text.length() > MAX_MESSAGE_BYTES || text.getBytes(StandardCharsets.UTF_8).length > MAX_MESSAGE_BYTES) {
            connection.close(CloseFrame.TOOBIG, "Message too large");
            return;
        }

        router.dispatch(session, text, message -> send(connection, message));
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
            ClientSession subscriberSession = subscriber.getAttachment();
            if (subscriberSession != null && subscriberSession.subscriptions.contains(auctionId)) {
                send(subscriber, message);
            }
        }
    }

    private static void send(WebSocket connection, String message) {
        try {
            connection.send(message);
        } catch (WebsocketNotConnectedException ignored) {
            // Kết nối có thể đóng trong lúc xử lý yêu cầu.
        }
    }
}
