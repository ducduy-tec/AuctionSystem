package com.auction.client.util;

import com.auction.client.model.AuctionItem;
import com.auction.client.model.AuctionStatus;
import com.auction.common.exception.DataAccessException;
import com.auction.common.model.Auction;
import com.auction.common.model.item.Item;
import com.auction.common.protocol.dto.AuctionDTO;
import com.auction.server.dao.impl.AuctionDaoImpl;
import javafx.scene.paint.Color;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;

public final class AuctionMapper {

    public static final Duration PAYMENT_GRACE = Duration.ofMinutes(5);

    public static void reconcileWithDb(AuctionItem item) {
        if (item == null) return;
        try {
            Auction auction = new AuctionDaoImpl().findById(item.getId());
            if (auction == null) return;
            AuctionStatus resolved = resolveStatus(auction);
            item.setStatus(resolved);
            item.setRemainingSeconds(resolveRemainingSeconds(auction, resolved, LocalDateTime.now()));
            syncExpiredStatusIfNeeded(auction, resolved);
        } catch (DataAccessException ignored) {}
    }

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

    public static long resolveRemainingSeconds(Auction auction, AuctionStatus status, LocalDateTime now) {
        if (status == AuctionStatus.OPEN && auction.getStartTime() != null && auction.getStartTime().isAfter(now)) {
            return Duration.between(now, auction.getStartTime()).getSeconds();
        }
        if (status == AuctionStatus.RUNNING && auction.getEndTime() != null && auction.getEndTime().isAfter(now)) {
            return Duration.between(now, auction.getEndTime()).getSeconds();
        }
        if (status == AuctionStatus.FINISHED) {
            if (auction.getEndTime() == null) return AuctionItem.PAYMENT_TIMEOUT_SECONDS;
            LocalDateTime deadline = auction.getEndTime().plus(PAYMENT_GRACE);
            return deadline.isAfter(now) ? Duration.between(now, deadline).getSeconds() : 0;
        }
        return 0;
    }

    public static boolean updateStatusInDb(String auctionId, AuctionStatus newStatus) {
        if (auctionId == null || auctionId.isBlank() || newStatus == null) return false;
        try {
            AuctionDaoImpl dao = new AuctionDaoImpl();
            Auction auction = dao.findById(auctionId);
            if (auction == null) return true;
            com.auction.common.model.AuctionStatus target = toCommonStatus(newStatus);
            if (auction.getStatus() != target) {
                auction.setStatus(target);
                dao.update(auction);
            }
            return true;
        } catch (DataAccessException e) {
            return false;
        }
    }

    public static boolean completePayment(AuctionItem item) {
        if (item == null || item.getStatus() != AuctionStatus.FINISHED || !item.isCurrentUserLeader()) {
            return false;
        }
        if (!updateStatusInDb(item.getId(), AuctionStatus.PAID)) {
            return false;
        }
        item.setStatus(AuctionStatus.PAID);
        return true;
    }

    public static void syncExpiredStatusIfNeeded(Auction auction, AuctionStatus resolvedStatus) {
        if (auction == null || resolvedStatus == null) return;
        com.auction.common.model.AuctionStatus target = toCommonStatus(resolvedStatus);
        if (auction.getStatus() != target) {
            auction.setStatus(target);
            try {
                new AuctionDaoImpl().update(auction);
            } catch (DataAccessException ignored) {}
        }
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
