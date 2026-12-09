package com.auction.server.service;

import com.auction.common.exception.DataAccessException;
import com.auction.common.dto.BidUpdateEvent;
import com.auction.common.model.AutoBid;
import com.auction.common.model.Auction;
import com.auction.common.model.AuctionStatus;
import com.auction.common.model.BidTransaction;
import com.auction.server.concurrency.AuctionLockManager;
import com.auction.server.dao.AutoBidDao;
import com.auction.server.dao.AuctionDao;
import com.auction.server.dao.BidDao;
import com.auction.server.pattern.singleton.DatabaseConnection;

import java.sql.Connection;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.PriorityQueue;
import java.util.concurrent.locks.ReentrantLock;

public class AutoBidService {

    private static final Comparator<AutoBid> REGISTRATION_ORDER =
            Comparator.comparing(AutoBid::getRegisteredAt,
                            Comparator.nullsLast(Comparator.naturalOrder()))
                    .thenComparing(AutoBid::getId, Comparator.nullsLast(Comparator.naturalOrder()));

    private final AuctionDao auctionDao;
    private final BidDao bidDao;
    private final AutoBidDao autoBidDao;

    public AutoBidService(AuctionDao auctionDao, BidDao bidDao, AutoBidDao autoBidDao) {
        this.auctionDao = Objects.requireNonNull(auctionDao, "auctionDao không được null");
        this.bidDao = Objects.requireNonNull(bidDao, "bidDao không được null");
        this.autoBidDao = Objects.requireNonNull(autoBidDao, "autoBidDao không được null");
    }

    public BidUpdateEvent enableAutoBid(String auctionId, String bidderId, double maxBid, double increment)
            throws DataAccessException {
        requireId(auctionId, "auctionId");
        requireId(bidderId, "bidderId");
        if (!Double.isFinite(maxBid) || !Double.isFinite(increment) || maxBid <= 0 || increment <= 0) {
            throw new IllegalArgumentException("Mức tối đa và bước tăng phải là số dương hợp lệ.");
        }

        ReentrantLock lock = AuctionLockManager.lockFor(auctionId);
        lock.lock();
        try (Connection connection = DatabaseConnection.getInstance().getConnection()) {
            connection.setAutoCommit(false);
            try {
                Auction auction = requireRunningAuction(connection, auctionId);
                validateBidder(auction, bidderId);
                if (increment < auction.getStepPrice()) {
                    throw new IllegalArgumentException("Bước tăng auto bid không được thấp hơn bước giá của phiên.");
                }
                double minimumBid = auction.getCurrentPrice() + auction.getStepPrice();
                if (maxBid < minimumBid) {
                    throw new IllegalArgumentException("Mức tối đa phải ít nhất là " + minimumBid + ".");
                }

                AutoBid autoBid = new AutoBid(null, auctionId, bidderId, maxBid, increment);
                autoBidDao.saveOrUpdate(connection, autoBid);
                List<BidTransaction> newBids = resolveAfterBid(connection, auction);
                connection.commit();
                return new BidUpdateEvent(auctionId, auction.getCurrentPrice(), auction.getCurrentWinnerId(),
                        newBids, LocalDateTime.now());
            } catch (RuntimeException e) {
                rollback(connection, e);
                throw e;
            } catch (SQLException e) {
                rollback(connection, e);
                throw new DataAccessException("Không thể bật auto bid.", e);
            }
        } catch (SQLException e) {
            throw new DataAccessException("Không thể mở giao dịch auto bid.", e);
        } finally {
            lock.unlock();
        }
    }

    public void disableAutoBid(String auctionId, String bidderId) throws DataAccessException {
        requireId(auctionId, "auctionId");
        requireId(bidderId, "bidderId");

        ReentrantLock lock = AuctionLockManager.lockFor(auctionId);
        lock.lock();
        try (Connection connection = DatabaseConnection.getInstance().getConnection()) {
            connection.setAutoCommit(false);
            try {
                autoBidDao.deactivate(connection, auctionId, bidderId);
                connection.commit();
            } catch (RuntimeException e) {
                rollback(connection, e);
                throw e;
            } catch (SQLException e) {
                rollback(connection, e);
                throw new DataAccessException("Không thể tắt auto bid.", e);
            }
        } catch (SQLException e) {
            throw new DataAccessException("Không thể mở giao dịch tắt auto bid.", e);
        } finally {
            lock.unlock();
        }
    }

