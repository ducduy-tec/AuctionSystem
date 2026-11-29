package com.auction.client.util;

import com.auction.common.model.Auction;
import com.auction.common.model.item.Item;
import com.auction.client.model.AuctionItem;
import com.auction.client.model.AuctionStatus;

import javafx.scene.paint.Color;

import java.time.Duration;
import java.time.LocalDateTime;

public final class AuctionMapper {

    private static final Color[] PALETTE = {
        Color.web("#245c78"), Color.web("#5a3a6e"), Color.web("#4a3a1e"),
        Color.web("#1e3a5f"), Color.web("#3a3a1e"), Color.web("#1a4a3a"),
        Color.web("#4a1a2e"), Color.web("#2a4a1a"), Color.web("#4a2a1a")
    };

    private AuctionMapper() {}

    public static AuctionItem toAuctionItem(Auction auction, Item item, int bidCount, String leaderName) {
        String category = switch (item.getCategory()) {
            case "ELECTRONICS" -> "Điện tử";
            case "ART"         -> "Nghệ thuật";
            case "VEHICLE"     -> "Xe cộ";
            default            -> item.getCategory();
        };

        AuctionStatus clientStatus = resolveStatus(auction);

        LocalDateTime now = LocalDateTime.now();
        LocalDateTime startTime = auction.getStartTime();
        LocalDateTime endTime = auction.getEndTime();
        long remainingSeconds = resolveRemainingSeconds(auction, clientStatus, now);
        long runningDurationSeconds = (startTime != null && endTime != null && endTime.isAfter(startTime))
                ? Duration.between(startTime, endTime).getSeconds()
                : 0;

        Color color = colorFor(item.getId());

        AuctionItem ai = new AuctionItem(
                auction.getId(),
                item.getTitle(),
                category,
                auction.getCurrentPrice(),
                bidCount,
                remainingSeconds,
                clientStatus,
                color
        );
        if (runningDurationSeconds > 0) {
            ai.setRunningDurationSeconds(runningDurationSeconds);
        }
        ai.setLeaderId(auction.getCurrentWinnerId());
        if (leaderName != null) ai.setLeaderName(leaderName);
        return ai;
    }

    public static AuctionStatus resolveStatus(Auction auction) {
        AuctionStatus mapped = mapStatus(auction.getStatus());
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime startTime = auction.getStartTime();
        LocalDateTime endTime = auction.getEndTime();
        if (mapped == AuctionStatus.OPEN) {
            if (startTime != null && startTime.isAfter(now)) return AuctionStatus.OPEN;
            if (endTime != null && endTime.isAfter(now)) return AuctionStatus.RUNNING;
            return AuctionStatus.FINISHED;
        }
        if (mapped == AuctionStatus.RUNNING) {
            return (endTime != null && endTime.isAfter(now))
                    ? AuctionStatus.RUNNING
                    : AuctionStatus.FINISHED;
        }
        return mapped;
    }

    public static long resolveRemainingSeconds(Auction auction, AuctionStatus status, LocalDateTime now) {
        if (status == AuctionStatus.OPEN && auction.getStartTime() != null && auction.getStartTime().isAfter(now)) {
            return Duration.between(now, auction.getStartTime()).getSeconds();
        }
        if (status == AuctionStatus.RUNNING && auction.getEndTime() != null && auction.getEndTime().isAfter(now)) {
            return Duration.between(now, auction.getEndTime()).getSeconds();
        }
        return 0;
    }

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

    public static com.auction.common.model.AuctionStatus toCommonStatus(AuctionStatus s) {
        if (s == null) return com.auction.common.model.AuctionStatus.OPEN;
        return switch (s) {
            case OPEN      -> com.auction.common.model.AuctionStatus.OPEN;
            case RUNNING   -> com.auction.common.model.AuctionStatus.RUNNING;
            case FINISHED  -> com.auction.common.model.AuctionStatus.FINISHED;
            case PAID      -> com.auction.common.model.AuctionStatus.PAID;
            case CANCELLED -> com.auction.common.model.AuctionStatus.CANCELED;
        };
    }

    private static Color colorFor(String id) {
        if (id == null || id.isBlank()) return PALETTE[0];
        int hash = Math.abs(id.hashCode());
        return PALETTE[hash % PALETTE.length];
    }
}
