package com.auction.server.service;

import com.auction.common.exception.DataAccessException;
import com.auction.common.exception.AuctionClosedException;
import com.auction.common.exception.InvalidBidException;
import com.auction.common.model.Auction;
import com.auction.common.model.AuctionStatus;
import com.auction.common.model.BidTransaction;
import com.auction.common.model.item.Art;
import com.auction.common.model.item.Item;
import com.auction.server.dao.AuctionDao;
import com.auction.server.dao.ItemDao;
import com.auction.server.pattern.observer.ClientBroadcaster;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

class AuctionServiceTest {
    private InMemoryAuctionDao auctionDao;
    private InMemoryItemDao itemDao;
    private AuctionService service;

    @BeforeEach
    void setUp() {
        auctionDao = new InMemoryAuctionDao();
        itemDao = new InMemoryItemDao();
        itemDao.insert(new Art("item-1", "Tranh", "Tranh sơn dầu", 100, "seller-1", "Artist", 2020, "Oil"));
        service = new AuctionService(auctionDao, itemDao);
    }

    @Test
    void createAuction_savesOpenAuctionWithStartingPrice() throws Exception {
        LocalDateTime start = LocalDateTime.now().plusHours(1);
        LocalDateTime end = start.plusHours(2);

        Auction auction = service.createAuction("item-1", "seller-1", 100, 10, start, end);

        assertEquals("item-1", auction.getItemId());
        assertEquals("seller-1", auction.getSellerId());
        assertEquals(100, auction.getCurrentPrice());
        assertEquals(10, auction.getStepPrice());
        assertNull(auction.getCurrentWinnerId());
        assertEquals(AuctionStatus.OPEN, auction.getStatus());
        assertSame(auction, auctionDao.findById(auction.getId()));
    }

    @Test
    void createAuction_rejectsInvalidInputAndNonOwner() {
        LocalDateTime start = LocalDateTime.now().plusHours(1);
        assertThrows(IllegalArgumentException.class,
                () -> service.createAuction("item-1", "seller-1", 0, 10, start, start.plusHours(1)));
        assertThrows(IllegalArgumentException.class,
                () -> service.createAuction("item-1", "seller-1", 100, 10, start, start));
        assertThrows(IllegalArgumentException.class,
                () -> service.createAuction("missing", "seller-1", 100, 10, start, start.plusHours(1)));
        assertThrows(IllegalArgumentException.class,
                () -> service.createAuction("item-1", "another-seller", 100, 10, start, start.plusHours(1)));
        assertTrue(auctionDao.auctions.isEmpty());
    }

    @Test
    void auctionCanStartFinishAndBePaidWhenThereIsAWinner() throws Exception {
        Auction auction = createAuction();

        service.startAuction(auction.getId());
        assertEquals(AuctionStatus.RUNNING, auctionDao.findById(auction.getId()).getStatus());

        service.endAuction(auction.getId());
        Auction finished = auctionDao.findById(auction.getId());
        assertEquals(AuctionStatus.FINISHED, finished.getStatus());

        finished.setCurrentWinnerId("bidder-1");
        service.markAsPaid(auction.getId());
        assertEquals(AuctionStatus.PAID, auctionDao.findById(auction.getId()).getStatus());
    }

    @Test
    void invalidTransitionsAreRejectedAndOpenAuctionCanBeCanceled() throws Exception {
        Auction auction = createAuction();

        assertThrows(IllegalStateException.class, () -> service.endAuction(auction.getId()));
        assertThrows(IllegalStateException.class, () -> service.markAsPaid(auction.getId()));
        assertEquals(AuctionStatus.OPEN, auctionDao.findById(auction.getId()).getStatus());

        service.cancelAuction(auction.getId());
        assertEquals(AuctionStatus.CANCELED, auctionDao.findById(auction.getId()).getStatus());
    }

    @Test
    void finishedAuctionCannotBeCanceledAndRequiresWinnerForPayment() throws Exception {
        Auction auction = createAuction();
        service.startAuction(auction.getId());
        service.endAuction(auction.getId());

        assertThrows(IllegalStateException.class, () -> service.cancelAuction(auction.getId()));
        assertThrows(IllegalStateException.class, () -> service.markAsPaid(auction.getId()));
        assertEquals(AuctionStatus.FINISHED, auctionDao.findById(auction.getId()).getStatus());
    }

