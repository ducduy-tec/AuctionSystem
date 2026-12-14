package com.auction.server.service;

import com.auction.common.exception.AuctionClosedException;
import com.auction.common.exception.DataAccessException;
import com.auction.common.exception.InvalidBidException;
import com.auction.common.dto.BidUpdateEvent;
import com.auction.common.model.AutoBid;
import com.auction.common.model.Auction;
import com.auction.common.model.AuctionStatus;
import com.auction.common.model.BidTransaction;
import com.auction.server.concurrency.AuctionLockManager;
import com.auction.server.dao.AutoBidDao;
import com.auction.server.dao.AuctionDao;
import com.auction.server.dao.BidDao;
import com.auction.server.dao.impl.AutoBidDaoImpl;
import com.auction.server.dao.impl.AuctionDaoImpl;
import com.auction.server.dao.impl.BidDaoImpl;
import com.auction.server.pattern.singleton.DatabaseConnection;

import java.sql.Connection;
import java.sql.SQLException;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.PriorityQueue;
import java.util.concurrent.locks.ReentrantLock;

public class AutoBidService {

    private static final Duration ANTI_SNIPE_WINDOW = Duration.ofSeconds(30);
    private static final Duration ANTI_SNIPE_EXTENSION = Duration.ofSeconds(30);
    private static final Comparator<AutoBid> REGISTRATION_ORDER =
            Comparator.comparing(AutoBid::getRegisteredAt,
                            Comparator.nullsLast(Comparator.naturalOrder()))
                    .thenComparing(AutoBid::getId, Comparator.nullsLast(Comparator.naturalOrder()));

    private final AuctionDao auctionDao;
    private final BidDao bidDao;
    private final AutoBidDao autoBidDao;
    private final ConnectionProvider connectionProvider;

    public AutoBidService() {
        this(new AuctionDaoImpl(), new BidDaoImpl(), new AutoBidDaoImpl(),
                () -> DatabaseConnection.getInstance().getConnection());
    }

    public AutoBidService(AuctionDao auctionDao, BidDao bidDao, AutoBidDao autoBidDao) {
        this(auctionDao, bidDao, autoBidDao,
                () -> DatabaseConnection.getInstance().getConnection());
    }

    public AutoBidService(AuctionDao auctionDao, BidDao bidDao, AutoBidDao autoBidDao,
                          ConnectionProvider connectionProvider) {
        this.auctionDao = Objects.requireNonNull(auctionDao, "auctionDao không được null");
        this.bidDao = Objects.requireNonNull(bidDao, "bidDao không được null");
        this.autoBidDao = Objects.requireNonNull(autoBidDao, "autoBidDao không được null");
        this.connectionProvider = Objects.requireNonNull(connectionProvider, "connectionProvider không được null");
    }

    @FunctionalInterface
    public interface ConnectionProvider {
        Connection getConnection() throws SQLException;
    }

    public record Settings(long maxBid, long increment) {}

    public Settings getSettings(String id, String userId) {
        AutoBid rule = getAutoBid(id, userId);
        return rule == null ? null : new Settings((long) rule.getMaxBid(), (long) rule.getIncrement());
    }

    @FunctionalInterface
    public interface BidResultMapper<T> {
        T prepare(Connection connection, Auction auction, List<BidTransaction> bids);
    }

    /** Places a manual bid and resolves all active proxy bids in the same transaction. */
    public BidUpdateEvent placeBidAndResolve(String auctionId, String bidderId, double amount)
            throws DataAccessException {
        return placeBidAndResolve(auctionId, bidderId, amount, (conn, auction, bids) -> toEvent(auction, bids));
    }

