package com.auction.server.service;

import com.auction.common.exception.AuctionClosedException;
import com.auction.common.exception.InvalidBidException;
import com.auction.common.model.Auction;
import com.auction.common.model.AuctionStatus;
import com.auction.common.model.BidTransaction;
import com.auction.common.util.AntiSniping;
import com.auction.server.dao.AuctionDao;
import com.auction.server.pattern.observer.AuctionSubject;

import java.time.LocalDateTime;
import java.util.function.Consumer;

public final class BidService {
    private final AuctionService lifecycle;
    private final AuctionDao auctionDao;
    private final AuctionLockManager locks;
    private final AuctionSubject broadcaster;

    BidService(AuctionService lifecycle, AuctionDao auctionDao, AuctionLockManager locks, AuctionSubject broadcaster) {
        this.lifecycle = lifecycle;
        this.auctionDao = auctionDao;
        this.locks = locks;
        this.broadcaster = broadcaster;
    }

    public AuctionService.PlacedBid place(String auctionId, String bidderId, String bidderName, double amount,
                                          Consumer<AuctionService.PlacedBid> acknowledge) {
        try (var guard = locks.acquire(auctionId)) {
            if (!Double.isFinite(amount) || amount <= 0) {
                throw new InvalidBidException("Giá đặt phải là số hữu hạn lớn hơn 0.");
            }
            Auction auction = lifecycle.getAuctionOrThrow(auctionId);
            BidTransaction bid = new BidTransaction(null, auctionId, bidderId, amount);
            lifecycle.advanceLifecycle(auction, bid.getBidTime());
            if (auction.getStatus() != AuctionStatus.RUNNING) {
                throw new AuctionClosedException("Phiên đấu giá không ở trạng thái RUNNING!");
            }
            if (bidderId.equals(auction.getSellerId())) {
                throw new InvalidBidException("Người bán không thể tự đặt giá cho sản phẩm của mình!");
            }
            if (auction.getCurrentWinnerId() != null && amount <= auction.getCurrentPrice()) {
                throw new InvalidBidException("Giá đặt phải cao hơn giá hiện tại.");
            }
            double minBid = (auction.getCurrentWinnerId() == null)
                    ? auction.getCurrentPrice()
                    : auction.getCurrentPrice() + auction.getStepPrice();
            if (amount < minBid) {
                throw new InvalidBidException("Giá đặt phải từ " + (long) minBid + " VND trở lên!");
            }

            LocalDateTime previousEndTime = auction.getEndTime();
            LocalDateTime endTime = AntiSniping.endTimeAfterBid(previousEndTime, bid.getBidTime());
            auctionDao.recordBid(auction, bid, endTime);
            var placed = new AuctionService.PlacedBid(bid, endTime, AntiSniping.wasExtended(previousEndTime, endTime));
            auction.setCurrentPrice(amount);
            auction.setCurrentWinnerId(bidderId);
            auction.setEndTime(endTime);
            // A lost response must not prevent other subscribers from seeing the committed bid.
            try {
                acknowledge.accept(placed);
            } finally {
                broadcaster.notifyBidPlaced(auction, placed, bidderName);
            }
            return placed;
        }
    }
}
