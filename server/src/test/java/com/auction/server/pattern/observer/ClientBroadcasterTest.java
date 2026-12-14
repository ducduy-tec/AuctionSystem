package com.auction.server.pattern.observer;

import com.auction.common.protocol.dto.AuctionDTO;
import com.auction.common.protocol.dto.BidDTO;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

class ClientBroadcasterTest {
    private final ClientBroadcaster broadcaster = new ClientBroadcaster();

    @Test
    void deliversAuctionAndBidToEachObserverOnceEvenWithDuplicateSubscription() {
        AuctionDTO auction = new AuctionDTO();
        BidDTO bid = new BidDTO();
        List<BidDTO> firstObserverBids = new ArrayList<>();
        List<BidDTO> secondObserverBids = new ArrayList<>();
        AuctionObserver firstObserver = (auctionUpdate, bidUpdate) -> {
            assertSame(auction, auctionUpdate);
            firstObserverBids.add(bidUpdate);
        };
        broadcaster.subscribe(firstObserver);
        broadcaster.subscribe(firstObserver);
        broadcaster.subscribe((auctionUpdate, bidUpdate) -> {
            assertSame(auction, auctionUpdate);
            secondObserverBids.add(bidUpdate);
        });

        broadcaster.notifyBidPlaced(auction, bid);

        assertEquals(List.of(bid), firstObserverBids);
        assertEquals(List.of(bid), secondObserverBids);
    }

    @Test
    void unsubscribedObserverStopsReceivingLaterBids() {
        AuctionDTO auction = new AuctionDTO();
        BidDTO firstBid = new BidDTO();
        BidDTO nextBid = new BidDTO();
        List<BidDTO> receivedBeforeUnsubscribing = new ArrayList<>();
        List<BidDTO> receivedByRemainingObserver = new ArrayList<>();
        AuctionObserver observer = (auctionUpdate, bid) -> receivedBeforeUnsubscribing.add(bid);
        broadcaster.subscribe(observer);
        broadcaster.subscribe((auctionUpdate, bid) -> receivedByRemainingObserver.add(bid));

        broadcaster.notifyBidPlaced(auction, firstBid);
        broadcaster.unsubscribe(observer);
        broadcaster.notifyBidPlaced(auction, nextBid);

        assertEquals(List.of(firstBid), receivedBeforeUnsubscribing);
        assertEquals(List.of(firstBid, nextBid), receivedByRemainingObserver);
    }
}
