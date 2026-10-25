package com.auction.server.dao.impl;

import com.auction.common.exception.DataAccessException;
import com.auction.common.model.Auction;
import com.auction.common.model.AuctionStatus;
import com.auction.server.dao.AuctionDao;
import com.auction.server.pattern.singleton.DatabaseConnection;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

public class AuctionDaoImpl implements AuctionDao {
    private static final String INSERT_SQL =
            "INSERT INTO auctions (item_id, start_time, end_time, current_price, leader_id, status) "
                    + "VALUES (?, ?, ?, ?, ?, ?)";
    private static final String SELECT_BY_ID_SQL = "SELECT * FROM auctions WHERE id = ?";
    private static final String SELECT_ALL_SQL = "SELECT * FROM auctions";
    private static final String SELECT_BY_STATUS_SQL = "SELECT * FROM auctions WHERE status = ?";
    private static final String UPDATE_SQL =
            "UPDATE auctions SET item_id = ?, start_time = ?, end_time = ?, current_price = ?, "
                    + "leader_id = ?, status = ? WHERE id = ?";
    private static final String DELETE_SQL = "DELETE FROM auctions WHERE id = ?";

    @Override
    public void insert(Auction auction) throws DataAccessException {
        try (Connection conn = DatabaseConnection.getInstance().getConnection();
             PreparedStatement ps = conn.prepareStatement(INSERT_SQL)) {
            fillParameters(ps, auction);
            ps.executeUpdate();

            auction.setId(JdbcUtil.getLastInsertId(conn));
        } catch (SQLException e) {
            throw new DataAccessException(
                    "Không thể thêm phiên đấu giá cho sản phẩm id = " + auction.getItemId(), e);
        }
    }

    @Override
    public Auction findById(int id) throws DataAccessException {
        try (Connection conn = DatabaseConnection.getInstance().getConnection();
             PreparedStatement ps = conn.prepareStatement(SELECT_BY_ID_SQL)) {
            ps.setInt(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return mapRow(rs);
                }
                return null;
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
            while (rs.next()) {
                auctions.add(mapRow(rs));
            }
            return auctions;
        } catch (SQLException e) {
            throw new DataAccessException("Không thể lấy danh sách phiên đấu giá", e);
        }
    }

    @Override
    public List<Auction> findByStatus(AuctionStatus status) throws DataAccessException {
        List<Auction> auctions = new ArrayList<>();
        try (Connection conn = DatabaseConnection.getInstance().getConnection();
             PreparedStatement ps = conn.prepareStatement(SELECT_BY_STATUS_SQL)) {
            ps.setString(1, status.name());
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    auctions.add(mapRow(rs));
                }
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
            ps.setInt(7, auction.getId());
            if (ps.executeUpdate() == 0) {
                throw new DataAccessException("Không tìm thấy phiên đấu giá có id = " + auction.getId());
            }
        } catch (SQLException e) {
            throw new DataAccessException("Không thể cập nhật phiên đấu giá id = " + auction.getId(), e);
        }
    }

    @Override
    public void delete(int id) throws DataAccessException {
        try (Connection conn = DatabaseConnection.getInstance().getConnection();
             PreparedStatement ps = conn.prepareStatement(DELETE_SQL)) {
            ps.setInt(1, id);
            if (ps.executeUpdate() == 0) {
                throw new DataAccessException("Không tìm thấy phiên đấu giá có id = " + id);
            }
        } catch (SQLException e) {
            throw new DataAccessException("Không thể xóa phiên đấu giá id = " + id, e);
        }
    }

    private void fillParameters(PreparedStatement ps, Auction auction) throws SQLException {
        ps.setInt(1, auction.getItemId());
        ps.setString(2, auction.getStartTime().toString());
        ps.setString(3, auction.getEndTime().toString());
        ps.setDouble(4, auction.getCurrentPrice());
        if (auction.getLeaderId() == null) {
            ps.setNull(5, Types.INTEGER); // chưa có người dẫn đầu thì lưu NULL
        } else {
            ps.setInt(5, auction.getLeaderId());
        }
        ps.setString(6, auction.getStatus().name());
    }

    private Auction mapRow(ResultSet rs) throws SQLException {
        int id = rs.getInt("id");
        int itemId = rs.getInt("item_id");
        LocalDateTime startTime = LocalDateTime.parse(rs.getString("start_time"));
        LocalDateTime endTime = LocalDateTime.parse(rs.getString("end_time"));
        double currentPrice = rs.getDouble("current_price");

        // getInt trả về 0 khi cột là NULL, nên phải hỏi wasNull() để phân biệt.
        Integer leaderId = null;
        int leader = rs.getInt("leader_id");
        if (!rs.wasNull()) {
            leaderId = leader;
        }

        AuctionStatus status = AuctionStatus.valueOf(rs.getString("status"));
        return new Auction(id, itemId, startTime, endTime, currentPrice, leaderId, status);
    }
}