    public <T> T placeBidAndResolve(String auctionId, String bidderId, double amount,
            BidResultMapper<T> mapper) {
        requireId(auctionId, "auctionId");
        requireId(bidderId, "bidderId");
        if (!Double.isFinite(amount) || amount <= 0) {
            throw new InvalidBidException("Giá đặt phải là số dương hợp lệ.");
        }

        ReentrantLock lock = AuctionLockManager.lockFor(auctionId);
        lock.lock();
        try (Connection connection = connectionProvider.getConnection()) {
            connection.setAutoCommit(false);
            try {
                Auction auction = requireRunningAuction(connection, auctionId);
                validateBidder(auction, bidderId);
                double minimumBid = auction.getCurrentPrice() + auction.getStepPrice();
                if (amount <= auction.getCurrentPrice() || amount < minimumBid) {
                    throw new InvalidBidException("Giá đặt tối thiểu là " + (long) minimumBid + " VND.");
                }

                BidTransaction manualBid = new BidTransaction(null, auctionId, bidderId, amount);
                bidDao.insert(connection, manualBid);
                auction.setCurrentPrice(amount);
                auction.setCurrentWinnerId(bidderId);
                auction.setStatus(AuctionStatus.RUNNING);
                extendForLastSecondBid(auction, manualBid.getBidTime());
                auctionDao.update(connection, auction);

                List<BidTransaction> newBids = new ArrayList<>();
                newBids.add(manualBid);
                newBids.addAll(resolveAfterBid(connection, auction));
                T result = mapper.prepare(connection, auction, newBids);
                connection.commit();
                return result;
            } catch (RuntimeException e) {
                rollback(connection, e);
                throw e;
            } catch (SQLException e) {
                rollback(connection, e);
                throw new DataAccessException("Không thể đặt giá và xử lý auto bid.", e);
            }
        } catch (SQLException e) {
            throw new DataAccessException("Không thể mở giao dịch đặt giá.", e);
        } finally {
            lock.unlock();
        }
    }

    public BidUpdateEvent enableAutoBid(String auctionId, String bidderId, double maxBid, double increment)
            throws DataAccessException {
        return enableAutoBid(auctionId, bidderId, maxBid, increment, (conn, auction, bids) -> toEvent(auction, bids));
    }

