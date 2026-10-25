package com.auction.server.dao.impl;

import com.auction.common.exception.DataAccessException;
import com.auction.common.model.item.Art;
import com.auction.common.model.item.Electronics;
import com.auction.common.model.item.Item;
import com.auction.common.model.item.Vehicle;
import com.auction.server.dao.ItemDao;
import com.auction.server.pattern.singleton.DatabaseConnection;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

public class ItemDaoImpl implements ItemDao {
    private static final String INSERT_SQL =
            "INSERT INTO items (seller_id, type, name, description, starting_price, extra_info) "
                    + "VALUES (?, ?, ?, ?, ?, ?)";
    private static final String SELECT_BY_ID_SQL = "SELECT * FROM items WHERE id = ?";
    private static final String SELECT_ALL_SQL = "SELECT * FROM items";
    private static final String SELECT_BY_SELLER_SQL = "SELECT * FROM items WHERE seller_id = ?";
    private static final String UPDATE_SQL =
            "UPDATE items SET seller_id = ?, type = ?, name = ?, description = ?, "
                    + "starting_price = ?, extra_info = ? WHERE id = ?";
    private static final String DELETE_SQL = "DELETE FROM items WHERE id = ?";

    @Override
    public void insert(Item item) throws DataAccessException {
        try (Connection conn = DatabaseConnection.getInstance().getConnection();
             PreparedStatement ps = conn.prepareStatement(INSERT_SQL)) {
            ps.setInt(1, item.getSellerId());
            ps.setString(2, item.getType());
            ps.setString(3, item.getName());
            ps.setString(4, item.getDescription());
            ps.setDouble(5, item.getStartingPrice());
            ps.setString(6, item.getExtraInfo());
            ps.executeUpdate();

            item.setId(JdbcUtil.getLastInsertId(conn));
        } catch (SQLException e) {
            throw new DataAccessException("Không thể thêm sản phẩm: " + item.getName(), e);
        }
    }

    @Override
    public Item findById(int id) throws DataAccessException {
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
            throw new DataAccessException("Không thể tìm sản phẩm có id = " + id, e);
        }
    }

    @Override
    public List<Item> findAll() throws DataAccessException {
        List<Item> items = new ArrayList<>();
        try (Connection conn = DatabaseConnection.getInstance().getConnection();
             PreparedStatement ps = conn.prepareStatement(SELECT_ALL_SQL);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                items.add(mapRow(rs));
            }
            return items;
        } catch (SQLException e) {
            throw new DataAccessException("Không thể lấy danh sách sản phẩm", e);
        }
    }

    @Override
    public List<Item> findBySellerId(int sellerId) throws DataAccessException {
        List<Item> items = new ArrayList<>();
        try (Connection conn = DatabaseConnection.getInstance().getConnection();
             PreparedStatement ps = conn.prepareStatement(SELECT_BY_SELLER_SQL)) {
            ps.setInt(1, sellerId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    items.add(mapRow(rs));
                }
            }
            return items;
        } catch (SQLException e) {
            throw new DataAccessException("Không thể lấy sản phẩm của người bán id = " + sellerId, e);
        }
    }

    @Override
    public void update(Item item) throws DataAccessException {
        try (Connection conn = DatabaseConnection.getInstance().getConnection();
             PreparedStatement ps = conn.prepareStatement(UPDATE_SQL)) {
            ps.setInt(1, item.getSellerId());
            ps.setString(2, item.getType());
            ps.setString(3, item.getName());
            ps.setString(4, item.getDescription());
            ps.setDouble(5, item.getStartingPrice());
            ps.setString(6, item.getExtraInfo());
            ps.setInt(7, item.getId());
            if (ps.executeUpdate() == 0) {
                throw new DataAccessException("Không tìm thấy sản phẩm có id = " + item.getId());
            }
        } catch (SQLException e) {
            throw new DataAccessException("Không thể cập nhật sản phẩm id = " + item.getId(), e);
        }
    }

    @Override
    public void delete(int id) throws DataAccessException {
        try (Connection conn = DatabaseConnection.getInstance().getConnection();
             PreparedStatement ps = conn.prepareStatement(DELETE_SQL)) {
            ps.setInt(1, id);
            if (ps.executeUpdate() == 0) {
                throw new DataAccessException("Không tìm thấy sản phẩm có id = " + id);
            }
        } catch (SQLException e) {
            throw new DataAccessException("Không thể xóa sản phẩm id = " + id, e);
        }
    }

    private Item mapRow(ResultSet rs) throws SQLException {
        int id = rs.getInt("id");
        int sellerId = rs.getInt("seller_id");
        String type = rs.getString("type");
        String name = rs.getString("name");
        String description = rs.getString("description");
        double startingPrice = rs.getDouble("starting_price");
        String extraInfo = rs.getString("extra_info");

        return switch (type) {
            case "ELECTRONICS" ->
                    new Electronics(id, sellerId, name, description, startingPrice, extraInfo);
            case "ART" -> new Art(id, sellerId, name, description, startingPrice, extraInfo);
            case "VEHICLE" -> new Vehicle(id, sellerId, name, description, startingPrice, extraInfo);
            default -> throw new SQLException("Loại sản phẩm không hợp lệ trong database: " + type);
        };
    }
}
