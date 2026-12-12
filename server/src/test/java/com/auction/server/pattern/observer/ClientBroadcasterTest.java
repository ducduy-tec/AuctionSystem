package com.auction.server.pattern.observer;

import com.auction.common.model.Auction;
import com.auction.common.model.BidTransaction;
import org.junit.jupiter.api.Test;
import java.util.ArrayList;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class ClientBroadcasterTest {
    @Test
    void subscriptionChangesDuringDeliveryApplyToTheNextBid() {
        var broadcaster = new ClientBroadcaster();
        var calls = new ArrayList<String>();
        AuctionObserver second = (auction, bid) -> calls.add("second:" + bid.getId());
        AuctionObserver third = (auction, bid) -> calls.add("third:" + bid.getId());
        broadcaster.subscribe((auction, bid) -> {
            calls.add("first:" + bid.getId());
            broadcaster.unsubscribe(second);
            broadcaster.subscribe(third);
        });
        broadcaster.subscribe(second);
        broadcaster.subscribe(second);
        var auction = new Auction();
        broadcaster.notifyBidPlaced(auction, new BidTransaction("1", "room", "bidder", 100));
        broadcaster.notifyBidPlaced(auction, new BidTransaction("2", "room", "other", 110));
        assertEquals(List.of("first:1", "second:1", "first:2", "third:2"), calls);
    }
}
