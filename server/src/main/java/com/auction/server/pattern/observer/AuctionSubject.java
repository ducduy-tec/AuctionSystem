package com.auction.server.pattern.observer;

import com.auction.common.model.Auction;
import com.auction.common.model.BidTransaction;

import com.auction.server.service.AuctionService.PlacedBid;

public interface AuctionSubject {
    void subscribe(AuctionObserver observer);

    void unsubscribe(AuctionObserver observer);

    void notifyBidPlaced(Auction auction, BidTransaction bid);
    default void notifyBidPlaced(Auction auction, PlacedBid placed, String bidderName) {
        notifyBidPlaced(auction, placed.bid());
    }
}
