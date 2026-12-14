package com.auction.server.service;

import com.auction.common.dto.BidUpdateEvent;
import com.auction.common.exception.AuctionClosedException;
import com.auction.common.exception.InvalidBidException;
import com.auction.common.model.Auction;
import com.auction.common.model.AuctionStatus;
import com.auction.common.model.BidTransaction;
import com.auction.common.model.user.Bidder;
import com.auction.common.protocol.Action;
import com.auction.common.protocol.dto.BidDTO;
import com.auction.server.controller.BidController;
import com.auction.server.dao.impl.AuctionDaoImpl;
import com.auction.server.dao.impl.AutoBidDaoImpl;
import com.auction.server.dao.impl.BidDaoImpl;
import com.auction.server.pattern.observer.ClientBroadcaster;
import com.google.gson.JsonObject;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.sqlite.SQLiteConfig;
import org.sqlite.SQLiteDataSource;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.BrokenBarrierException;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import static org.junit.jupiter.api.Assertions.*;

class BidPlacementTest {
    private static final String AUCTION_ID = "1";
    private static final String SELLER_ID = "1";
    private static final String FIRST_BIDDER_ID = "2";
    private static final String SECOND_BIDDER_ID = "3";

    @TempDir
    Path tempDir;

    private final AuctionDaoImpl auctionDao = new AuctionDaoImpl();
    private final BidDaoImpl bidDao = new BidDaoImpl();
    private SQLiteDataSource dataSource;
    private AutoBidService service;

    @BeforeEach
    void setUp() throws Exception {
        SQLiteConfig config = new SQLiteConfig();
        config.enforceForeignKeys(true);
        dataSource = new SQLiteDataSource(config);
        dataSource.setUrl("jdbc:sqlite:" + tempDir.resolve("bid-placement.db").toAbsolutePath());
        initializeDatabase();
        service = new AutoBidService(auctionDao, bidDao, new AutoBidDaoImpl(), dataSource::getConnection);
    }

    @Test
    void manualBidAtMinimumUpdatesAuctionAndPersistsOneBid() throws SQLException {
        BidUpdateEvent update = service.placeBidAndResolve(AUCTION_ID, FIRST_BIDDER_ID, 110);

        assertEquals(AUCTION_ID, update.getAuctionId());
        assertEquals(110, update.getCurrentPrice());
        assertEquals(FIRST_BIDDER_ID, update.getCurrentWinnerId());
        assertEquals(1, update.getNewBids().size());

        Auction savedAuction = findAuction();
        assertEquals(110, savedAuction.getCurrentPrice());
        assertEquals(FIRST_BIDDER_ID, savedAuction.getCurrentWinnerId());
        assertEquals(AuctionStatus.RUNNING, savedAuction.getStatus());
        List<BidTransaction> history = findBids();
        assertEquals(1, history.size());
        BidTransaction savedBid = history.getFirst();
        assertEquals(update.getNewBids().getFirst().getId(), savedBid.getId());
        assertEquals(FIRST_BIDDER_ID, savedBid.getBidderId());
        assertEquals(110, savedBid.getBidAmount());
    }

    @Test
    void rejectsBelowMinimumBidAndSellerBidWithoutWritingChanges() throws SQLException {
        assertThrows(InvalidBidException.class,
                () -> service.placeBidAndResolve(AUCTION_ID, FIRST_BIDDER_ID, 109));
        assertThrows(InvalidBidException.class,
                () -> service.placeBidAndResolve(AUCTION_ID, SELLER_ID, 200));

        assertNoBidChanges();
    }

    @Test
    void rejectsBidWhenAuctionHasFinished() throws SQLException {
        Auction auction = findAuction();
        auction.setStatus(AuctionStatus.FINISHED);
        saveAuction(auction);

        assertThrows(AuctionClosedException.class,
                () -> service.placeBidAndResolve(AUCTION_ID, FIRST_BIDDER_ID, 110));

        assertNoBidChanges();
        assertEquals(AuctionStatus.FINISHED, findAuction().getStatus());
    }

    @Test
    void rejectsBidAfterEndTimeEvenBeforeStatusChanges() throws SQLException {
        Auction auction = findAuction();
        auction.setEndTime(LocalDateTime.now().minusMinutes(1));
        saveAuction(auction);

        assertThrows(AuctionClosedException.class,
                () -> service.placeBidAndResolve(AUCTION_ID, FIRST_BIDDER_ID, 110));

        assertNoBidChanges();
        assertEquals(AuctionStatus.RUNNING, findAuction().getStatus());
    }

    @Test
    void rollsBackBidAndAuctionUpdateIfResultPreparationFails() throws SQLException {
        IllegalStateException mappingFailure = new IllegalStateException("Unable to prepare result");

        assertSame(mappingFailure, assertThrows(IllegalStateException.class,
                () -> service.placeBidAndResolve(AUCTION_ID, FIRST_BIDDER_ID, 110, (connection, auction, bids) -> {
                    throw mappingFailure;
                })));

        assertNoBidChanges();
    }

