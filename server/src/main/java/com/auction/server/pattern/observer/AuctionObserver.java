package com.auction.server.pattern.observer;

import com.auction.common.protocol.dto.AuctionDTO;
import com.auction.common.protocol.dto.BidDTO;

public interface AuctionObserver {
    void onBidPlaced(AuctionDTO auction, BidDTO bid);
}
