package com.auction.server.service;

import com.auction.common.exception.DataAccessException;
import com.auction.common.model.Auction;
import com.auction.common.model.AuctionStatus;
import com.auction.common.model.BidTransaction;
import com.auction.common.model.item.Art;
import com.auction.common.model.item.Item;
import com.auction.server.dao.AuctionDao;
import com.auction.server.dao.ItemDao;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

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

    private static class InMemoryAuctionDao implements AuctionDao {
        private final Map<String, Auction> auctions = new HashMap<>();
        private int nextId = 1;

        @Override public void insert(Auction auction) {
            if (auction.getId() == null) auction.setId("auction-" + nextId++);
            auctions.put(auction.getId(), auction);
        }
        @Override public Auction findById(String id) { return auctions.get(id); }
        @Override public List<Auction> findAll() { return new ArrayList<>(auctions.values()); }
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