    public AutoBid getAutoBid(String auctionId, String bidderId) throws DataAccessException {
        requireId(auctionId, "auctionId");
        requireId(bidderId, "bidderId");
        try (Connection connection = DatabaseConnection.getInstance().getConnection()) {
            return autoBidDao.findByAuctionAndBidder(connection, auctionId, bidderId);
        } catch (SQLException e) {
            throw new DataAccessException("Không thể tải cấu hình auto bid.", e);
        }
    }

    /** Called by BidService inside the same database transaction as the triggering bid. */
    List<BidTransaction> resolveAfterBid(Connection connection, Auction auction) {
        List<AutoBid> activeRules = autoBidDao.findActiveByAuctionId(connection, auction.getId());
        List<BidTransaction> generatedBids = new ArrayList<>();
        double stepPrice = auction.getStepPrice();
        if (stepPrice <= 0 || !Double.isFinite(stepPrice)) {
            throw new IllegalStateException("Bước giá của phiên đấu giá không hợp lệ.");
        }

        while (true) {
            double minimumBid = auction.getCurrentPrice() + stepPrice;
            if (minimumBid <= auction.getCurrentPrice()) {
                throw new IllegalStateException("Bước giá quá nhỏ so với giá hiện tại.");
            }

            PriorityQueue<AutoBid> queue = new PriorityQueue<>(REGISTRATION_ORDER);
            queue.addAll(activeRules);
            AutoBid responder = null;
            while (!queue.isEmpty()) {
                AutoBid candidate = queue.poll();
                if (!Objects.equals(candidate.getBidderId(), auction.getCurrentWinnerId())
                        && candidate.getMaxBid() >= minimumBid) {
                    responder = candidate;
                    break;
                }
            }
            if (responder == null) return generatedBids;

            double raiseBy = Math.max(stepPrice, responder.getIncrement());
            double amount = Math.min(responder.getMaxBid(), auction.getCurrentPrice() + raiseBy);
            if (amount < minimumBid) return generatedBids;

            BidTransaction automaticBid = new BidTransaction(
                    null, auction.getId(), responder.getBidderId(), amount);
            bidDao.insert(connection, automaticBid);
            generatedBids.add(automaticBid);

            auction.setCurrentPrice(amount);
            auction.setCurrentWinnerId(responder.getBidderId());
            auction.setStatus(AuctionStatus.RUNNING);
            auctionDao.update(connection, auction);
        }
    }

    private Auction requireRunningAuction(Connection connection, String auctionId) {
        Auction auction = auctionDao.findById(connection, auctionId);
        if (auction == null) {
            throw new IllegalArgumentException("Không tìm thấy phiên đấu giá.");
        }
        if (auction.getStatus() != AuctionStatus.RUNNING
                || auction.getEndTime() == null
                || !LocalDateTime.now().isBefore(auction.getEndTime())) {
            throw new IllegalStateException("Chỉ có thể bật auto bid khi phiên đang diễn ra.");
        }
        return auction;
    }

    private static void validateBidder(Auction auction, String bidderId) {
        if (Objects.equals(auction.getSellerId(), bidderId)) {
            throw new IllegalArgumentException("Người bán không thể bật auto bid cho phiên của mình.");
        }
        if (auction.getStepPrice() <= 0 || !Double.isFinite(auction.getStepPrice())) {
            throw new IllegalStateException("Bước giá của phiên đấu giá không hợp lệ.");
        }
    }

    private static void requireId(String value, String name) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(name + " không được để trống.");
        }
    }

    private static void rollback(Connection connection, RuntimeException original) {
        try {
            connection.rollback();
        } catch (SQLException rollbackError) {
            original.addSuppressed(rollbackError);
        }
    }

    private static void rollback(Connection connection, SQLException original) {
        try {
            connection.rollback();
        } catch (SQLException rollbackError) {
            original.addSuppressed(rollbackError);
        }
    }
}