    private Auction createAuction() throws DataAccessException {
        LocalDateTime start = LocalDateTime.now().plusHours(1);
        return service.createAuction("item-1", "seller-1", 100, 10, start, start.plusHours(2));
    }

    @Test
    void rejectedAmountsLeavePriceAndLeaderUnchanged() {
        Auction auction = createAuction();
        String id = auction.getId();
        service.startAuction(id);
        for (double amount : new double[]{-1, 0, 99, Double.NaN, Double.POSITIVE_INFINITY}) {
            assertThrows(InvalidBidException.class, () -> service.placeBid(id, "bidder", amount));
            assertNull(auction.getCurrentWinnerId());
            assertEquals(100, auction.getCurrentPrice());
        }
        assertThrows(InvalidBidException.class, () -> service.placeBid(id, "seller-1", 200));
        service.placeBid(id, "first", 100);
        for (double amount : new double[]{90, 100, 109}) {
            assertThrows(InvalidBidException.class, () -> service.placeBid(id, "second", amount));
            assertEquals("first", auction.getCurrentWinnerId());
            assertEquals(100, auction.getCurrentPrice());
        }
        service.placeBid(id, "second", 110);
        service.endAuction(id);
        assertEquals("second", auction.getCurrentWinnerId());
        assertEquals(110, auction.getCurrentPrice());
        assertThrows(IllegalStateException.class, () -> service.startAuction(id));
        service.markAsPaid(id);
        assertEquals(AuctionStatus.PAID, auction.getStatus());
    }

    @Test
    void futureFinishedAndCanceledRoomsRejectBids() {
        Auction auction = createAuction();
        String id = auction.getId();
        assertThrows(AuctionClosedException.class, () -> service.placeBid(id, "bidder", 110));
        service.startAuction(id);
        service.endAuction(id);
        assertThrows(AuctionClosedException.class, () -> service.placeBid(id, "bidder", 110));
        assertNull(auction.getCurrentWinnerId());

        Auction canceled = createAuction();
        service.cancelAuction(canceled.getId());
        assertThrows(AuctionClosedException.class, () -> service.placeBid(canceled.getId(), "bidder", 110));
        assertNull(canceled.getCurrentWinnerId());
    }

    @Test
    void lifecycleUsesTheStartEndAndUnpaidDeadlineExactlyOnce() {
        var events = new ArrayList<AuctionStatus>();
        service = new AuctionService(auctionDao, itemDao, new AuctionLockManager(), a -> events.add(a.getStatus()));
        Auction auction = createAuction();
        var start = auction.getStartTime();
        var end = auction.getEndTime();
        var deadline = end.plusMinutes(5);
        service.advanceLifecycle(auction, start.minusNanos(1));
        assertEquals(AuctionStatus.OPEN, auction.getStatus());
        service.advanceLifecycle(auction, start);
        service.advanceLifecycle(auction, end.minusNanos(1));
        assertEquals(AuctionStatus.RUNNING, auction.getStatus());
        service.advanceLifecycle(auction, end);
        service.advanceLifecycle(auction, deadline.minusNanos(1));
        assertEquals(AuctionStatus.FINISHED, auction.getStatus());
        assertNull(auction.getCurrentWinnerId());
        service.advanceLifecycle(auction, deadline);
        service.advanceLifecycle(auction, deadline.plusHours(1));
        assertEquals(AuctionStatus.CANCELED, auction.getStatus());
        assertEquals(List.of(AuctionStatus.RUNNING, AuctionStatus.FINISHED, AuctionStatus.CANCELED), events);
    }

