package com.auction.server.dao.impl;

import com.auction.common.exception.DataAccessException;
import com.auction.common.exception.InvalidBidException;
import com.auction.common.model.Auction;
import com.auction.common.model.item.Item;
import com.auction.common.model.AuctionStatus;
import com.auction.common.model.BidTransaction;
import com.auction.server.dao.AuctionDao;
import com.auction.server.pattern.singleton.DatabaseConnection;

import java.sql.*;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

public class AuctionDaoImpl implements AuctionDao {

    private static final String INSERT_SQL =
            "INSERT INTO auctions (item_id, seller_id, start_time, end_time, current_price, step_price, current_winner_id, status) " +
            "VALUES (?, ?, ?, ?, ?, ?, ?, ?)";
    private static final String SELECT_BY_ID_SQL     = "SELECT * FROM auctions WHERE id = ?";
    private static final String SELECT_ALL_SQL       = "SELECT * FROM auctions";
    private static final String SELECT_BY_STATUS_SQL = "SELECT * FROM auctions WHERE status = ?";
    private static final String UPDATE_SQL =
            "UPDATE auctions SET item_id = ?, seller_id = ?, start_time = ?, end_time = ?, " +
            "current_price = ?, step_price = ?, current_winner_id = ?, status = ? WHERE id = ?";
    private static final String DELETE_SQL = "DELETE FROM auctions WHERE id = ?";
    private static final String RECORD_BID_SQL = """
            UPDATE auctions SET current_price = ?, current_winner_id = ?, end_time = ?
            WHERE id = ? AND status = 'RUNNING' AND current_price = ?
              AND current_winner_id IS ? AND step_price = ? AND julianday(end_time) = julianday(?)
            """;
    private static final String UPDATE_STATUS_SQL = """
            UPDATE auctions SET status = ?
            WHERE id = ? AND status = ? AND julianday(end_time) = julianday(?)
            """;

    public Auction createWithItem(Item item, LocalDateTime start, LocalDateTime end) {
        try (Connection conn = DatabaseConnection.getInstance().getConnection()) {
            conn.setAutoCommit(false);
            try {
                new ItemDaoImpl().insert(conn, item);
                Auction auction = new Auction(null, item.getId(), item.getSellerId(), item.getStartingPrice(), 0, start, end);
                auction.setStatus(start.isAfter(LocalDateTime.now()) ? AuctionStatus.OPEN : AuctionStatus.RUNNING);
                insert(conn, auction);
                conn.commit();
                return auction;
            } catch (SQLException | RuntimeException e) {
                conn.rollback();
                throw e;
            }
        } catch (SQLException e) {
            throw new DataAccessException("Không thể lưu sản phẩm và phiên đấu giá.", e);
        }
    }

