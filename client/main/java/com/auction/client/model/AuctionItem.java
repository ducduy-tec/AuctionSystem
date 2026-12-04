package com.auction.client.model;

import com.auction.client.util.UserSession;
import javafx.scene.paint.Color;

import java.text.NumberFormat;
import java.util.Locale;

public class AuctionItem {
    private static final NumberFormat VND = NumberFormat.getInstance(Locale.of("vi", "VN"));
    private static final long DEFAULT_RUNNING_SECONDS = 2 * 3600L;
    public static final long PAYMENT_TIMEOUT_SECONDS = 5 * 60L;

    private final String id;
    private final String name;
    private final String category;
    private final Color placeholderColor;
    private double currentHighestBid;
    private int bidCount;
    private long remainingSeconds;
    private AuctionStatus status;
    private String leaderId;
    private String leaderName;
    private long runningDurationSeconds = DEFAULT_RUNNING_SECONDS;

    public AuctionItem(String id, String name, String category, double currentHighestBid,
                       int bidCount, long remainingSeconds, AuctionStatus status, Color placeholderColor) {
        this.id = id;
        this.name = name;
        this.category = category;
        this.currentHighestBid = currentHighestBid;
        this.bidCount = bidCount;
        this.remainingSeconds = remainingSeconds;
        this.status = status;
        this.placeholderColor = placeholderColor;
    }

    public void setRunningDurationSeconds(long runningDurationSeconds) {
        this.runningDurationSeconds = Math.max(0, runningDurationSeconds);
    }

    public String getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public String getCategory() {
        return category;
    }

    public Color getPlaceholderColor() {
        return placeholderColor;
    }

    public double getCurrentHighestBid() {
        return currentHighestBid;
    }

    public int getBidCount() {
        return bidCount;
    }

    public long getRemainingSeconds() {
        return remainingSeconds;
    }

    public AuctionStatus getStatus() {
        return status;
    }

    public void setRemainingSeconds(long remainingSeconds) {
        this.remainingSeconds = Math.max(0, remainingSeconds);
    }

    public void setStatus(AuctionStatus status) {
        this.status = status;
    }

    public void tick() {
        if (status == AuctionStatus.OPEN) {
            if (remainingSeconds > 0) {
                remainingSeconds--;
            }
            if (remainingSeconds == 0) {
                status = AuctionStatus.RUNNING;
                remainingSeconds = runningDurationSeconds;
            }
            return;
        }
        if (status == AuctionStatus.RUNNING) {
            if (remainingSeconds > 0) {
                remainingSeconds--;
            }
            if (remainingSeconds == 0) {
                status = AuctionStatus.FINISHED;
                remainingSeconds = PAYMENT_TIMEOUT_SECONDS;
            }
            return;
        }
        if (status == AuctionStatus.FINISHED) {
            if (remainingSeconds > 0) {
                remainingSeconds--;
            }
            if (remainingSeconds == 0) {
                status = AuctionStatus.CANCELLED;
            }
        }
    }

    public boolean isCurrentUserLeader() {
        UserSession session = UserSession.getInstance();
        if (session.isSeller() || session.isAdmin()) return false;
        String currentUserId = session.getUserId();
        if (currentUserId != null && !currentUserId.isBlank() && leaderId != null) {
            return currentUserId.equals(leaderId);
        }
        if (leaderName == null || leaderName.isBlank()) return false;
        return leaderName.equals(session.getFullName()) || leaderName.equals(session.getUsername());
    }

    public String getLeaderId() { return leaderId; }
    public void setLeaderId(String leaderId) { this.leaderId = leaderId; }
    public String getLeaderName() { return leaderName; }
    public void setLeaderName(String leaderName) { this.leaderName = leaderName; }

    public String formattedPrice() {
        return VND.format(currentHighestBid) + " ₫";
    }

    public String formattedBidCount() {
        return bidCount + " lượt trả giá";
    }

    public String formattedRemaining() {
        return switch (status) {
            case OPEN -> "Mở sau " + formatDuration(remainingSeconds);
            case RUNNING -> remainingSeconds > 0
                    ? "Còn " + formatDuration(remainingSeconds)
                    : AuctionStatus.FINISHED.getLabel();
            case FINISHED -> remainingSeconds > 0
                    ? "Chờ TT " + formatDuration(remainingSeconds)
                    : "Hết hạn TT";
            case PAID -> AuctionStatus.PAID.getLabel();
            case CANCELLED -> AuctionStatus.CANCELLED.getLabel();
        };
    }

    private static String formatDuration(long totalSeconds) {
        long days = totalSeconds / 86_400;
        long hours = (totalSeconds % 86_400) / 3600;
        long minutes = (totalSeconds % 3600) / 60;
        long seconds = totalSeconds % 60;
        if (days > 0) {
            return String.format("%d ngày %02d:%02d:%02d", days, hours, minutes, seconds);
        }
        return String.format("%02d:%02d:%02d", hours, minutes, seconds);
    }
}