    @Test
    void competingBidsCommitInIncreasingOrderAndHighestBidderWins() throws Exception {
        var committed = new ArrayList<Double>();
        var observers = new ClientBroadcaster();
        observers.subscribe((auction, bid) -> committed.add(bid.getBidAmount()));
        service = new AuctionService(auctionDao, itemDao, new AuctionLockManager(), a -> {}, observers);
        Auction auction = createAuction();
        String id = auction.getId();
        service.startAuction(id);
        service.placeBid(id, "opening", 100);
        int bidders = 12;
        var ready = new CountDownLatch(bidders);
        var start = new CountDownLatch(1);
        try (var pool = Executors.newFixedThreadPool(bidders)) {
            var results = new ArrayList<java.util.concurrent.Future<Boolean>>();
            for (int i = 1; i <= bidders; i++) {
                int amount = 100 + 10 * i;
                results.add(pool.submit(() -> {
                    ready.countDown();
                    assertTrue(start.await(5, TimeUnit.SECONDS));
                    try {
                        service.placeBid(id, "bidder-" + amount, amount);
                        return true;
                    } catch (InvalidBidException outbid) {
                        return false;
                    }
                }));
            }
            assertTrue(ready.await(5, TimeUnit.SECONDS));
            start.countDown();
            int accepted = 1;
            for (var result : results) if (result.get(5, TimeUnit.SECONDS)) accepted++;
            assertEquals(accepted, committed.size());
        }
        for (int i = 1; i < committed.size(); i++) assertTrue(committed.get(i) > committed.get(i - 1));
        service.endAuction(id);
        assertEquals(220, auction.getCurrentPrice());
        assertEquals(220.0, committed.getLast());
        assertEquals("bidder-220", auction.getCurrentWinnerId());
    }

    @Test
    void bidInLastThirtySecondsExtendsDeadlineAndLaterBidKeepsIt() {
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime end = now.plusSeconds(20);
        Auction auction = service.createAuction("item-1", "seller-1", 100, 10, now.minusMinutes(1), end);
        service.startAuction(auction.getId());

        var first = service.placeBidWithDeadline(auction.getId(), "bidder-1", 100);
        assertTrue(first.extended());
        assertEquals(end.plusSeconds(30), first.endTime());
        assertEquals(first.endTime(), auctionDao.findById(auction.getId()).getEndTime());

        var second = service.placeBidWithDeadline(auction.getId(), "bidder-2", 110);
        assertFalse(second.extended());
        assertEquals(first.endTime(), second.endTime());
        assertEquals("bidder-2", auctionDao.findById(auction.getId()).getCurrentWinnerId());
    }

    @Test
    void onlyCommittedBidsNotifyObserversOnce() {
        var broadcaster = new ClientBroadcaster();
        var delivered = new ArrayList<BidTransaction>();
        broadcaster.subscribe((auction, bid) -> {
            assertEquals(bid.getBidAmount(), auctionDao.findById(auction.getId()).getCurrentPrice());
            assertEquals(bid.getBidderId(), auction.getCurrentWinnerId());
            delivered.add(bid);
        });
        service = new AuctionService(auctionDao, itemDao, new AuctionLockManager(), a -> {}, broadcaster);
        Auction auction = createAuction();
        service.startAuction(auction.getId());

        var bid = service.placeBid(auction.getId(), "bidder-1", 100);
        assertThrows(InvalidBidException.class, () -> service.placeBid(auction.getId(), "bidder-2", 100));
        assertEquals(List.of(bid), delivered);
    }

    @Test
    void failedBidTransactionDoesNotNotifyObservers() {
        var broadcaster = new ClientBroadcaster();
        var delivered = new ArrayList<BidTransaction>();
        broadcaster.subscribe((auction, bid) -> delivered.add(bid));
        var failingDao = new InMemoryAuctionDao() {
            @Override public void recordBid(Auction auction, BidTransaction bid, LocalDateTime end) {
                throw new DataAccessException("transaction failed");
            }
        };
        service = new AuctionService(failingDao, itemDao, new AuctionLockManager(), a -> {}, broadcaster);
        Auction auction = createAuction();
        service.startAuction(auction.getId());
        assertThrows(DataAccessException.class, () -> service.placeBid(auction.getId(), "bidder-1", 100));
        assertTrue(delivered.isEmpty());
    }

    @Test
    void overdueAuctionCatchesUpOnceAndPaidAuctionIsPreserved() {
        var events = new ArrayList<AuctionStatus>();
        service = new AuctionService(auctionDao, itemDao, new AuctionLockManager(), a -> events.add(a.getStatus()));
        LocalDateTime end = LocalDateTime.now().minusMinutes(6);
        Auction overdue = service.createAuction("item-1", "seller-1", 100, 10, end.minusHours(1), end);
        Auction paid = service.createAuction("item-1", "seller-1", 100, 10, end.minusHours(1), end);
        paid.setStatus(AuctionStatus.PAID);

        service.autoCloseExpiredAuctions();
        service.autoCloseExpiredAuctions();

        assertEquals(List.of(AuctionStatus.RUNNING, AuctionStatus.FINISHED, AuctionStatus.CANCELED), events);
        assertEquals(AuctionStatus.CANCELED, overdue.getStatus());
        assertEquals(AuctionStatus.PAID, paid.getStatus());
    }

