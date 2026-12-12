package com.auction.server.service;

import com.auction.common.dto.BidUpdateEvent;
import com.auction.common.exception.InvalidBidException;
import com.auction.common.model.AutoBid;
import com.auction.common.model.Auction;
import com.auction.common.model.BidTransaction;
import com.auction.server.dao.impl.AutoBidDaoImpl;
import com.auction.server.dao.impl.AuctionDaoImpl;
import com.auction.server.dao.impl.BidDaoImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class AutoBidServiceTest {

    private static final String AUCTION_ID = "1";
    private static final String SELLER_ID = "1";
    private static final String FIRST_BIDDER_ID = "2";
    private static final String SECOND_BIDDER_ID = "3";
    private static final String MANUAL_BIDDER_ID = "4";

    @TempDir
    Path tempDir;

    private String jdbcUrl;
    private AutoBidService.ConnectionProvider connectionProvider;
    private AuctionDaoImpl auctionDao;
    private BidDaoImpl bidDao;
    private AutoBidDaoImpl autoBidDao;
    private AutoBidService service;

    @BeforeEach
    void setUp() throws Exception {
        jdbcUrl = "jdbc:sqlite:" + tempDir.resolve("auto-bid-test.db").toAbsolutePath();
        connectionProvider = this::openConnection;
        initializeSchema();
        insertReferenceData();
        insertAuction(100, null, LocalDateTime.now().plusHours(1));

        auctionDao = new AuctionDaoImpl();
        bidDao = new BidDaoImpl();
        autoBidDao = new AutoBidDaoImpl();
        service = new AutoBidService(auctionDao, bidDao, autoBidDao, connectionProvider);
    }

    @Test
    void enablingAutoBidSavesRuleAndPlacesBidUsingConfiguredIncrement() throws Exception {
        BidUpdateEvent update = service.enableAutoBid(AUCTION_ID, FIRST_BIDDER_ID, 125, 20);

        assertEquals(AUCTION_ID, update.getAuctionId());
        assertEquals(120, update.getCurrentPrice());
        assertEquals(FIRST_BIDDER_ID, update.getCurrentWinnerId());
        assertEquals(1, update.getNewBids().size());
        assertEquals(120, update.getNewBids().get(0).getBidAmount());

        AutoBid savedRule = service.getAutoBid(AUCTION_ID, FIRST_BIDDER_ID);
        assertNotNull(savedRule);
        assertEquals(125, savedRule.getMaxBid());
        assertEquals(20, savedRule.getIncrement());
        assertEquals(1, findBids().size());
    }

    @Test
    void manualBidTriggersAutoResponseWithoutExceedingMaximum() throws Exception {
        insertAutoBid(FIRST_BIDDER_ID, 125, 20, LocalDateTime.now().minusMinutes(2));

        BidUpdateEvent update = service.placeBidAndResolve(AUCTION_ID, MANUAL_BIDDER_ID, 110);

        assertEquals(2, update.getNewBids().size());
        assertEquals(MANUAL_BIDDER_ID, update.getNewBids().get(0).getBidderId());
        BidTransaction automaticBid = update.getNewBids().get(1);
        assertEquals(FIRST_BIDDER_ID, automaticBid.getBidderId());
        assertEquals(125, automaticBid.getBidAmount());
        assertEquals(125, update.getCurrentPrice());
        assertEquals(FIRST_BIDDER_ID, update.getCurrentWinnerId());
    }

    @Test
    void autoResponsesFollowRegistrationOrderBeforeConsideringLaterRules() throws Exception {
        LocalDateTime firstRegistered = LocalDateTime.now().minusMinutes(2);
        insertAutoBid(FIRST_BIDDER_ID, 130, 10, firstRegistered);
        insertAutoBid(SECOND_BIDDER_ID, 160, 10, firstRegistered.plusSeconds(1));

        BidUpdateEvent update = service.placeBidAndResolve(AUCTION_ID, MANUAL_BIDDER_ID, 110);
        List<BidTransaction> bids = update.getNewBids();

        assertEquals(3, bids.size());
        assertEquals(MANUAL_BIDDER_ID, bids.get(0).getBidderId());
        assertEquals(FIRST_BIDDER_ID, bids.get(1).getBidderId());
        assertEquals(120, bids.get(1).getBidAmount());
        assertEquals(SECOND_BIDDER_ID, bids.get(2).getBidderId());
        assertEquals(130, bids.get(2).getBidAmount());
        assertEquals(SECOND_BIDDER_ID, update.getCurrentWinnerId());
    }

    @Test
    void disablingAutoBidPreventsFurtherAutomaticResponses() throws Exception {
        insertAutoBid(FIRST_BIDDER_ID, 150, 10, LocalDateTime.now().minusMinutes(1));
        service.disableAutoBid(AUCTION_ID, FIRST_BIDDER_ID);

        BidUpdateEvent update = service.placeBidAndResolve(AUCTION_ID, MANUAL_BIDDER_ID, 110);

        assertNull(service.getAutoBid(AUCTION_ID, FIRST_BIDDER_ID));
        assertEquals(1, update.getNewBids().size());
        assertEquals(MANUAL_BIDDER_ID, update.getCurrentWinnerId());
        assertEquals(110, update.getCurrentPrice());
    }

    @Test
    void rejectsSellerAndInvalidIncrement() {
        assertThrows(InvalidBidException.class,
                () -> service.enableAutoBid(AUCTION_ID, SELLER_ID, 200, 10));
        assertThrows(IllegalArgumentException.class,
                () -> service.enableAutoBid(AUCTION_ID, FIRST_BIDDER_ID, 200, 9));
        assertNull(service.getAutoBid(AUCTION_ID, FIRST_BIDDER_ID));
    }

    @Test
    void lastSecondBidExtendsAuctionEndTime() throws Exception {
        LocalDateTime originalEnd = LocalDateTime.now().plusSeconds(15);
        setAuctionEndTime(originalEnd);

        service.placeBidAndResolve(AUCTION_ID, MANUAL_BIDDER_ID, 110);

        Auction updated = findAuction();
        assertTrue(updated.getEndTime().isAfter(originalEnd));
    }

    private Connection openConnection() throws SQLException {
        Connection connection = DriverManager.getConnection(jdbcUrl);
        try (Statement statement = connection.createStatement()) {
            statement.execute("PRAGMA foreign_keys = ON");
        }
        return connection;
    }

    private void initializeSchema() throws Exception {
        try (InputStream schema = getClass().getResourceAsStream("/schema.sql")) {
            assertNotNull(schema, "schema.sql must be available on the test classpath");
            String sql = new String(schema.readAllBytes(), StandardCharsets.UTF_8);
            try (Connection connection = openConnection(); Statement statement = connection.createStatement()) {
                for (String part : sql.split(";")) {
                    if (!part.isBlank()) statement.execute(part.trim());
                }
            }
        }
    }

    private void insertReferenceData() throws SQLException {
        try (Connection connection = openConnection(); Statement statement = connection.createStatement()) {
            statement.executeUpdate("""
                    INSERT INTO users (id, username, password_hash, role) VALUES
                    (1, 'seller', 'hash', 'SELLER'),
                    (2, 'first-bidder', 'hash', 'BIDDER'),
                    (3, 'second-bidder', 'hash', 'BIDDER'),
                    (4, 'manual-bidder', 'hash', 'BIDDER')
                    """);
            statement.executeUpdate("""
                    INSERT INTO items (id, seller_id, type, title, starting_price)
                    VALUES (1, 1, 'ART', 'Test item', 100)
                    """);
        }
    }

    private void insertAuction(double currentPrice, String winnerId, LocalDateTime endTime)
            throws SQLException {
        try (Connection connection = openConnection();
             PreparedStatement statement = connection.prepareStatement("""
                     INSERT INTO auctions
                         (id, item_id, seller_id, start_time, end_time, current_price, step_price,
                          current_winner_id, status)
                     VALUES (1, 1, 1, ?, ?, ?, 10, ?, 'RUNNING')
                     """)) {
            statement.setString(1, LocalDateTime.now().minusMinutes(1).toString());
            statement.setString(2, endTime.toString());
            statement.setDouble(3, currentPrice);
            if (winnerId == null) statement.setNull(4, java.sql.Types.INTEGER);
            else statement.setString(4, winnerId);
            statement.executeUpdate();
        }
    }

    private void setAuctionEndTime(LocalDateTime endTime) throws SQLException {
        try (Connection connection = openConnection();
             PreparedStatement statement = connection.prepareStatement(
                     "UPDATE auctions SET end_time = ? WHERE id = 1")) {
            statement.setString(1, endTime.toString());
            statement.executeUpdate();
        }
    }

    private void insertAutoBid(String bidderId, double maxBid, double increment, LocalDateTime registeredAt)
            throws SQLException {
        AutoBid autoBid = new AutoBid(null, AUCTION_ID, bidderId, maxBid, increment);
        autoBid.setRegisteredAt(registeredAt);
        try (Connection connection = openConnection()) {
            autoBidDao.saveOrUpdate(connection, autoBid);
        }
    }

    private Auction findAuction() throws SQLException {
        try (Connection connection = openConnection()) {
            return auctionDao.findById(connection, AUCTION_ID);
        }
    }

    private List<BidTransaction> findBids() throws SQLException {
        try (Connection connection = openConnection()) {
            return bidDao.findByAuctionId(connection, AUCTION_ID);
        }
    }
}
