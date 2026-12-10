package com.auction.server.dao.impl;

import com.auction.common.exception.DataAccessException;
import com.auction.common.model.item.Art;
import com.auction.common.model.item.Electronics;
import com.auction.common.model.item.Item;
import com.auction.common.model.item.Vehicle;
import com.auction.server.dao.ItemDao;
import com.auction.server.pattern.singleton.DatabaseConnection;

import java.sql.*;
import java.util.ArrayList;
import java.util.List;

public class ItemDaoImpl implements ItemDao {

    private static final String INSERT_SQL =
            "INSERT INTO items (seller_id, type, title, description, starting_price, extra_info) " +
            "VALUES (?, ?, ?, ?, ?, ?)";
    private static final String SELECT_BY_ID_SQL  = "SELECT * FROM items WHERE id = ?";
    private static final String SELECT_ALL_SQL     = "SELECT * FROM items";
    private static final String SELECT_BY_SELLER_SQL = "SELECT * FROM items WHERE seller_id = ?";
    private static final String UPDATE_SQL =
            "UPDATE items SET seller_id = ?, type = ?, title = ?, description = ?, " +
            "starting_price = ?, extra_info = ? WHERE id = ?";
    private static final String DELETE_SQL = "DELETE FROM items WHERE id = ?";
    private static final String EDITABLE_BY_SELLER =
            " AND seller_id = ? AND NOT EXISTS (SELECT 1 FROM auctions WHERE item_id = items.id)";

    @Override
    public void insert(Item item) throws DataAccessException {
        try (Connection conn = DatabaseConnection.getInstance().getConnection()) {
            insert(conn, item);
        } catch (SQLException e) {
            throw new DataAccessException("Không thể thêm sản phẩm: " + item.getTitle(), e);
        }
    }

