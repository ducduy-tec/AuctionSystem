package com.auction.server.dao.impl;

import com.auction.common.exception.DataAccessException;
import com.auction.common.model.BidTransaction;
import com.auction.server.dao.BidDao;
import com.auction.server.pattern.singleton.DatabaseConnection;

import java.sql.*;
import java.util.ArrayList;
import java.util.List;

public class BidDaoImpl implements BidDao {

    private static final String INSERT_SQL =
            "INSERT INTO bids (auction_id, bidder_id, amount, bid_time) VALUES (?, ?, ?, ?)";
    private static final String SELECT_BIDS =
            "SELECT bids.*, automatic_bid_records.bid_id IS NOT NULL AS automatic FROM bids " +
            "LEFT JOIN automatic_bid_records ON automatic_bid_records.bid_id = bids.id ";
    private static final String SELECT_BY_AUCTION_SQL =
            SELECT_BIDS + "WHERE auction_id = ? ORDER BY bid_time ASC, id ASC";
    private static final String SELECT_BY_BIDDER_SQL =
            SELECT_BIDS + "WHERE bidder_id = ? ORDER BY bid_time ASC, id ASC";

    public int countByAuctionId(Connection conn, String id) {
        try (var query = conn.prepareStatement("SELECT COUNT(*) FROM bids WHERE auction_id = ?")) {
            query.setString(1, id);
            try (var rows = query.executeQuery()) {
                rows.next();
                return rows.getInt(1);
            }
        } catch (SQLException e) {
            throw new DataAccessException("Cannot count bids for auction " + id, e);
        }
    }

    @Override
    public void insert(BidTransaction bid) throws DataAccessException {
        try (Connection conn = DatabaseConnection.getInstance().getConnection()) {
            insert(conn, bid);
        } catch (SQLException e) {
            throw new DataAccessException(
                    "Không thể ghi lượt đặt giá cho phiên id = " + bid.getAuctionId(), e);
        }
    }

    @Override
    public void insert(Connection conn, BidTransaction bid) throws DataAccessException {
        try (PreparedStatement ps = conn.prepareStatement(INSERT_SQL)) {
            ps.setString(1, bid.getAuctionId());
            ps.setString(2, bid.getBidderId());
            ps.setDouble(3, bid.getBidAmount());
            ps.setString(4, bid.getBidTime().toString());
            ps.executeUpdate();

            try (Statement st = conn.createStatement();
                 ResultSet keys = st.executeQuery("SELECT last_insert_rowid()")) {
                if (keys.next()) {
                    bid.setId(String.valueOf(keys.getLong(1)));
                }
            }
            if (bid.isAutomatic()) {
                try (PreparedStatement mark = conn.prepareStatement("INSERT INTO automatic_bid_records (bid_id) VALUES (?)")) {
                    mark.setString(1, bid.getId());
                    mark.executeUpdate();
                }
            }
        } catch (SQLException e) {
            throw new DataAccessException(
                    "Không thể ghi lượt đặt giá cho phiên id = " + bid.getAuctionId(), e);
        }
    }

    @Override
    public List<BidTransaction> findByAuctionId(String auctionId) throws DataAccessException {
        try (Connection conn = DatabaseConnection.getInstance().getConnection()) {
            return findByAuctionId(conn, auctionId);
        } catch (SQLException e) {
            throw new DataAccessException("Không thể lấy lịch sử đặt giá của phiên id = " + auctionId, e);
        }
    }

    @Override
    public List<BidTransaction> findByAuctionId(Connection conn, String auctionId) throws DataAccessException {
        return query(conn, SELECT_BY_AUCTION_SQL, auctionId,
                "Không thể lấy lịch sử đặt giá của phiên id = " + auctionId);
    }

    @Override
    public List<BidTransaction> findByBidderId(String bidderId) throws DataAccessException {
        return query(SELECT_BY_BIDDER_SQL, bidderId,
                "Không thể lấy lịch sử đặt giá của bidder id = " + bidderId);
    }

    private List<BidTransaction> query(String sql, String param, String errorMessage)
            throws DataAccessException {
        try (Connection conn = DatabaseConnection.getInstance().getConnection()) {
            return query(conn, sql, param, errorMessage);
        } catch (SQLException e) {
            throw new DataAccessException(errorMessage, e);
        }
    }

    private List<BidTransaction> query(Connection conn, String sql, String param, String errorMessage)
            throws DataAccessException {
        List<BidTransaction> bids = new ArrayList<>();
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, param);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) bids.add(mapRow(rs));
            }
            return bids;
        } catch (SQLException e) {
            throw new DataAccessException(errorMessage, e);
        }
    }

    private BidTransaction mapRow(ResultSet rs) throws SQLException {
        String id        = String.valueOf(rs.getLong("id"));
        String auctionId = String.valueOf(rs.getLong("auction_id"));
        String bidderId  = String.valueOf(rs.getLong("bidder_id"));
        double amount    = rs.getDouble("amount");
        BidTransaction bid = new BidTransaction(id, auctionId, bidderId, amount);
        bid.setAutomatic(rs.getBoolean("automatic"));
        bid.setBidTime(java.time.LocalDateTime.parse(rs.getString("bid_time")));
        return bid;
    }
}
