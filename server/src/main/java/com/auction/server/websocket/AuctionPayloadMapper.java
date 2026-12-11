package com.auction.server.websocket;

import com.auction.common.model.Auction;
import com.auction.common.model.BidTransaction;
import com.auction.common.model.item.Item;
import com.auction.common.model.user.User;
import com.auction.common.protocol.dto.AuctionDTO;
import com.auction.common.protocol.dto.BidDTO;
import com.auction.common.protocol.dto.ItemDTO;
import com.auction.server.dao.BidDao;
import com.auction.server.dao.ItemDao;
import com.auction.server.dao.UserDao;
import com.auction.server.dao.impl.BidDaoImpl;
import com.auction.server.dao.impl.ItemDaoImpl;

import com.auction.server.service.AuctionLockManager;
import com.auction.server.service.AuctionService;

import java.time.ZoneId;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.Map;

final class AuctionPayloadMapper {
    private final ItemDao itemDao = new ItemDaoImpl();
    private final BidDao bidDao = new BidDaoImpl();
    private final UserDao userDao;

    private final AuctionService auctions;
    private final AuctionLockManager locks;

    AuctionPayloadMapper(UserDao userDao, AuctionService auctions, AuctionLockManager locks) {
        this.auctions = auctions;
        this.locks = locks;
        this.userDao = userDao;
    }

    AuctionDTO currentSnapshot(String id) {
        try (var guard = locks.acquire(id)) {
            Auction auction = auctions.findCurrentAuction(id);
            return auction == null ? null : toDto(auction);
        }
    }

    AuctionDTO toDto(Auction auction) {
        AuctionDTO dto = new AuctionDTO();
        dto.serverTime = System.currentTimeMillis();
        dto.id = auction.getId();
        Item item = itemDao.findById(auction.getItemId());
        if (item != null) {
            dto.item = ItemDTO.fromItem(item);
        }
        dto.status = auction.getStatus().name();
        dto.currentPrice = auction.getCurrentPrice();
        dto.stepPrice = auction.getStepPrice();
        dto.leaderId = auction.getCurrentWinnerId();
        if (dto.leaderId != null) {
            User leader = userDao.findById(dto.leaderId);
            if (leader != null) {
                dto.leaderName = displayName(leader);
            }
        }
        ZoneId zone = ZoneId.systemDefault();
        dto.startTime = auction.getStartTime().atZone(zone).toInstant().toEpochMilli();
        dto.endTime = auction.getEndTime().atZone(zone).toInstant().toEpochMilli();
        dto.paymentDeadline = auction.getEndTime().plus(AuctionService.PAYMENT_GRACE).atZone(zone).toInstant().toEpochMilli();
        dto.bidCount = bidDao.countByAuctionId(auction.getId());
        return dto;
    }

    BidDTO[] history(String auctionId) {
        Map<String, String> names = new HashMap<>();
        return bidDao.findByAuctionId(auctionId).stream().map(bid -> {
            String name = names.computeIfAbsent(bid.getBidderId(), id -> displayName(userDao.findById(id)));
            return toDto(bid, name, null, false);
        }).toArray(BidDTO[]::new);
    }

    static String displayName(User user) {
        if (user == null) return "Ẩn danh";
        return user.getFullName() == null || user.getFullName().isBlank() ? user.getUsername() : user.getFullName();
    }

    static BidDTO toDto(BidTransaction bid, String bidderName, LocalDateTime endTime, boolean extended) {
        BidDTO dto = new BidDTO();
        dto.id = bid.getId();
        dto.auctionId = bid.getAuctionId();
        dto.bidderId = bid.getBidderId();
        dto.bidderName = bidderName;
        dto.amount = bid.getBidAmount();
        dto.timestamp = bid.getBidTime().atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
        if (endTime != null) dto.endTime = endTime.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
        dto.extended = extended;
        return dto;
    }

}
