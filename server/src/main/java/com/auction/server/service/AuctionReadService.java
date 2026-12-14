package com.auction.server.service;

import com.auction.common.exception.DataAccessException;
import com.auction.common.model.Auction;
import com.auction.common.model.BidTransaction;
import com.auction.common.model.item.Item;
import com.auction.common.model.user.User;
import com.auction.common.protocol.dto.AuctionDTO;
import com.auction.common.protocol.dto.BidDTO;
import com.auction.server.dao.impl.BidDaoImpl;
import com.auction.server.dao.impl.ItemDaoImpl;
import com.auction.server.dao.impl.UserDaoImpl;
import com.auction.server.pattern.singleton.DatabaseConnection;

import java.sql.Connection;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class AuctionReadService {
    private final ItemDaoImpl items = new ItemDaoImpl();
    private final UserDaoImpl users = new UserDaoImpl();
    private final BidDaoImpl bids = new BidDaoImpl();

    public record BidResult(AuctionDTO auction, List<BidDTO> bids) {}

    public AuctionDTO describe(Auction auction) {
        try (Connection conn = DatabaseConnection.getInstance().getConnection()) {
            return describe(conn, auction, new HashMap<>());
        } catch (SQLException e) {
            throw new DataAccessException("Không thể đọc phiên đấu giá", e);
        }
    }

    public List<BidDTO> history(String auctionId) {
        try (Connection conn = DatabaseConnection.getInstance().getConnection()) {
            return describeBids(conn, bids.findByAuctionId(conn, auctionId), new HashMap<>());
        } catch (SQLException e) {
            throw new DataAccessException("Không thể tải lịch sử đặt giá", e);
        }
    }

    public BidResult prepareBidResult(Connection conn, Auction auction, List<BidTransaction> newBids) {
        Map<String, String> names = new HashMap<>();
        return new BidResult(describe(conn, auction, names), describeBids(conn, newBids, names));
    }

    private List<BidDTO> describeBids(Connection conn, List<BidTransaction> transactions, Map<String, String> names) {
        List<BidDTO> result = new ArrayList<>(transactions.size());
        for (BidTransaction bid : transactions) {
            result.add(toBidDTO(bid, name(conn, bid.getBidderId(), names)));
        }
        return result;
    }

    private String name(Connection conn, String id, Map<String, String> names) {
        if (id == null) return null;
        return names.computeIfAbsent(id, key -> {
            User user = users.findById(conn, key);
            return user == null ? null : user.getUsername();
        });
    }

    private AuctionDTO describe(Connection conn, Auction a, Map<String, String> names) {
        AuctionDTO dto = new AuctionDTO();
        dto.id = a.getId();
        Item item = items.findById(conn, a.getItemId());
        if (item != null) {
            dto.item = ItemService.describe(item);
        }
        dto.status = a.getStatus().name();
        dto.stepPrice = (long) a.getStepPrice();
        dto.currentPrice = (long) a.getCurrentPrice();
        dto.leaderId = a.getCurrentWinnerId();
        dto.leaderName = name(conn, dto.leaderId, names);
        dto.startTime = toEpochMillis(a.getStartTime());
        dto.endTime = toEpochMillis(a.getEndTime());
        dto.bidCount = bids.countByAuctionId(conn, a.getId());
        return dto;
    }

    private BidDTO toBidDTO(BidTransaction b, String username) {
        BidDTO dto = new BidDTO();
        dto.id = b.getId();
        dto.auctionId = b.getAuctionId();
        dto.bidderId = b.getBidderId();
        dto.bidderName = username == null ? "Unknown" : username;
        dto.amount = (long) b.getBidAmount();
        dto.timestamp = toEpochMillis(b.getBidTime());
        dto.auto = b.isAutomatic();
        return dto;
    }

    private static long toEpochMillis(LocalDateTime time) {
        if (time == null) return 0L;
        return time.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
    }
}