    @Test
    void concurrentBidsAtSamePriceAcceptExactlyOneBidder() throws Exception {
        CyclicBarrier start = new CyclicBarrier(2);

        boolean firstAccepted;
        boolean secondAccepted;
        var executor = Executors.newFixedThreadPool(2, Thread.ofPlatform().daemon().factory());
        try {
            var first = executor.submit(() -> placeConcurrentBid(FIRST_BIDDER_ID, start));
            var second = executor.submit(() -> placeConcurrentBid(SECOND_BIDDER_ID, start));
            firstAccepted = first.get(10, TimeUnit.SECONDS);
            secondAccepted = second.get(10, TimeUnit.SECONDS);
        } finally {
            executor.shutdownNow();
        }

        assertNotEquals(firstAccepted, secondAccepted, "Exactly one of the equal bids must be accepted");
        String winner = firstAccepted ? FIRST_BIDDER_ID : SECOND_BIDDER_ID;
        Auction savedAuction = findAuction();
        assertEquals(110, savedAuction.getCurrentPrice());
        assertEquals(winner, savedAuction.getCurrentWinnerId());
        List<BidTransaction> history = findBids();
        assertEquals(1, history.size());
        assertEquals(winner, history.getFirst().getBidderId());
        assertEquals(110, history.getFirst().getBidAmount());
    }

    @Test
    void controllerNotifiesObserverForAcceptedManualBidOnly() {
        ClientBroadcaster broadcaster = new ClientBroadcaster();
        List<BidDTO> notifiedBids = new ArrayList<>();
        broadcaster.subscribe((auction, bid) -> {
            assertEquals(AUCTION_ID, auction.id);
            assertEquals(110, auction.currentPrice);
            assertEquals(FIRST_BIDDER_ID, auction.leaderId);
            notifiedBids.add(bid);
        });
        BidController controller = new BidController(service, new AuctionReadService(), broadcaster);
        Bidder bidder = new Bidder(FIRST_BIDDER_ID, "first-bidder", "hash", "First Bidder", "", 0, "");
        JsonObject payload = new JsonObject();
        payload.addProperty("auctionId", AUCTION_ID);
        payload.addProperty("amount", 110);

        controller.place(Action.PLACE_BID, bidder, payload, reply ->
                assertEquals(110, reply.getAsJsonObject("auction").get("currentPrice").getAsLong()));
        assertThrows(InvalidBidException.class,
                () -> controller.place(Action.PLACE_BID, bidder, payload, reply -> fail("Rejected bid returned a reply")));

        assertEquals(1, notifiedBids.size());
        BidDTO bid = notifiedBids.getFirst();
        assertEquals(AUCTION_ID, bid.auctionId);
        assertEquals(FIRST_BIDDER_ID, bid.bidderId);
        assertEquals(110, bid.amount);
    }

    private void initializeDatabase() throws Exception {
        try (InputStream schema = getClass().getResourceAsStream("/schema.sql");
             Connection connection = dataSource.getConnection();
             Statement statement = connection.createStatement()) {
            assertNotNull(schema, "schema.sql must be available on the test classpath");
            String sql = new String(schema.readAllBytes(), StandardCharsets.UTF_8);
            for (String part : sql.split(";")) {
                if (!part.isBlank()) {
                    statement.execute(part.trim());
                }
            }
            statement.executeUpdate("""
                    INSERT INTO users (id, username, password_hash, role) VALUES
                    (1, 'seller', 'hash', 'SELLER'),
                    (2, 'first-bidder', 'hash', 'BIDDER'),
                    (3, 'second-bidder', 'hash', 'BIDDER')
                    """);
            statement.executeUpdate("""
                    INSERT INTO items (id, seller_id, type, title, starting_price)
                    VALUES (1, 1, 'ART', 'Test item', 100)
                    """);
            try (PreparedStatement insertAuction = connection.prepareStatement("""
                    INSERT INTO auctions (id, item_id, seller_id, start_time, end_time, current_price, step_price, status)
                    VALUES (1, 1, 1, ?, ?, 100, 10, 'RUNNING')
                    """)) {
                LocalDateTime now = LocalDateTime.now();
                insertAuction.setString(1, now.minusHours(1).toString());
                insertAuction.setString(2, now.plusHours(1).toString());
                insertAuction.executeUpdate();
            }
        }
    }

    private boolean placeConcurrentBid(String bidderId, CyclicBarrier start)
            throws InterruptedException, BrokenBarrierException, TimeoutException {
        start.await(5, TimeUnit.SECONDS);
        try {
            service.placeBidAndResolve(AUCTION_ID, bidderId, 110);
            return true;
        } catch (InvalidBidException rejectedBid) {
            return false;
        }
    }

    private Auction findAuction() throws SQLException {
        try (Connection connection = dataSource.getConnection()) {
            return auctionDao.findById(connection, AUCTION_ID);
        }
    }

    private void saveAuction(Auction auction) throws SQLException {
        try (Connection connection = dataSource.getConnection()) {
            auctionDao.update(connection, auction);
        }
    }

    private List<BidTransaction> findBids() throws SQLException {
        try (Connection connection = dataSource.getConnection()) {
            return bidDao.findByAuctionId(connection, AUCTION_ID);
        }
    }

    private void assertNoBidChanges() throws SQLException {
        Auction savedAuction = findAuction();
        assertEquals(100, savedAuction.getCurrentPrice());
        assertNull(savedAuction.getCurrentWinnerId());
        assertTrue(findBids().isEmpty());
    }
}
