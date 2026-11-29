package com.auction.server.pattern.observer;

import com.auction.common.model.Auction;
import com.auction.common.model.BidTransaction;

public interface AuctionObserver {
    void onBidPlaced(Auction auction, BidTransaction bid);
}
