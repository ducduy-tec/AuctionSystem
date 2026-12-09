package com.auction.server.websocket;

import com.auction.common.model.Auction;
import com.auction.common.model.BidTransaction;
import com.auction.common.model.item.Art;
import com.auction.common.model.item.Electronics;
import com.auction.common.model.item.Item;
import com.auction.common.model.item.Vehicle;
import com.auction.common.model.user.User;
import com.auction.common.protocol.dto.AuctionDTO;
import com.auction.common.protocol.dto.BidDTO;
import com.auction.common.protocol.dto.ItemDTO;
import com.auction.server.dao.BidDao;
import com.auction.server.dao.ItemDao;
import com.auction.server.dao.UserDao;
import com.auction.server.dao.impl.BidDaoImpl;
import com.auction.server.dao.impl.ItemDaoImpl;

import java.time.ZoneId;
import java.time.LocalDateTime;
import java.util.HashMap;

final class AuctionPayloadMapper {
    private final ItemDao itemDao = new ItemDaoImpl();
    private final BidDao bidDao = new BidDaoImpl();
    private final UserDao userDao;

    AuctionPayloadMapper(UserDao userDao) {
        this.userDao = userDao;
    }

    AuctionDTO toDto(Auction auction) {
        AuctionDTO dto = new AuctionDTO();
        dto.id = auction.getId();
        Item item = itemDao.findById(auction.getItemId());
        if (item != null) {
            dto.item = toDto(item);
        }
        dto.status = auction.getStatus().name();
        dto.currentPrice = auction.getCurrentPrice();
        dto.stepPrice = auction.getStepPrice();
        dto.leaderId = auction.getCurrentWinnerId();
        if (dto.leaderId != null) {
            User leader = userDao.findById(dto.leaderId);
            if (leader != null) {
                dto.leaderName = leader.getUsername();
            }
        }
        ZoneId zone = ZoneId.systemDefault();
        dto.startTime = auction.getStartTime().atZone(zone).toInstant().toEpochMilli();
        dto.endTime = auction.getEndTime().atZone(zone).toInstant().toEpochMilli();
        dto.bidCount = bidDao.countByAuctionId(auction.getId());
        return dto;
    }

    static BidDTO toDto(BidTransaction bid, String bidderName, LocalDateTime endTime, boolean extended) {
        BidDTO dto = new BidDTO();
        dto.id = bid.getId();
        dto.auctionId = bid.getAuctionId();
        dto.bidderId = bid.getBidderId();
        dto.bidderName = bidderName;
        dto.amount = bid.getBidAmount();
        dto.timestamp = bid.getBidTime().atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
        dto.endTime = endTime.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
        dto.extended = extended;
        return dto;
    }

    private static ItemDTO toDto(Item item) {
        ItemDTO dto = new ItemDTO();
        dto.id = item.getId();
        dto.type = item.getCategory();
        dto.name = item.getTitle();
        dto.description = item.getDescription();
        dto.startingPrice = item.getStartingPrice();
        dto.sellerId = item.getSellerId();
        dto.attributes = new HashMap<>();
        switch (item) {
            case Art art -> {
                dto.attributes.put("artist", art.getArtist());
                dto.attributes.put("yearCreated", art.getYearCreated());
                dto.attributes.put("medium", art.getMedium());
            }
            case Electronics electronics -> {
                dto.attributes.put("brand", electronics.getBrand());
                dto.attributes.put("model", electronics.getModel());
                dto.attributes.put("warrantyMonths", electronics.getWarrantyMonths());
            }
            case Vehicle vehicle -> {
                dto.attributes.put("make", vehicle.getMake());
                dto.attributes.put("modelName", vehicle.getModelName());
                dto.attributes.put("manufacturingYear", vehicle.getManufacturingYear());
                dto.attributes.put("mileage", vehicle.getMileage());
            }
            default -> { }
        }
        return dto;
    }
}
