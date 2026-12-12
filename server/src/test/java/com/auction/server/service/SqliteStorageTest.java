package com.auction.server.service;

import com.auction.common.config.AppConfig;
import com.auction.common.exception.AuthenticationException;
import com.auction.common.exception.DataAccessException;
import com.auction.common.exception.InvalidBidException;
import com.auction.common.model.AuctionStatus;
import com.auction.common.model.BidTransaction;
import com.auction.common.model.item.Art;
import com.auction.common.protocol.ErrorCode;
import com.auction.server.dao.impl.*;
import com.auction.server.pattern.singleton.DatabaseConnection;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.*;

import static org.junit.jupiter.api.Assertions.*;

class SqliteStorageTest {
    @TempDir Path directory;

    // AppConfig and DatabaseConnection are process-wide. A fresh JVM exercises real startup
    // and restart with the temporary config, including when launched from an IDE.
    private void runInTempDatabase(String scenario) throws Exception {
        Files.writeString(directory.resolve("config.properties"), "database.url=jdbc:sqlite:test.db\n");
        String classpath = System.getProperty("surefire.test.class.path", System.getProperty("java.class.path"));
        Path log = directory.resolve(scenario + ".log");
        Process process = new ProcessBuilder(ProcessHandle.current().info().command().orElseThrow(),
                "-cp", classpath, SqliteStorageTest.class.getName(), scenario)
                .directory(directory.toFile()).redirectErrorStream(true).redirectOutput(log.toFile()).start();
        try {
            assertTrue(process.waitFor(30, TimeUnit.SECONDS), "Timed out: " + scenario);
            assertEquals(0, process.exitValue(), Files.readString(log));
        } finally {
            if (process.isAlive()) process.destroyForcibly().waitFor();
        }
    }

    @Test
    void missingDatabaseIsCreatedAndCommittedBidsSurviveRestart() throws Exception {
        assertFalse(Files.exists(directory.resolve("test.db")));
        runInTempDatabase("write");
        assertTrue(Files.size(directory.resolve("test.db")) > 0);
        runInTempDatabase("reload");
    }

    @Test
    void corruptDatabaseRaisesDataAccessErrorWithoutOverwritingFile() throws Exception {
        Path db = directory.resolve("test.db");
        Files.writeString(db, "This file is not a SQLite database.");
        byte[] before = Files.readAllBytes(db);
        runInTempDatabase("corrupt");
        assertArrayEquals(before, Files.readAllBytes(db));
    }

    @Test
    void historyIsOrderedByBidTimeAndUsesIdToBreakTies() throws Exception {
        runInTempDatabase("history-order");
    }

    @Test
    void simultaneousFirstAccessReturnsTheSameDatabaseSingleton() throws Exception {
        runInTempDatabase("singleton");
    }

    @Test
    void registrationAndAuthenticationUsePersistedAccounts() throws Exception {
        runInTempDatabase("accounts");
    }

    @Test
    void onlyOwnerCanChangeAnUnlistedItemAndListedItemsAreProtected() throws Exception {
        runInTempDatabase("catalog");
    }

    public static void main(String[] args) throws Exception {
        assertEquals("jdbc:sqlite:" + Path.of("test.db").toAbsolutePath(), AppConfig.databaseUrl());
        switch (args[0]) {
            case "write" -> writeBids();
            case "reload" -> readBids();
            case "history-order" -> checkHistoryOrder();
            case "accounts" -> checkAccounts();
            case "catalog" -> checkCatalog();
            case "singleton" -> checkSingleton();
            case "corrupt" -> assertThrows(DataAccessException.class, DatabaseConnection::getInstance);
            default -> throw new IllegalArgumentException(args[0]);
        }
    }

    private static void checkAccounts() {
        var users = new UserDaoImpl();
        var accounts = new AccountService(users);
        var user = accounts.register("buyer", "password", "buyer@example.org", "BIDDER");
        assertNotNull(user.getId());
        assertEquals(user.getId(), accounts.login("buyer", "password").getId());
        assertThrows(IllegalArgumentException.class,
                () -> accounts.register("buyer", "another", "seller@example.org", "SELLER"));
        assertThrows(AuthenticationException.class, () -> accounts.login("buyer", "wrong"));
        assertThrows(AuthenticationException.class, () -> accounts.login("unknown", "password"));
        assertEquals(1, users.findAll().size());
        assertEquals("BIDDER", users.findByUsername("buyer").getRole());
    }