    public Auction createForItem(String itemId, String sellerId, LocalDateTime start, LocalDateTime end) {
        String sql = """
                INSERT INTO auctions (item_id, seller_id, start_time, end_time, current_price, status)
                SELECT id, seller_id, ?, ?, starting_price, ? FROM items
                WHERE id = ? AND seller_id = ? AND NOT EXISTS (SELECT 1 FROM auctions WHERE item_id = items.id)
                RETURNING *
                """;
        try (Connection conn = DatabaseConnection.getInstance().getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, start.toString());
            ps.setString(2, end.toString());
            ps.setString(3, (start.isAfter(LocalDateTime.now()) ? AuctionStatus.OPEN : AuctionStatus.RUNNING).name());
            ps.setString(4, itemId);
            ps.setString(5, sellerId);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) throw new IllegalArgumentException("Sản phẩm không còn khả dụng để mở phiên.");
                return mapRow(rs);
            }
        } catch (SQLException e) {
            throw new DataAccessException("Không thể mở phiên cho sản phẩm.", e);
        }
    }

    public void deleteWithItem(Auction auction) {
        try (Connection conn = DatabaseConnection.getInstance().getConnection()) {
            conn.setAutoCommit(false);
            try (PreparedStatement bids = conn.prepareStatement("DELETE FROM bids WHERE auction_id = ?");
                 PreparedStatement auctions = conn.prepareStatement(DELETE_SQL);
                 PreparedStatement items = conn.prepareStatement(
                         "DELETE FROM items WHERE id = ? AND NOT EXISTS (SELECT 1 FROM auctions WHERE item_id = items.id)")) {
                bids.setString(1, auction.getId());
                bids.executeUpdate();
                auctions.setString(1, auction.getId());
                auctions.executeUpdate();
                items.setString(1, auction.getItemId());
                items.executeUpdate();
                conn.commit();
            } catch (SQLException | RuntimeException e) {
                conn.rollback();
                throw e;
            }
        } catch (SQLException e) {
            throw new DataAccessException("Không thể xóa phiên đấu giá.", e);
        }
    }

    @Override
    public void insert(Auction auction) throws DataAccessException {
        try (Connection conn = DatabaseConnection.getInstance().getConnection()) {
            insert(conn, auction);
        } catch (SQLException e) {
            throw new DataAccessException(
                    "Không thể thêm phiên đấu giá cho sản phẩm id = " + auction.getItemId(), e);
        }
    }

    void insert(Connection conn, Auction auction) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(INSERT_SQL)) {
            fillParameters(ps, auction);
            ps.executeUpdate();

            try (Statement st = conn.createStatement();
                 ResultSet keys = st.executeQuery("SELECT last_insert_rowid()")) {
                if (keys.next()) {
                    auction.setId(String.valueOf(keys.getLong(1)));
                }
            }
        }
    }

    @Override
    public Auction findById(String id) throws DataAccessException {
        try (Connection conn = DatabaseConnection.getInstance().getConnection();
             PreparedStatement ps = conn.prepareStatement(SELECT_BY_ID_SQL)) {
            ps.setString(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? mapRow(rs) : null;
            }
        } catch (SQLException e) {
            throw new DataAccessException("Không thể tìm phiên đấu giá có id = " + id, e);
        }
    }

    @Override
    public List<Auction> findAll() throws DataAccessException {
        List<Auction> auctions = new ArrayList<>();
        try (Connection conn = DatabaseConnection.getInstance().getConnection();
             PreparedStatement ps = conn.prepareStatement(SELECT_ALL_SQL);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) auctions.add(mapRow(rs));
            return auctions;
        } catch (SQLException e) {
            throw new DataAccessException("Không thể lấy danh sách phiên đấu giá", e);
        }
    }

    @Override
    public List<String> findDueIds(LocalDateTime now, LocalDateTime paymentCutoff) {
        String sql = """
                SELECT id FROM auctions
                WHERE (status = 'OPEN' AND julianday(start_time) <= julianday(?))
                   OR (status = 'RUNNING' AND julianday(end_time) <= julianday(?))
                   OR (status = 'FINISHED' AND julianday(end_time) <= julianday(?))
                """;
        try (Connection conn = DatabaseConnection.getInstance().getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, now.toString());
            ps.setString(2, now.toString());
            ps.setString(3, paymentCutoff.toString());
            List<String> ids = new ArrayList<>();
            try (ResultSet rows = ps.executeQuery()) {
                while (rows.next()) ids.add(rows.getString("id"));
            }
            return ids;
        } catch (SQLException e) {
            throw new DataAccessException("Không thể lấy danh sách phiên đến hạn.", e);
        }
    }

    @Override
    public List<Auction> findByStatus(AuctionStatus status) throws DataAccessException {
        List<Auction> auctions = new ArrayList<>();
        try (Connection conn = DatabaseConnection.getInstance().getConnection();
             PreparedStatement ps = conn.prepareStatement(SELECT_BY_STATUS_SQL)) {
            ps.setString(1, status.name());
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) auctions.add(mapRow(rs));
            }
            return auctions;
        } catch (SQLException e) {
            throw new DataAccessException("Không thể lấy các phiên có trạng thái " + status, e);
        }
    }

    @Override
    public void update(Auction auction) throws DataAccessException {
        try (Connection conn = DatabaseConnection.getInstance().getConnection();
             PreparedStatement ps = conn.prepareStatement(UPDATE_SQL)) {
            fillParameters(ps, auction);
            ps.setString(9, auction.getId());
            if (ps.executeUpdate() == 0) {
                throw new DataAccessException("Không tìm thấy phiên đấu giá có id = " + auction.getId());
            }
        } catch (SQLException e) {
            throw new DataAccessException("Không thể cập nhật phiên đấu giá id = " + auction.getId(), e);
        }
    }

    @Override
    public boolean updateStatus(Auction current, AuctionStatus status) {
        try (Connection conn = DatabaseConnection.getInstance().getConnection();
             PreparedStatement ps = conn.prepareStatement(UPDATE_STATUS_SQL)) {
            ps.setString(1, status.name());
            ps.setString(2, current.getId());
            ps.setString(3, current.getStatus().name());
            ps.setString(4, current.getEndTime().toString());
            return ps.executeUpdate() == 1;
        } catch (SQLException e) {
            throw new DataAccessException("Không thể cập nhật trạng thái phiên id = " + current.getId(), e);
        }
    }

    @Override
    public void recordBid(Auction current, BidTransaction bid, LocalDateTime endTime) {
        try (Connection conn = DatabaseConnection.getInstance().getConnection()) {
            conn.setAutoCommit(false);
            try (PreparedStatement ps = conn.prepareStatement(RECORD_BID_SQL)) {
                ps.setDouble(1, bid.getBidAmount());
                ps.setString(2, bid.getBidderId());
                ps.setString(3, endTime.toString());
                ps.setString(4, current.getId());
                ps.setDouble(5, current.getCurrentPrice());
                ps.setString(6, current.getCurrentWinnerId());
                ps.setDouble(7, current.getStepPrice());
                ps.setString(8, current.getEndTime().toString());
                if (ps.executeUpdate() == 0) {
                    throw new InvalidBidException("Phiên đấu giá đã thay đổi. Hãy tải lại và thử lại.");
                }
                BidDaoImpl.insert(conn, bid);
                conn.commit();
            } catch (SQLException | RuntimeException e) {
                try {
                    conn.rollback();
                } catch (SQLException rollbackError) {
                    e.addSuppressed(rollbackError);
                }
                throw e;
            }
        } catch (SQLException e) {
            throw new DataAccessException("Không thể ghi lượt đặt giá cho phiên id = " + current.getId(), e);
        }
    }

    @Override
    public void delete(String id) throws DataAccessException {
        try (Connection conn = DatabaseConnection.getInstance().getConnection();
             PreparedStatement ps = conn.prepareStatement(DELETE_SQL)) {
            ps.setString(1, id);
            if (ps.executeUpdate() == 0) {
                throw new DataAccessException("Không tìm thấy phiên đấu giá có id = " + id);
            }
        } catch (SQLException e) {
            throw new DataAccessException("Không thể xóa phiên đấu giá id = " + id, e);
        }
    }

    private void fillParameters(PreparedStatement ps, Auction auction) throws SQLException {
        ps.setString(1, auction.getItemId());
        ps.setString(2, auction.getSellerId());
        ps.setString(3, auction.getStartTime().toString());
        ps.setString(4, auction.getEndTime().toString());
        ps.setDouble(5, auction.getCurrentPrice());
        ps.setDouble(6, auction.getStepPrice());
        if (auction.getCurrentWinnerId() == null) {
            ps.setNull(7, Types.INTEGER);
        } else {
            ps.setString(7, auction.getCurrentWinnerId());
        }
        ps.setString(8, auction.getStatus().name());
    }

    private Auction mapRow(ResultSet rs) throws SQLException {
        String id            = String.valueOf(rs.getLong("id"));
        String itemId        = String.valueOf(rs.getLong("item_id"));
        String sellerId      = String.valueOf(rs.getLong("seller_id"));
        double currentPrice  = rs.getDouble("current_price");
        double stepPrice     = rs.getDouble("step_price");
        LocalDateTime start  = LocalDateTime.parse(rs.getString("start_time"));
        LocalDateTime end    = LocalDateTime.parse(rs.getString("end_time"));

        // leader_id có thể NULL
        long leaderRaw = rs.getLong("current_winner_id");
        String winnerId = rs.wasNull() ? null : String.valueOf(leaderRaw);

        AuctionStatus status = AuctionStatus.valueOf(rs.getString("status"));

        Auction auction = new Auction(id, itemId, sellerId, currentPrice, stepPrice, start, end);
        auction.setCurrentWinnerId(winnerId);
        auction.setStatus(status);
        return auction;
    }
}
