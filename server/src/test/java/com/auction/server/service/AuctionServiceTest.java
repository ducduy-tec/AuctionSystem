package com.auction.server.service;

import com.auction.common.exception.DataAccessException;
import com.auction.common.model.Auction;
import com.auction.common.model.AuctionStatus;
import com.auction.common.model.item.Art;
import com.auction.server.dao.AuctionDao;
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

    @Test
    void expiryChecksCurrentStateAndPreservesSuccessfulPayment() {
        Auction auction = createAuction();
        service.startAuction(auction.getId());
        service.endAuction(auction.getId());
        auction.setCurrentWinnerId("winner");
        LocalDateTime deadline = auction.getEndTime().plusMinutes(5);
        assertFalse(service.cancelIfUnpaid(auction.getId(), deadline.minusSeconds(1)));
        service.markAsPaid(auction.getId());
        assertFalse(service.cancelIfUnpaid(auction.getId(), deadline));
        assertEquals(AuctionStatus.PAID, auction.getStatus());
    }

    @Test
    void sellerCanDeleteOnlyOpenFinishedOrCanceledAuctions() {
        for (AuctionStatus status : AuctionStatus.values()) {
            Auction auction = createAuction();
            auction.setStatus(status);
            if (status == AuctionStatus.RUNNING || status == AuctionStatus.PAID) {
                assertThrows(IllegalStateException.class, () -> service.deleteAuction(auction, true));
                assertSame(auction, auctionDao.findById(auction.getId()));
            } else {
                service.deleteAuction(auction, true);
                assertNull(auctionDao.findById(auction.getId()));
            }
        }
    }

    @Test
    void unpaidAuctionExpiresAtPaymentDeadline() {
        Auction auction = createAuction();
        service.startAuction(auction.getId());
        service.endAuction(auction.getId());
        assertTrue(service.cancelIfUnpaid(auction.getId(), auction.getEndTime().plusMinutes(5)));
        assertEquals(AuctionStatus.CANCELED, auction.getStatus());
    }

    @Test
    void runningAuctionCanBeCanceledAndCannotResume() {
        Auction auction = createAuction();
        service.startAuction(auction.getId());
        assertThrows(IllegalStateException.class, () -> service.startAuction(auction.getId()));

        service.cancelAuction(auction.getId());

        assertThrows(IllegalStateException.class, () -> service.startAuction(auction.getId()));
        assertThrows(IllegalStateException.class, () -> service.endAuction(auction.getId()));
        assertEquals(AuctionStatus.CANCELED, service.getAuctionById(auction.getId()).getStatus());
    }

    @Test
    void autoCloseFinishesOnlyExpiredRunningAuctions() {
        LocalDateTime pastEnd = LocalDateTime.now().minusHours(1);
        Auction expired = service.createAuction("item-1", "seller-1", 100, 10,
                pastEnd.minusHours(1), pastEnd);
        Auction stillRunning = createAuction();
        Auction stillOpen = createAuction();
        assertEquals(AuctionStatus.OPEN, expired.getStatus());
        service.startDueAuctions();
        service.startAuction(stillRunning.getId());

        service.autoCloseExpiredAuctions();

        assertEquals(AuctionStatus.FINISHED, service.getAuctionById(expired.getId()).getStatus());
        assertEquals(AuctionStatus.RUNNING, service.getAuctionById(stillRunning.getId()).getStatus());
        assertEquals(AuctionStatus.OPEN, service.getAuctionById(stillOpen.getId()).getStatus());
    }

    private Auction createAuction() throws DataAccessException {
        LocalDateTime start = LocalDateTime.now().plusHours(1);
        return service.createAuction("item-1", "seller-1", 100, 10, start, start.plusHours(2));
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
        @Override public void startDueAuctions(LocalDateTime now) {
            findByStatus(AuctionStatus.OPEN).stream().filter(a -> !now.isBefore(a.getStartTime()))
                    .forEach(a -> a.setStatus(AuctionStatus.RUNNING));
        }
        @Override public void delete(String id, String itemIdToDeleteIfUnused) { auctions.remove(id); }
    }
}
