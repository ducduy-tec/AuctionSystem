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

        AuctionStatus clientStatus = mapStatus(auction.getStatus());

        long remainingSeconds = 0;
        LocalDateTime now = LocalDateTime.now();
        if (auction.getEndTime() != null && auction.getEndTime().isAfter(now)) {
            remainingSeconds = Duration.between(now, auction.getEndTime()).getSeconds();
        }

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
        if (leaderName != null) ai.setLeaderName(leaderName);
        return ai;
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