    @Test
    void bidCannotBeReplacedByAnEqualConcurrentBid() throws Exception {
        Auction auction = createAuction();
        service.startAuction(auction.getId());
        var start = new CountDownLatch(1);
        try (var pool = Executors.newFixedThreadPool(8)) {
            var bids = new ArrayList<java.util.concurrent.Future<Boolean>>();
            for (int i = 0; i < 8; i++) {
                String bidder = "bidder-" + i;
                bids.add(pool.submit(() -> {
                    start.await();
                    try {
                        service.placeBid(auction.getId(), bidder, 100);
                        return true;
                    } catch (InvalidBidException expected) {
                        return false;
                    }
                }));
            }
            start.countDown();
            int accepted = 0;
            for (var bid : bids) if (bid.get(5, TimeUnit.SECONDS)) accepted++;
            assertEquals(1, accepted);
        }
    }

    @Test
    void blockedBidInOneRoomAllowsAnotherRoomToCommit() throws Exception {
        var entered = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        auctionDao = new InMemoryAuctionDao() {
            @Override public void recordBid(Auction auction, BidTransaction bid, LocalDateTime end) {
                if ("slow-bidder".equals(bid.getBidderId())) {
                    entered.countDown();
                    try {
                        assertTrue(release.await(8, TimeUnit.SECONDS));
                    } catch (InterruptedException e) {
                        throw new AssertionError(e);
                    }
                }
                super.recordBid(auction, bid, end);
            }
        };
        service = new AuctionService(auctionDao, itemDao);
        Auction first = createAuction();
        Auction second = createAuction();
        service.startAuction(first.getId());
        service.startAuction(second.getId());
        try (var pool = Executors.newFixedThreadPool(2)) {
            var slow = pool.submit(() -> service.placeBid(first.getId(), "slow-bidder", 100));
            try {
                assertTrue(entered.await(5, TimeUnit.SECONDS));
                var independent = pool.submit(() -> service.placeBid(second.getId(), "other-bidder", 100));
                assertEquals("other-bidder", independent.get(3, TimeUnit.SECONDS).getBidderId());
            } finally {
                release.countDown();
            }
            assertEquals("slow-bidder", slow.get(3, TimeUnit.SECONDS).getBidderId());
        }
    }

    private static class InMemoryAuctionDao implements AuctionDao {
        private final Map<String, Auction> auctions = new HashMap<>();
        private int nextId = 1;

        @Override public void insert(Auction auction) {
            if (auction.getId() == null) auction.setId("auction-" + nextId++);
            auctions.put(auction.getId(), auction);
        }
        @Override public Auction findById(String id) { return auctions.get(id); }
        @Override public List<Auction> findAll() { return new ArrayList<>(auctions.values()); }
        @Override public List<String> findDueIds(LocalDateTime now, LocalDateTime paymentCutoff) { return List.copyOf(auctions.keySet()); }
        @Override public List<Auction> findByStatus(AuctionStatus status) {
            return auctions.values().stream().filter(a -> a.getStatus() == status).toList();
        }
        @Override public void update(Auction auction) { auctions.put(auction.getId(), auction); }
        @Override public boolean updateStatus(Auction auction, AuctionStatus status) {
            auction.setStatus(status);
            return true;
        }
        @Override public void recordBid(Auction auction, BidTransaction bid, LocalDateTime endTime) {
            auction.setCurrentPrice(bid.getBidAmount());
            auction.setCurrentWinnerId(bid.getBidderId());
            auction.setEndTime(endTime);
        }
        @Override public void delete(String id) { auctions.remove(id); }
    }

    private static class InMemoryItemDao implements ItemDao {
        private final Map<String, Item> items = new HashMap<>();
        @Override public void insert(Item item) { items.put(item.getId(), item); }
        @Override public Item findById(String id) { return items.get(id); }
        @Override public List<Item> findAll() { return new ArrayList<>(items.values()); }
        @Override public List<Item> findBySellerId(String sellerId) {
            return items.values().stream().filter(i -> sellerId.equals(i.getSellerId())).toList();
        }
        @Override public void update(Item item) { items.put(item.getId(), item); }
        @Override public void delete(String id) { items.remove(id); }
    }
}
