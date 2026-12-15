package com.auction.server.dao.impl;

import com.auction.common.exception.DataAccessException;
import com.auction.common.model.Auction;
import com.auction.common.model.AuctionStatus;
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

    @Override
    public void insert(Auction auction) throws DataAccessException {
        try (Connection conn = DatabaseConnection.getInstance().getConnection();
             PreparedStatement ps = conn.prepareStatement(INSERT_SQL)) {
            fillParameters(ps, auction);
            ps.executeUpdate();

            try (Statement st = conn.createStatement();
                 ResultSet keys = st.executeQuery("SELECT last_insert_rowid()")) {
                if (keys.next()) {
                    auction.setId(String.valueOf(keys.getLong(1)));
                }
            }
        } catch (SQLException e) {
            throw new DataAccessException(
                    "Không thể thêm phiên đấu giá cho sản phẩm id = " + auction.getItemId(), e);
        }
    }

    @Override
    public Auction findById(String id) throws DataAccessException {
        try (Connection conn = DatabaseConnection.getInstance().getConnection()) {
            return findById(conn, id);
        } catch (SQLException e) {
            throw new DataAccessException("Không thể tìm phiên đấu giá có id = " + id, e);
        }
    }

    @Override
    public Auction findById(Connection conn, String id) throws DataAccessException {
        try (PreparedStatement ps = conn.prepareStatement(SELECT_BY_ID_SQL)) {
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
    public List<Auction> findByStatus(AuctionStatus status) throws DataAccessException {
        List<Auction> auctions = new ArrayList<>();
        boolean scheduled = status == AuctionStatus.OPEN || status == AuctionStatus.RUNNING;
        String sql = scheduled ? "SELECT * FROM auctions WHERE status IN ('OPEN', 'RUNNING')" : SELECT_BY_STATUS_SQL;
        try (Connection conn = DatabaseConnection.getInstance().getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            if (!scheduled) ps.setString(1, status.name());
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    Auction auction = mapRow(rs);
                    if (auction.getStatus() == status) auctions.add(auction);
                }
            }
            return auctions;
        } catch (SQLException e) {
            throw new DataAccessException("Không thể lấy các phiên có trạng thái " + status, e);
        }
    }

    @Override
    public void update(Auction auction) throws DataAccessException {
        try (Connection conn = DatabaseConnection.getInstance().getConnection()) {
            update(conn, auction);
        } catch (SQLException e) {
            throw new DataAccessException("Không thể cập nhật phiên đấu giá id = " + auction.getId(), e);
        }
    }

    @Override
    public void update(Connection conn, Auction auction) throws DataAccessException {
        try (PreparedStatement ps = conn.prepareStatement(UPDATE_SQL)) {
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
    public void delete(String id, String itemIdToDeleteIfUnused) throws DataAccessException {
        try (Connection conn = DatabaseConnection.getInstance().getConnection()) {
            conn.setAutoCommit(false);
            try {
                run(conn, "DELETE FROM automatic_bid_records WHERE bid_id IN "
                    + "(SELECT id FROM bids WHERE auction_id = ?)", id);
                run(conn, "DELETE FROM auto_bids WHERE auction_id = ?", id);
                run(conn, "DELETE FROM bids WHERE auction_id = ?", id);
                if (run(conn, "DELETE FROM auctions WHERE id = ?", id) == 0) {
                    throw new DataAccessException("Không tìm thấy phiên đấu giá có id = " + id);
                }
                if (itemIdToDeleteIfUnused != null) {
                    run(conn, "DELETE FROM items WHERE id = ? AND NOT EXISTS "
                            + "(SELECT 1 FROM auctions WHERE item_id = items.id)", itemIdToDeleteIfUnused);
                }
                conn.commit();
            } catch (SQLException | RuntimeException e) {
                conn.rollback();
                throw e;
            }
        } catch (SQLException e) {
            throw new DataAccessException("Không thể xóa phiên đấu giá id = " + id, e);
        }
    }

    private static int run(Connection conn, String sql, String id) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, id);
            return ps.executeUpdate();
        }
    }

    @Override
    public void startDueAuctions(LocalDateTime now) {
        try (Connection conn = DatabaseConnection.getInstance().getConnection();
             PreparedStatement ps = conn.prepareStatement(
                     "UPDATE auctions SET status = 'RUNNING' WHERE status = 'OPEN' AND start_time <= ?")) {
            ps.setString(1, now.toString());
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new DataAccessException("Không thể mở các phiên đã đến giờ.", e);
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
        if (status == AuctionStatus.RUNNING && start.isAfter(LocalDateTime.now())) {
            status = AuctionStatus.OPEN;
        }

        Auction auction = new Auction(id, itemId, sellerId, currentPrice, stepPrice, start, end);
        auction.setCurrentWinnerId(winnerId);
        auction.setStatus(status);
        return auction;
    }
}
