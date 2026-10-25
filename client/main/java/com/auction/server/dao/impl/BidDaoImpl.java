package com.auction.server.dao.impl;

import com.auction.common.exception.DataAccessException;
import com.auction.common.model.BidTransaction;
import com.auction.server.dao.BidDao;
import com.auction.server.pattern.singleton.DatabaseConnection;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

public class BidDaoImpl implements BidDao {
    private static final String INSERT_SQL =
            "INSERT INTO bids (auction_id, bidder_id, amount, bid_time) VALUES (?, ?, ?, ?)";
    private static final String SELECT_BY_AUCTION_SQL =
            "SELECT * FROM bids WHERE auction_id = ? ORDER BY bid_time ASC, id ASC";
    private static final String SELECT_BY_BIDDER_SQL =
            "SELECT * FROM bids WHERE bidder_id = ? ORDER BY bid_time ASC, id ASC";

    @Override
    public void insert(BidTransaction bid) throws DataAccessException {
        try (Connection conn = DatabaseConnection.getInstance().getConnection();
             PreparedStatement ps = conn.prepareStatement(INSERT_SQL)) {
            ps.setInt(1, bid.getAuctionId());
            ps.setInt(2, bid.getBidderId());
            ps.setDouble(3, bid.getAmount());
            ps.setString(4, bid.getBidTime().toString());
            ps.executeUpdate();

            bid.setId(JdbcUtil.getLastInsertId(conn));
        } catch (SQLException e) {
            throw new DataAccessException(
                    "Không thể ghi lượt đặt giá cho phiên id = " + bid.getAuctionId(), e);
        }
    }

    @Override
    public List<BidTransaction> findByAuctionId(int auctionId) throws DataAccessException {
        return query(
                SELECT_BY_AUCTION_SQL,
                auctionId,
                "Không thể lấy lịch sử đặt giá của phiên id = " + auctionId);
    }

    @Override
    public List<BidTransaction> findByBidderId(int bidderId) throws DataAccessException {
        return query(
                SELECT_BY_BIDDER_SQL,
                bidderId,
                "Không thể lấy lịch sử đặt giá của bidder id = " + bidderId);
    }

    private List<BidTransaction> query(String sql, int param, String errorMessage)
            throws DataAccessException {
        List<BidTransaction> bids = new ArrayList<>();
        try (Connection conn = DatabaseConnection.getInstance().getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, param);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    bids.add(mapRow(rs));
                }
            }
            return bids;
        } catch (SQLException e) {
            throw new DataAccessException(errorMessage, e);
        }
    }

    private BidTransaction mapRow(ResultSet rs) throws SQLException {
        return new BidTransaction(
                rs.getInt("id"),
                rs.getInt("auction_id"),
                rs.getInt("bidder_id"),
                rs.getDouble("amount"),
                LocalDateTime.parse(rs.getString("bid_time")));
    }
}