    private static void checkCatalog() {
        var accounts = new AccountService(new UserDaoImpl());
        String owner = accounts.register("seller", "password", "s@example.org", "SELLER").getId();
        String other = accounts.register("other", "password", "o@example.org", "SELLER").getId();
        var items = new ItemDaoImpl();
        var auctions = new AuctionDaoImpl();
        var catalog = new ItemService(items, auctions);
        var management = new AuctionManagementService(catalog, auctions, new AuctionService(auctions, items), a -> {});
        var item = new Art(null, "Landscape", "Canvas", 100, owner, "An", 2020, "Oil");
        catalog.createItem(item);
        var draft = items.findById(item.getId());
        assertEquals("Landscape", draft.getTitle());
        draft.setTitle("Updated");
        draft.setSellerId(other);
        assertEquals(ErrorCode.UNAUTHORIZED, assertThrows(RequestException.class, () -> catalog.updateItem(draft)).code);
        assertEquals(ErrorCode.UNAUTHORIZED, assertThrows(RequestException.class,
                () -> catalog.deleteItem(item.getId(), other)).code);
        assertEquals("Landscape", items.findById(item.getId()).getTitle());
        draft.setSellerId(owner);
        catalog.updateItem(draft);
        assertEquals("Updated", items.findById(item.getId()).getTitle());
        catalog.deleteItem(item.getId(), owner);
        assertNull(items.findById(item.getId()));

        var listed = new Art(null, "Listed", "", 200, owner, "An", 2021, "Oil");
        catalog.createItem(listed);
        var now = LocalDateTime.now();
        assertThrows(IllegalArgumentException.class,
                () -> management.createAuction(listed.getId(), owner, now.plusHours(2), now.plusHours(1)));
        assertTrue(auctions.findAll().isEmpty());
        var room = management.createAuction(listed.getId(), owner, now.minusMinutes(1), now.plusHours(1));
        assertEquals(AuctionStatus.RUNNING, room.getStatus());
        listed.setTitle("Forbidden");
        assertThrows(IllegalArgumentException.class, () -> catalog.updateItem(listed));
        assertThrows(IllegalArgumentException.class, () -> catalog.deleteItem(listed.getId(), owner));
        assertEquals("Listed", items.findById(listed.getId()).getTitle());
    }

    private static void writeBids() {
        var accounts = new AccountService(new UserDaoImpl());
        String owner = accounts.register("seller", "password", "s@example.org", "SELLER").getId();
        String first = accounts.register("first", "password", "f@example.org", "BIDDER").getId();
        String last = accounts.register("last", "password", "l@example.org", "BIDDER").getId();
        var now = LocalDateTime.now();
        var auction = new AuctionDaoImpl().createWithItem(
                new Art(null, "Landscape", "Canvas", 100, owner, "An", 2020, "Oil"),
                now.minusMinutes(1), now.plusHours(1));
        var service = new AuctionService();
        service.placeBid(auction.getId(), first, 100);
        assertThrows(InvalidBidException.class, () -> service.placeBid(auction.getId(), last, 99));
        service.placeBid(auction.getId(), last, 125);
        service.endAuction(auction.getId());
    }

    private static void readBids() {
        var auctions = new AuctionDaoImpl().findAll();
        assertEquals(1, auctions.size());
        var auction = auctions.getFirst();
        var users = new UserDaoImpl();
        String winner = users.findByUsername("last").getId();
        assertEquals(AuctionStatus.FINISHED, auction.getStatus());
        assertEquals(125, auction.getCurrentPrice());
        assertEquals(winner, auction.getCurrentWinnerId());
        var history = new BidDaoImpl().findByAuctionId(auction.getId());
        assertEquals(List.of(100.0, 125.0), history.stream().map(BidTransaction::getBidAmount).toList());
        assertEquals(List.of(users.findByUsername("first").getId(), winner),
                history.stream().map(BidTransaction::getBidderId).toList());
        assertNotEquals(history.getFirst().getId(), history.getLast().getId());
    }

    private static void checkHistoryOrder() {
        writeBids();
        String id = new AuctionDaoImpl().findAll().getFirst().getId();
        var dao = new BidDaoImpl();
        var original = dao.findByAuctionId(id);
        var first = original.getFirst();
        var last = original.getLast();
        var earlier = new BidTransaction(null, id, first.getBidderId(), 90);
        earlier.setBidTime(first.getBidTime().minusSeconds(1));
        var tied = new BidTransaction(null, id, last.getBidderId(), 130);
        tied.setBidTime(last.getBidTime());
        dao.insert(earlier);
        dao.insert(tied);
        assertEquals(List.of(earlier.getId(), first.getId(), last.getId(), tied.getId()),
                dao.findByAuctionId(id).stream().map(BidTransaction::getId).toList());
    }

    private static void checkSingleton() throws Exception {
        int workers = 8;
        var ready = new CountDownLatch(workers);
        var start = new CountDownLatch(1);
        try (var pool = Executors.newFixedThreadPool(workers)) {
            var futures = new ArrayList<Future<DatabaseConnection>>();
            for (int i = 0; i < workers; i++) {
                futures.add(pool.submit(() -> {
                    ready.countDown();
                    assertTrue(start.await(5, TimeUnit.SECONDS));
                    return DatabaseConnection.getInstance();
                }));
            }
            assertTrue(ready.await(5, TimeUnit.SECONDS));
            start.countDown();
            var first = futures.getFirst().get(5, TimeUnit.SECONDS);
            for (var future : futures) assertSame(first, future.get(5, TimeUnit.SECONDS));
            assertSame(first, DatabaseConnection.getInstance());
        }
    }
}
