package com.auction.server.pattern.observer;

import com.auction.common.protocol.dto.AuctionDTO;
import com.auction.common.protocol.dto.BidDTO;

public interface AuctionSubject {
    void subscribe(AuctionObserver observer);

    void unsubscribe(AuctionObserver observer);

    void notifyBidPlaced(AuctionDTO auction, BidDTO bid);
}
