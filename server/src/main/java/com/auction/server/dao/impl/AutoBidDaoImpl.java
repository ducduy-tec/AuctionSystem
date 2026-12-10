package com.auction.server.dao.impl;

import com.auction.common.exception.DataAccessException;
import com.auction.common.model.AutoBid;
import com.auction.server.dao.AutoBidDao;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

public class AutoBidDaoImpl implements AutoBidDao {

    private static final String UPSERT_SQL = """
            INSERT INTO auto_bids (auction_id, bidder_id, max_bid, increment, registered_at, active)
            VALUES (?, ?, ?, ?, ?, 1)
            ON CONFLICT (auction_id, bidder_id) DO UPDATE SET
                max_bid = excluded.max_bid,
                increment = excluded.increment,
                registered_at = excluded.registered_at,
                active = 1
            """;
    private static final String FIND_BY_AUCTION_AND_BIDDER_SQL = """
            SELECT id, auction_id, bidder_id, max_bid, increment, registered_at
            FROM auto_bids
            WHERE auction_id = ? AND bidder_id = ? AND active = 1
            """;
    private static final String FIND_ACTIVE_BY_AUCTION_SQL = """
            SELECT id, auction_id, bidder_id, max_bid, increment, registered_at
            FROM auto_bids
            WHERE auction_id = ? AND active = 1
            ORDER BY registered_at ASC, id ASC
            """;
    private static final String DEACTIVATE_SQL = """
            UPDATE auto_bids SET active = 0
            WHERE auction_id = ? AND bidder_id = ? AND active = 1
            """;

    @Override
    public void saveOrUpdate(Connection connection, AutoBid autoBid) throws DataAccessException {
        try (PreparedStatement statement = connection.prepareStatement(UPSERT_SQL)) {
            statement.setString(1, autoBid.getAuctionId());
            statement.setString(2, autoBid.getBidderId());
            statement.setDouble(3, autoBid.getMaxBid());
            statement.setDouble(4, autoBid.getIncrement());
            statement.setString(5, autoBid.getRegisteredAt().toString());
            statement.executeUpdate();
        } catch (SQLException e) {
            throw new DataAccessException("Không thể lưu cấu hình auto bid.", e);
        }
    }

    @Override
    public AutoBid findByAuctionAndBidder(Connection connection, String auctionId, String bidderId)
            throws DataAccessException {
        try (PreparedStatement statement = connection.prepareStatement(FIND_BY_AUCTION_AND_BIDDER_SQL)) {
            statement.setString(1, auctionId);
            statement.setString(2, bidderId);
            try (ResultSet result = statement.executeQuery()) {
                return result.next() ? mapRow(result) : null;
            }
        } catch (SQLException e) {
            throw new DataAccessException("Không thể tải cấu hình auto bid.", e);
        }
    }

    @Override
    public List<AutoBid> findActiveByAuctionId(Connection connection, String auctionId)
            throws DataAccessException {
        List<AutoBid> autoBids = new ArrayList<>();
        try (PreparedStatement statement = connection.prepareStatement(FIND_ACTIVE_BY_AUCTION_SQL)) {
            statement.setString(1, auctionId);
            try (ResultSet result = statement.executeQuery()) {
                while (result.next()) autoBids.add(mapRow(result));
            }
            return autoBids;
        } catch (SQLException e) {
            throw new DataAccessException("Không thể tải danh sách auto bid.", e);
        }
    }

    @Override
    public void deactivate(Connection connection, String auctionId, String bidderId)
            throws DataAccessException {
        try (PreparedStatement statement = connection.prepareStatement(DEACTIVATE_SQL)) {
            statement.setString(1, auctionId);
            statement.setString(2, bidderId);
            statement.executeUpdate();
        } catch (SQLException e) {
            throw new DataAccessException("Không thể tắt auto bid.", e);
        }
    }

    private static AutoBid mapRow(ResultSet result) throws SQLException {
        AutoBid autoBid = new AutoBid(
                String.valueOf(result.getLong("id")),
                String.valueOf(result.getLong("auction_id")),
                String.valueOf(result.getLong("bidder_id")),
                result.getDouble("max_bid"),
                result.getDouble("increment"));
        autoBid.setRegisteredAt(LocalDateTime.parse(result.getString("registered_at")));
        return autoBid;
    }
}
