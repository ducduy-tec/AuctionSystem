package com.auction.server.service;

import com.auction.common.exception.AuctionClosedException;
import com.auction.common.exception.DataAccessException;
import com.auction.common.exception.InvalidBidException;
import com.auction.common.model.Auction;
import com.auction.common.model.AuctionStatus;
import com.auction.common.model.BidTransaction;
import com.auction.common.model.item.Item;
import com.auction.server.dao.AuctionDao;
import com.auction.server.dao.BidDao;
import com.auction.server.dao.ItemDao;
import com.auction.server.dao.impl.AuctionDaoImpl;
import com.auction.server.dao.impl.BidDaoImpl;
import com.auction.server.dao.impl.ItemDaoImpl;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

public class AuctionService {

    private final AuctionDao auctionDao;
    private final ItemDao itemDao;

    public AuctionService() {
        this.auctionDao = new AuctionDaoImpl();
        this.itemDao = new ItemDaoImpl();
    }

    public AuctionService(AuctionDao auctionDao, ItemDao itemDao) {
        this.auctionDao = java.util.Objects.requireNonNull(auctionDao, "auctionDao không được null");
        this.itemDao = java.util.Objects.requireNonNull(itemDao, "itemDao không được null");
    }

    public Auction createAuction(String itemId, String sellerId, double startPrice, double stepPrice,
                                 LocalDateTime startTime, LocalDateTime endTime) throws DataAccessException {
        if (itemId == null || itemId.isBlank()) {
            throw new IllegalArgumentException("Mã sản phẩm (itemId) không được để trống!");
        }
        if (sellerId == null || sellerId.isBlank()) {
            throw new IllegalArgumentException("Mã người bán (sellerId) không được để trống!");
        }
        if (startPrice <= 0) {
            throw new IllegalArgumentException("Giá khởi điểm phải lớn hơn 0!");
        }
        if (stepPrice <= 0) {
            throw new IllegalArgumentException("Bước giá phải lớn hơn 0!");
        }
        if (startTime == null || endTime == null) {
            throw new IllegalArgumentException("Thời gian bắt đầu và kết thúc không được để trống!");
        }
        if (!endTime.isAfter(startTime)) {
            throw new IllegalArgumentException("Thời gian kết thúc phải diễn ra sau thời gian bắt đầu!");
        }
        Item item = itemDao.findById(itemId);
        if (item == null) {
            throw new IllegalArgumentException("Sản phẩm có ID " + itemId + " không tồn tại trên hệ thống!");
        }
        if (!item.getSellerId().equals(sellerId)) {
            throw new IllegalArgumentException("Bạn không phải là chủ sở hữu của sản phẩm này để tạo phiên đấu giá!");
        }
        Auction auction = new Auction();
        auction.setItemId(itemId);
        auction.setSellerId(sellerId);
        auction.setCurrentPrice(startPrice);
        auction.setStepPrice(stepPrice);
        auction.setStartTime(startTime);
        auction.setEndTime(endTime);
        auction.setCurrentWinnerId(null);
        auction.setStatus(AuctionStatus.OPEN);

        auctionDao.insert(auction);

        return auction;
    }

    public synchronized BidTransaction placeBid(String auctionId, String bidderId, double amount) throws DataAccessException {
        Auction auction = getAuctionOrThrow(auctionId);
        if (auction.getStatus() != AuctionStatus.RUNNING) {
            throw new AuctionClosedException("Phiên đấu giá không ở trạng thái RUNNING!");
        }
        if (auction.getEndTime() != null && LocalDateTime.now().isAfter(auction.getEndTime())) {
            auction.setStatus(AuctionStatus.FINISHED);
            auctionDao.update(auction);
            throw new AuctionClosedException("Phiên đấu giá đã kết thúc!");
        }
        if (bidderId.equals(auction.getSellerId())) {
            throw new InvalidBidException("Người bán không thể tự đặt giá cho sản phẩm của mình!");
        }
        double minBid = (auction.getCurrentWinnerId() == null)
                ? auction.getCurrentPrice()
                : auction.getCurrentPrice() + auction.getStepPrice();
        if (amount < minBid) {
            throw new InvalidBidException("Giá đặt phải từ " + (long) minBid + " VND trở lên!");
        }

        auction.setCurrentPrice(amount);
        auction.setCurrentWinnerId(bidderId);
        auctionDao.update(auction);

        BidDao bidDao = new BidDaoImpl();
        BidTransaction bid = new BidTransaction(UUID.randomUUID().toString(), auctionId, bidderId, amount);
        bidDao.insert(bid);
        return bid;
    }

