package com.auction.server.pattern.observer;

import com.auction.common.model.Auction;
import com.auction.common.model.BidTransaction;

public interface AuctionSubject {
    void subscribe(AuctionObserver observer);

    void unsubscribe(AuctionObserver observer);

    void notifyBidPlaced(Auction auction, BidTransaction bid);
}