    void insert(Connection conn, Item item) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(INSERT_SQL)) {
            ps.setString(1, item.getSellerId());
            ps.setString(2, item.getCategory());
            ps.setString(3, item.getTitle());
            ps.setString(4, item.getDescription());
            ps.setDouble(5, item.getStartingPrice());
            ps.setString(6, toExtraInfo(item));
            ps.executeUpdate();

            try (Statement st = conn.createStatement();
                 ResultSet keys = st.executeQuery("SELECT last_insert_rowid()")) {
                if (keys.next()) {
                    item.setId(String.valueOf(keys.getLong(1)));
                }
            }
        }
    }

    @Override
    public Item findById(String id) throws DataAccessException {
        try (Connection conn = DatabaseConnection.getInstance().getConnection();
             PreparedStatement ps = conn.prepareStatement(SELECT_BY_ID_SQL)) {
            ps.setString(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? mapRow(rs) : null;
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
            while (rs.next()) items.add(mapRow(rs));
            return items;
        } catch (SQLException e) {
            throw new DataAccessException("Không thể lấy danh sách sản phẩm", e);
        }
    }

    @Override
    public List<Item> findBySellerId(String sellerId) throws DataAccessException {
        List<Item> items = new ArrayList<>();
        try (Connection conn = DatabaseConnection.getInstance().getConnection();
             PreparedStatement ps = conn.prepareStatement(SELECT_BY_SELLER_SQL)) {
            ps.setString(1, sellerId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) items.add(mapRow(rs));
            }
            return items;
        } catch (SQLException e) {
            throw new DataAccessException("Không thể lấy sản phẩm của người bán id = " + sellerId, e);
        }
    }

    @Override
    public void update(Item item) throws DataAccessException {
        if (!update(item, false)) {
            throw new DataAccessException("Không tìm thấy sản phẩm có id = " + item.getId());
        }
    }

    public boolean updateUnlisted(Item item) {
        return update(item, true);
    }

    private boolean update(Item item, boolean unlistedOnly) {
        String sql = unlistedOnly ? UPDATE_SQL + EDITABLE_BY_SELLER : UPDATE_SQL;
        try (Connection conn = DatabaseConnection.getInstance().getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, item.getSellerId());
            ps.setString(2, item.getCategory());
            ps.setString(3, item.getTitle());
            ps.setString(4, item.getDescription());
            ps.setDouble(5, item.getStartingPrice());
            ps.setString(6, toExtraInfo(item));
            ps.setString(7, item.getId());
            if (unlistedOnly) ps.setString(8, item.getSellerId());
            return ps.executeUpdate() == 1;
        } catch (SQLException e) {
            throw new DataAccessException("Không thể cập nhật sản phẩm id = " + item.getId(), e);
        }
    }

    @Override
    public void delete(String id) throws DataAccessException {
        try (Connection conn = DatabaseConnection.getInstance().getConnection();
             PreparedStatement ps = conn.prepareStatement(DELETE_SQL)) {
            ps.setString(1, id);
            if (ps.executeUpdate() == 0) {
                throw new DataAccessException("Không tìm thấy sản phẩm có id = " + id);
            }
        } catch (SQLException e) {
            throw new DataAccessException("Không thể xóa sản phẩm id = " + id, e);
        }
    }

    public boolean deleteUnlisted(String id, String sellerId) {
        try (Connection conn = DatabaseConnection.getInstance().getConnection();
             PreparedStatement ps = conn.prepareStatement(DELETE_SQL + EDITABLE_BY_SELLER)) {
            ps.setString(1, id);
            ps.setString(2, sellerId);
            return ps.executeUpdate() == 1;
        } catch (SQLException e) {
            throw new DataAccessException("Không thể xóa sản phẩm id = " + id, e);
        }
    }

    /** Chuyển các field riêng của từng loại item thành chuỗi lưu vào DB. */
    private String toExtraInfo(Item item) {
        return switch (item) {
            case Electronics e -> "brand=" + e.getBrand() + ";model=" + e.getModel()
                    + ";warranty=" + e.getWarrantyMonths();
            case Art a        -> "artist=" + a.getArtist() + ";year=" + a.getYearCreated()
                    + ";medium=" + a.getMedium();
            case Vehicle v    -> "make=" + v.getMake() + ";modelName=" + v.getModelName()
                    + ";year=" + v.getManufacturingYear() + ";mileage=" + v.getMileage();
            default           -> "";
        };
    }

    private Item mapRow(ResultSet rs) throws SQLException {
        String id          = String.valueOf(rs.getLong("id"));
        String sellerId    = String.valueOf(rs.getLong("seller_id"));
        String type        = rs.getString("type");
        String title       = rs.getString("title");
        String description = rs.getString("description");
        double startPrice  = rs.getDouble("starting_price");
        String extra       = rs.getString("extra_info");

        return switch (type) {
            case "ELECTRONICS" -> {
                String brand    = parseExtra(extra, "brand");
                String model    = parseExtra(extra, "model");
                int warranty    = parseInt(parseExtra(extra, "warranty"));
                yield new Electronics(id, title, description, startPrice, sellerId,
                        brand, model, warranty);
            }
            case "ART" -> {
                String artist = parseExtra(extra, "artist");
                int year      = parseInt(parseExtra(extra, "year"));
                String medium = parseExtra(extra, "medium");
                yield new Art(id, title, description, startPrice, sellerId,
                        artist, year, medium);
            }
            case "VEHICLE" -> {
                String make   = parseExtra(extra, "make");
                String mName  = parseExtra(extra, "modelName");
                int year      = parseInt(parseExtra(extra, "year"));
                double mile   = parseDouble(parseExtra(extra, "mileage"));
                yield new Vehicle(id, title, description, startPrice, sellerId,
                        make, mName, year, mile);
            }
            default -> throw new SQLException("Loại sản phẩm không hợp lệ: " + type);
        };
    }

    private String parseExtra(String extra, String key) {
        if (extra == null) return "";
        for (String pair : extra.split(";")) {
            String[] kv = pair.split("=", 2);
            if (kv.length == 2 && kv[0].equals(key)) return kv[1];
        }
        return "";
    }

    private int parseInt(String s) {
        try { return Integer.parseInt(s); } catch (NumberFormatException e) { return 0; }
    }

    private double parseDouble(String s) {
        try { return Double.parseDouble(s); } catch (NumberFormatException e) { return 0.0; }
    }
}