    public void startAuction(String auctionId) throws DataAccessException {
        Auction auction = getAuctionOrThrow(auctionId);
        if (auction.getStatus() != AuctionStatus.OPEN) {
            throw new IllegalStateException("Chỉ phiên đang ở trạng thái OPEN mới có thể bắt đầu!");
        }
        auction.setStatus(AuctionStatus.RUNNING);
        auctionDao.update(auction);
    }

    public void endAuction(String auctionId) throws DataAccessException {
        Auction auction = getAuctionOrThrow(auctionId);
        if (auction.getStatus() != AuctionStatus.RUNNING) {
            throw new IllegalStateException("Chỉ phiên đang diễn ra (RUNNING) mới có thể kết thúc!");
        }
        auction.setStatus(AuctionStatus.FINISHED);
        auctionDao.update(auction);
    }

    public void cancelAuction(String auctionId) throws DataAccessException {
        Auction auction = getAuctionOrThrow(auctionId);
        if (auction.getStatus() == AuctionStatus.FINISHED || auction.getStatus() == AuctionStatus.PAID) {
            throw new IllegalStateException("Không thể hủy phiên đấu giá đã kết thúc hoặc đã thanh toán!");
        }
        auction.setStatus(AuctionStatus.CANCELED);
        auctionDao.update(auction);
    }

    public void markAsPaid(String auctionId) throws DataAccessException {
        Auction auction = getAuctionOrThrow(auctionId);
        if (auction.getStatus() != AuctionStatus.FINISHED) {
            throw new IllegalStateException("Chỉ phiên đã kết thúc (FINISHED) mới có thể chuyển sang PAID!");
        }
        if (auction.getCurrentWinnerId() == null) {
            throw new IllegalStateException("Phiên đấu giá này không có người thắng cuộc để thanh toán!");
        }
        auction.setStatus(AuctionStatus.PAID);
        auctionDao.update(auction);
    }

    private Auction getAuctionOrThrow(String auctionId) throws DataAccessException {
        if (auctionId == null || auctionId.isBlank()) {
            throw new IllegalArgumentException("Mã phiên đấu giá (auctionId) không được để trống!");
        }
        Auction auction = auctionDao.findById(auctionId);
        if (auction == null) {
            throw new IllegalArgumentException("Không tìm thấy phiên đấu giá với ID: " + auctionId);
        }
        return auction;
    }

    public Auction getAuctionById(String auctionId) throws DataAccessException {
        return getAuctionOrThrow(auctionId);
    }

    public List<Auction> getAllAuctions() throws DataAccessException {
        return auctionDao.findAll();
    }

    public List<Auction> getRunningAuctions() throws DataAccessException {
        return auctionDao.findByStatus(AuctionStatus.RUNNING);
    }

    public List<Auction> getFinishedAuctions() {
        return auctionDao.findByStatus(AuctionStatus.FINISHED);
    }

    public boolean paymentExpired(Auction auction, LocalDateTime now) {
        return auction.getEndTime() != null && !now.isBefore(auction.getEndTime().plusMinutes(5));
    }

    public boolean cancelIfUnpaid(String id, LocalDateTime now) {
        Auction auction = getAuctionOrThrow(id);
        if (auction.getStatus() != AuctionStatus.FINISHED || !paymentExpired(auction, now)) return false;
        auction.setStatus(AuctionStatus.CANCELED);
        auctionDao.update(auction);
        return true;
    }
    public void autoCloseExpiredAuctions() throws DataAccessException {
        List<Auction> runningAuctions = auctionDao.findByStatus(AuctionStatus.RUNNING);
        LocalDateTime now = LocalDateTime.now();

        for (Auction auction : runningAuctions) {
            if (auction.getEndTime() == null || now.isBefore(auction.getEndTime())) continue;
            var lock = com.auction.server.concurrency.AuctionLockManager.lockFor(auction.getId());
            lock.lock();
            try {
                Auction fresh = getAuctionOrThrow(auction.getId());
                if (fresh.getStatus() == AuctionStatus.RUNNING && !now.isBefore(fresh.getEndTime())) {
                    endAuction(fresh.getId());
                }
            } finally {
                lock.unlock();
            }
        }
    }
}
