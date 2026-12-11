package com.auction.server.service;

import com.auction.common.exception.AuctionClosedException;
import com.auction.common.exception.DataAccessException;
import com.auction.common.exception.InvalidBidException;
import com.auction.common.model.Auction;
import com.auction.common.model.AuctionStatus;
import com.auction.common.model.BidTransaction;
import com.auction.common.model.item.Item;
import com.auction.common.util.AntiSniping;
import com.auction.server.dao.AuctionDao;
import com.auction.server.dao.ItemDao;
import com.auction.server.dao.impl.AuctionDaoImpl;
import com.auction.server.dao.impl.ItemDaoImpl;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.function.Consumer;
import java.util.List;

public class AuctionService {

    public static final Duration PAYMENT_GRACE = Duration.ofMinutes(5);
    private final AuctionLockManager locks;
    private final Consumer<Auction> statusChanged;
    private final AuctionDao auctionDao;
    private final ItemDao itemDao;

    public AuctionService() {
        this(new AuctionDaoImpl(), new ItemDaoImpl());
    }

    public AuctionService(AuctionDao auctionDao, ItemDao itemDao) {
        this(auctionDao, itemDao, AuctionLockManager.shared(), auction -> {});
    }

    public AuctionService(AuctionDao auctionDao, ItemDao itemDao, AuctionLockManager locks, Consumer<Auction> statusChanged) {
        this.locks = locks;
        this.statusChanged = statusChanged;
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

    public BidTransaction placeBid(String auctionId, String bidderId, double amount) throws DataAccessException {
        return placeBidWithDeadline(auctionId, bidderId, amount).bid();
    }

    public PlacedBid placeBidWithDeadline(String auctionId, String bidderId, double amount) {
        try (var guard = locks.acquire(auctionId)) {
            if (!Double.isFinite(amount) || amount <= 0) {
                throw new InvalidBidException("Giá đặt phải là số hữu hạn lớn hơn 0.");
            }
            Auction auction = getAuctionOrThrow(auctionId);
            BidTransaction bid = new BidTransaction(null, auction.getId(), bidderId, amount);
            advanceLifecycle(auction, bid.getBidTime());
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
            return new PlacedBid(bid, endTime, AntiSniping.wasExtended(previousEndTime, endTime));
        }
    }

    public record PlacedBid(BidTransaction bid, LocalDateTime endTime, boolean extended) {}

    public void startAuction(String auctionId) throws DataAccessException {
        try (var guard = locks.acquire(auctionId)) {
            Auction auction = getAuctionOrThrow(auctionId);
            if (auction.getStatus() != AuctionStatus.OPEN) {
                throw new IllegalStateException("Chỉ phiên đang ở trạng thái OPEN mới có thể bắt đầu!");
            }
            changeStatus(auction, AuctionStatus.RUNNING);
        }
    }

    public void endAuction(String auctionId) throws DataAccessException {
        try (var guard = locks.acquire(auctionId)) {
            Auction auction = getAuctionOrThrow(auctionId);
            if (auction.getStatus() != AuctionStatus.RUNNING) {
                throw new IllegalStateException("Chỉ phiên đang diễn ra (RUNNING) mới có thể kết thúc!");
            }
            changeStatus(auction, AuctionStatus.FINISHED);
        }
    }

    public void cancelAuction(String auctionId) throws DataAccessException {
        try (var guard = locks.acquire(auctionId)) {
            Auction auction = getAuctionOrThrow(auctionId);
            advanceLifecycle(auction, LocalDateTime.now());
            if (auction.getStatus() == AuctionStatus.CANCELED) return;
            if (auction.getStatus() == AuctionStatus.FINISHED || auction.getStatus() == AuctionStatus.PAID) {
                throw new IllegalStateException("Không thể hủy phiên đấu giá đã kết thúc hoặc đã thanh toán!");
            }
            changeStatus(auction, AuctionStatus.CANCELED);
        }
    }

    public void markAsPaid(String auctionId) throws DataAccessException {
        try (var guard = locks.acquire(auctionId)) {
            Auction auction = getAuctionOrThrow(auctionId);
            advanceLifecycle(auction, LocalDateTime.now());
            if (auction.getStatus() != AuctionStatus.FINISHED) {
                throw new IllegalStateException("Chỉ phiên đã kết thúc (FINISHED) mới có thể chuyển sang PAID!");
            }
            if (auction.getCurrentWinnerId() == null) {
                throw new IllegalStateException("Phiên đấu giá này không có người thắng cuộc để thanh toán!");
            }
            changeStatus(auction, AuctionStatus.PAID);
        }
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
        Auction auction = findCurrentAuction(auctionId);
        if (auction == null) throw new IllegalArgumentException("Không tìm thấy phiên đấu giá với ID: " + auctionId);
        return auction;
    }

    public Auction findCurrentAuction(String auctionId) {
        try (var guard = locks.acquire(auctionId)) {
            Auction auction = auctionDao.findById(auctionId);
            if (auction != null) advanceLifecycle(auction, LocalDateTime.now());
            return auction;
        }
    }

    public List<Auction> getAllAuctions() throws DataAccessException {
        return auctionDao.findAll();
    }

    public List<Auction> getRunningAuctions() throws DataAccessException {
        return auctionDao.findByStatus(AuctionStatus.RUNNING);
    }

    public void autoCloseExpiredAuctions() throws DataAccessException {
        LocalDateTime now = LocalDateTime.now();
        for (String id : auctionDao.findDueIds(now, now.minus(PAYMENT_GRACE))) {
            try (var guard = locks.tryAcquire(id)) {
                if (guard == null) continue; // A later scan retries this room without delaying other rooms.
                Auction auction = auctionDao.findById(id);
                if (auction != null) advanceLifecycle(auction, LocalDateTime.now());
            } catch (RuntimeException ex) {
                System.getLogger(getClass().getName()).log(System.Logger.Level.ERROR, "Lỗi cập nhật phiên " + id, ex);
            }
        }
    }

    private void advanceLifecycle(Auction auction, LocalDateTime now) {
        if (auction.getStatus() == AuctionStatus.OPEN && !now.isBefore(auction.getStartTime())) {
            changeStatus(auction, AuctionStatus.RUNNING);
        }
        if (auction.getStatus() == AuctionStatus.RUNNING && !now.isBefore(auction.getEndTime())) {
            changeStatus(auction, AuctionStatus.FINISHED);
        }
        if (auction.getStatus() == AuctionStatus.FINISHED && !now.isBefore(auction.getEndTime().plus(PAYMENT_GRACE))) {
            changeStatus(auction, AuctionStatus.CANCELED);
        }
    }

    private void changeStatus(Auction auction, AuctionStatus status) {
        if (!auctionDao.updateStatus(auction, status)) throw new IllegalStateException("Phiên đã thay đổi.");
        auction.setStatus(status);
        statusChanged.accept(auction);
    }
}
