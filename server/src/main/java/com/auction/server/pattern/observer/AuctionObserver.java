package com.auction.server.pattern.observer;

import com.auction.common.model.Auction;
import com.auction.common.model.BidTransaction;

import com.auction.server.service.AuctionService.PlacedBid;

public interface AuctionObserver {
    void onBidPlaced(Auction auction, BidTransaction bid);
    default void onBidPlaced(Auction auction, PlacedBid placed, String bidderName) {
        onBidPlaced(auction, placed.bid());
    }
}