    public <T> T enableAutoBid(String auctionId, String bidderId, double maxBid, double increment,
            BidResultMapper<T> mapper) {
        requireId(auctionId, "auctionId");
        requireId(bidderId, "bidderId");
        if (!Double.isFinite(maxBid) || !Double.isFinite(increment) || maxBid <= 0 || increment <= 0) {
            throw new IllegalArgumentException("Mức tối đa và bước tăng phải là số dương hợp lệ.");
        }

        ReentrantLock lock = AuctionLockManager.lockFor(auctionId);
        lock.lock();
        try (Connection connection = connectionProvider.getConnection()) {
            connection.setAutoCommit(false);
            try {
                Auction auction = requireRunningAuction(connection, auctionId);
                validateBidder(auction, bidderId);
                if (increment < auction.getStepPrice()) {
                    throw new IllegalArgumentException("Bước tăng auto bid không được thấp hơn bước giá của phiên.");
                }
                double minimumBid = auction.getCurrentPrice() + auction.getStepPrice();
                if (maxBid < minimumBid) {
                    throw new IllegalArgumentException("Mức tối đa phải ít nhất là " + (long) minimumBid + " VND.");
                }

                autoBidDao.saveOrUpdate(connection,
                        new AutoBid(null, auctionId, bidderId, maxBid, increment));
                List<BidTransaction> newBids = resolveAfterBid(connection, auction);
                T result = mapper.prepare(connection, auction, newBids);
                connection.commit();
                return result;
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
        try (Connection connection = connectionProvider.getConnection()) {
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
        try (Connection connection = connectionProvider.getConnection()) {
            return autoBidDao.findByAuctionAndBidder(connection, auctionId, bidderId);
        } catch (SQLException e) {
            throw new DataAccessException("Không thể tải cấu hình auto bid.", e);
        }
    }

    /** Resolves automatic responses for bids written by other room clients. */
    public BidUpdateEvent processAfterBid(String auctionId) throws DataAccessException {
        requireId(auctionId, "auctionId");
        ReentrantLock lock = AuctionLockManager.lockFor(auctionId);
        lock.lock();
        try (Connection connection = connectionProvider.getConnection()) {
            connection.setAutoCommit(false);
            try {
                Auction auction = auctionDao.findById(connection, auctionId);
                if (auction == null) {
                    connection.commit();
                    return new BidUpdateEvent(auctionId, 0, null, List.of(), LocalDateTime.now());
                }
                if (auction.getStatus() != AuctionStatus.RUNNING
                        || auction.getEndTime() == null
                        || !LocalDateTime.now().isBefore(auction.getEndTime())) {
                    connection.commit();
                    return toEvent(auction, List.of());
                }
                List<BidTransaction> newBids = resolveAfterBid(connection, auction);
                connection.commit();
                return toEvent(auction, newBids);
            } catch (RuntimeException e) {
                rollback(connection, e);
                throw e;
            } catch (SQLException e) {
                rollback(connection, e);
                throw new DataAccessException("Không thể xử lý auto bid.", e);
            }
        } catch (SQLException e) {
            throw new DataAccessException("Không thể mở giao dịch auto bid.", e);
        } finally {
            lock.unlock();
        }
    }

    private List<BidTransaction> resolveAfterBid(Connection connection, Auction auction) {
        List<AutoBid> activeRules = autoBidDao.findActiveByAuctionId(connection, auction.getId());
        if (activeRules.isEmpty()) return List.of();

        double stepPrice = auction.getStepPrice();
        if (stepPrice <= 0 || !Double.isFinite(stepPrice)) {
            throw new IllegalStateException("Bước giá của phiên đấu giá không hợp lệ.");
        }
        List<BidTransaction> generatedBids = new ArrayList<>();
        while (true) {
            double minimumBid = auction.getCurrentPrice() + stepPrice;
            if (!Double.isFinite(minimumBid) || minimumBid <= auction.getCurrentPrice()) {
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
            if (!Double.isFinite(amount) || amount < minimumBid) return generatedBids;

            BidTransaction automaticBid = new BidTransaction(
                    null, auction.getId(), responder.getBidderId(), amount);
            automaticBid.setAutomatic(true);
            bidDao.insert(connection, automaticBid);
            generatedBids.add(automaticBid);
            auction.setCurrentPrice(amount);
            auction.setCurrentWinnerId(responder.getBidderId());
            auction.setStatus(AuctionStatus.RUNNING);
            extendForLastSecondBid(auction, automaticBid.getBidTime());
            auctionDao.update(connection, auction);
        }
    }

    private static BidUpdateEvent toEvent(Auction auction, List<BidTransaction> newBids) {
        return new BidUpdateEvent(auction.getId(), auction.getCurrentPrice(),
                auction.getCurrentWinnerId(), newBids, LocalDateTime.now());
    }

    private Auction requireRunningAuction(Connection connection, String auctionId) {
        Auction auction = auctionDao.findById(connection, auctionId);
        if (auction == null) {
            throw new IllegalArgumentException("Không tìm thấy phiên đấu giá.");
        }
        if (auction.getStatus() != AuctionStatus.RUNNING
                || auction.getEndTime() == null
                || !LocalDateTime.now().isBefore(auction.getEndTime())) {
            throw new AuctionClosedException("Chỉ có thể đặt giá khi phiên đang diễn ra.");
        }
        return auction;
    }

    private static void validateBidder(Auction auction, String bidderId) {
        if (Objects.equals(auction.getSellerId(), bidderId)) {
            throw new InvalidBidException("Người bán không thể đặt giá cho phiên của mình.");
        }
        if (auction.getStepPrice() <= 0 || !Double.isFinite(auction.getStepPrice())) {
            throw new IllegalStateException("Bước giá của phiên đấu giá không hợp lệ.");
        }
    }

    private static void extendForLastSecondBid(Auction auction, LocalDateTime bidTime) {
        LocalDateTime endTime = auction.getEndTime();
        if (endTime != null && bidTime != null && bidTime.isBefore(endTime)
                && Duration.between(bidTime, endTime).compareTo(ANTI_SNIPE_WINDOW) <= 0) {
            auction.setEndTime(endTime.plus(ANTI_SNIPE_EXTENSION));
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
