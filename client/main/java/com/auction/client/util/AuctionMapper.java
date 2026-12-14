package com.auction.client.util;

import com.auction.client.model.AuctionItem;
import com.auction.client.model.AuctionStatus;
import com.auction.common.protocol.dto.AuctionDTO;
import javafx.scene.paint.Color;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;

public final class AuctionMapper {

    public static final Duration PAYMENT_GRACE = Duration.ofMinutes(5);

    private static final Color[] PALETTE = {
        Color.web("#245c78"), Color.web("#5a3a6e"), Color.web("#4a3a1e"),
        Color.web("#1e3a5f"), Color.web("#3a3a1e"), Color.web("#1a4a3a"),
        Color.web("#4a1a2e"), Color.web("#2a4a1a"), Color.web("#4a2a1a")
    };

    private AuctionMapper() {}

    public static AuctionItem fromDTO(AuctionDTO dto) {
        String rawType = (dto.item != null && dto.item.type != null) ? dto.item.type : "ELECTRONICS";
        String category = switch (rawType.toUpperCase()) {
            case "ELECTRONICS" -> "Điện tử";
            case "ART"         -> "Nghệ thuật";
            case "VEHICLE"     -> "Xe cộ";
            default            -> rawType;
        };

        AuctionStatus clientStatus = resolveStatusFromDTO(dto.status, dto.startTime, dto.endTime);

        LocalDateTime now = LocalDateTime.now();
        LocalDateTime startTime = toLocalDateTime(dto.startTime);
        LocalDateTime endTime = toLocalDateTime(dto.endTime);

        long remainingSeconds = 0;
        if (clientStatus == AuctionStatus.OPEN && startTime != null && startTime.isAfter(now)) {
            remainingSeconds = Duration.between(now, startTime).getSeconds();
        } else if (clientStatus == AuctionStatus.RUNNING && endTime != null && endTime.isAfter(now)) {
            remainingSeconds = Duration.between(now, endTime).getSeconds();
        } else if (clientStatus == AuctionStatus.FINISHED) {
            if (endTime == null) {
                remainingSeconds = AuctionItem.PAYMENT_TIMEOUT_SECONDS;
            } else {
                LocalDateTime deadline = endTime.plus(PAYMENT_GRACE);
                remainingSeconds = deadline.isAfter(now) ? Duration.between(now, deadline).getSeconds() : 0;
            }
        }

        long runningDurationSeconds = (startTime != null && endTime != null && endTime.isAfter(startTime))
                ? Duration.between(startTime, endTime).getSeconds()
                : 0;

        String itemId = (dto.item != null && dto.item.id != null) ? dto.item.id : dto.id;
        String title = (dto.item != null && dto.item.name != null) ? dto.item.name : "Sản phẩm #" + dto.id;

        AuctionItem ai = new AuctionItem(
                dto.id,
                title,
                category,
                dto.currentPrice,
                dto.bidCount,
                remainingSeconds,
                clientStatus,
                colorFor(itemId)
        );
        if (runningDurationSeconds > 0) {
            ai.setRunningDurationSeconds(runningDurationSeconds);
        }
        ai.setLeaderId(dto.leaderId);
        if (dto.leaderName != null) {
            ai.setLeaderName(dto.leaderName);
        }
        return ai;
    }

    private static AuctionStatus resolveStatusFromDTO(String rawStatus, long startMillis, long endMillis) {
        AuctionStatus mapped = switch (rawStatus != null ? rawStatus.toUpperCase() : "OPEN") {
            case "RUNNING"  -> AuctionStatus.RUNNING;
            case "FINISHED" -> AuctionStatus.FINISHED;
            case "PAID"     -> AuctionStatus.PAID;
            case "CANCELED", "CANCELLED" -> AuctionStatus.CANCELLED;
            default         -> AuctionStatus.OPEN;
        };

        LocalDateTime now = LocalDateTime.now();
        LocalDateTime startTime = toLocalDateTime(startMillis);
        LocalDateTime endTime = toLocalDateTime(endMillis);

        if (mapped == AuctionStatus.OPEN) {
            if (startTime != null && startTime.isAfter(now)) return AuctionStatus.OPEN;
            if (endTime != null && endTime.isAfter(now)) return AuctionStatus.RUNNING;
            return (endTime == null || endTime.plus(PAYMENT_GRACE).isAfter(now))
                    ? AuctionStatus.FINISHED
                    : AuctionStatus.CANCELLED;
        }
        if (mapped == AuctionStatus.RUNNING) {
            if (endTime != null && endTime.isAfter(now)) return AuctionStatus.RUNNING;
            return (endTime == null || endTime.plus(PAYMENT_GRACE).isAfter(now))
                    ? AuctionStatus.FINISHED
                    : AuctionStatus.CANCELLED;
        }
        if (mapped == AuctionStatus.FINISHED) {
            return (endTime == null || endTime.plus(PAYMENT_GRACE).isAfter(now))
                    ? AuctionStatus.FINISHED
                    : AuctionStatus.CANCELLED;
        }
        return mapped;
    }

    private static LocalDateTime toLocalDateTime(long millis) {
        if (millis <= 0) return null;
        return Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).toLocalDateTime();
    }

    private static Color colorFor(String id) {
        if (id == null || id.isBlank()) return PALETTE[0];
        int hash = Math.abs(id.hashCode());
        return PALETTE[hash % PALETTE.length];
    }
}
