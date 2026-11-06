package com.auction.server.pattern.singleton;

import com.auction.common.exception.DataAccessException;
import com.auction.common.model.Auction;
import com.auction.common.model.AuctionStatus;
import com.auction.common.model.BidTransaction;
import com.auction.server.dao.AuctionDao;
import com.auction.server.dao.BidDao;
import com.auction.server.dao.impl.AuctionDaoImpl;
import com.auction.server.dao.impl.BidDaoImpl;

import java.time.LocalDateTime;
import java.util.List;

public class AuctionManager {

    *
    private static volatile AuctionManager instance;

    private final AuctionDao auctionDao;
    private final BidDao bidDao;

    private AuctionManager() {
        this.auctionDao = new AuctionDaoImpl();
        this.bidDao = new BidDaoImpl();
    }

    public static AuctionManager getInstance() {
        if (instance == null) {
            synchronized (AuctionManager.class) {
                if (instance == null) {
                    instance = new AuctionManager();
                }
            }
        }
        return instance;
    }

    /**
     * Nghiệp vụ cốt lõi: Đặt giá (Place Bid)
     * Dùng 'synchronized' để tránh Race Condition khi nhiều luồng cùng đặt giá vào 1 phiên.
     */
    public synchronized boolean placeBid(String auctionId, String bidderId, double amount) throws DataAccessException {
        Auction auction = auctionDao.findById(auctionId);
        if (auction == null) {
     * 
            throw new IllegalArgumentException("Không tìm thấy phiên đấu giá id: " + auctionId);
        }

        if (auction.getStatus() != AuctionStatus.RUNNING) {
            throw new IllegalStateException("Phiên đấu giá hiện không ở trạng thái RUNNING!");
        }

        LocalDateTime now = LocalDateTime.now();
        if (now.isAfter(auction.getEndTime())) {
            auction.setStatus(AuctionStatus.FINISHED);
            auctionDao.update(auction);
            throw new IllegalStateException("Phiên đấu giá đã kết thúc!");
        }

        double minValidBid = auction.getCurrentPrice() + auction.getStepPrice();
        if (amount < minValidBid) {
            throw new IllegalArgumentException("Giá đặt tối thiểu hợp lệ phải là: " + minValidBid);
        }

        if (bidderId.equals(auction.getSellerId())) {
            throw new IllegalArgumentException("Người bán không thể tự đặt giá cho sản phẩm của mình!");
        }

        auction.setCurrentPrice(amount);
        auction.setCurrentWinnerId(bidderId);
        auctionDao.update(auction);

        BidTransaction transaction = new BidTransaction(null, auctionId, bidderId, amount);
        bidDao.insert(transaction);

        return true;
    }

    /** Mở phiên đấu giá */
    public synchronized void startAuction(String auctionId) throws DataAccessException {
        Auction auction = auctionDao.findById(auctionId);
        if (auction != null && auction.getStatus() == AuctionStatus.OPEN) {
            auction.setStatus(AuctionStatus.RUNNING);
            auctionDao.update(auction);
        }
    }

    /** Kết thúc phiên đấu giá */
    public synchronized void endAuction(String auctionId) throws DataAccessException {
        Auction auction = auctionDao.findById(auctionId);
        if (auction != null && auction.getStatus() == AuctionStatus.RUNNING) {
            auction.setStatus(AuctionStatus.FINISHED);
            auctionDao.update(auction);
        }
    }

    /** Hủy phiên đấu giá */
    public synchronized void cancelAuction(String auctionId) throws DataAccessException {
        Auction auction = auctionDao.findById(auctionId);
        if (auction != null) {
            auction.setStatus(AuctionStatus.CANCELED);
            auctionDao.update(auction);
        }
    }

    /** Lấy danh sách các phiên đang chạy */
    public List<Auction> getRunningAuctions() throws DataAccessException {
        return auctionDao.findByStatus(AuctionStatus.RUNNING);
    }

    /** Lấy chi tiết một phiên đấu giá */
    public Auction getAuctionById(String auctionId) throws DataAccessException {
        return auctionDao.findById(auctionId);
    }
}
