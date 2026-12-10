package com.auction.client.util;

import com.auction.common.model.Auction;
import com.auction.client.model.AuctionItem;
import com.auction.client.model.AuctionStatus;
import com.auction.common.protocol.dto.AuctionDTO;
import java.time.Instant;
import java.time.ZoneId;

import javafx.scene.paint.Color;

import java.time.Duration;
import java.time.LocalDateTime;

public final class AuctionMapper {

    public static final Duration PAYMENT_GRACE = Duration.ofMinutes(5);

    public static LocalDateTime fromEpoch(long timestamp) {
        return LocalDateTime.ofInstant(Instant.ofEpochMilli(timestamp), ZoneId.systemDefault());
    }

    public static Auction auction(AuctionDTO dto) {
        Auction auction = new Auction();
        auction.setId(dto.id);
        auction.setStatus(com.auction.common.model.AuctionStatus.valueOf(dto.status));
        auction.setStartTime(fromEpoch(dto.startTime));
        auction.setEndTime(fromEpoch(dto.endTime));
        auction.setCurrentWinnerId(dto.leaderId);
        auction.setCurrentPrice(dto.currentPrice);
        return auction;
    }

    public static AuctionItem toAuctionItem(AuctionDTO dto) {
        AuctionStatus status = mapStatus(com.auction.common.model.AuctionStatus.valueOf(dto.status));
        long deadline = switch (status) {
            case OPEN -> dto.startTime;
            case RUNNING -> dto.endTime;
            case FINISHED -> dto.endTime + PAYMENT_GRACE.toMillis();
            default -> 0;
        };
        long now = dto.serverTime == 0 ? System.currentTimeMillis() : dto.serverTime;
        long seconds = deadline == 0 ? 0 : Math.max(1, Math.ceilDiv(deadline - now, 1000L));
        String category = switch (dto.item.type) {
            case "ELECTRONICS" -> "Điện tử";
            case "ART" -> "Nghệ thuật";
            case "VEHICLE" -> "Xe cộ";
            default -> dto.item.type;
        };
        AuctionItem item = new AuctionItem(dto.id, dto.item.name, category, dto.currentPrice,
                dto.bidCount, seconds, status, colorFor(dto.item.id));
        item.setLeaderId(dto.leaderId);
        item.setLeaderName(dto.leaderName);
        return item;
    }

    private static final Color[] PALETTE = {
        Color.web("#245c78"), Color.web("#5a3a6e"), Color.web("#4a3a1e"),
        Color.web("#1e3a5f"), Color.web("#3a3a1e"), Color.web("#1a4a3a"),
        Color.web("#4a1a2e"), Color.web("#2a4a1a"), Color.web("#4a2a1a")
    };

    private AuctionMapper() {}

    public static AuctionStatus mapStatus(com.auction.common.model.AuctionStatus s) {
        if (s == null) return AuctionStatus.OPEN;
        return switch (s) {
            case OPEN     -> AuctionStatus.OPEN;
            case RUNNING  -> AuctionStatus.RUNNING;
            case FINISHED -> AuctionStatus.FINISHED;
            case PAID     -> AuctionStatus.PAID;
            case CANCELED -> AuctionStatus.CANCELLED;
        };
    }

    private static Color colorFor(String id) {
        if (id == null || id.isBlank()) return PALETTE[0];
        int hash = Math.abs(id.hashCode());
        return PALETTE[hash % PALETTE.length];
    }
}
