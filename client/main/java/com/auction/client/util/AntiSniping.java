package com.auction.client.util;

import com.auction.common.model.Auction;

import java.time.Duration;
import java.time.LocalDateTime;
public final class AntiSniping {
    public static final Duration WINDOW = Duration.ofSeconds(30);
    public static final Duration EXTENSION = Duration.ofSeconds(30);
    public static final String MESSAGE = "phiên được gia hạn thêm 30 giây.";

    private AntiSniping() {}
    public static boolean isInWindow(LocalDateTime endTime, LocalDateTime bidTime) {
        if (endTime == null || bidTime == null || !bidTime.isBefore(endTime)) return false;
        return Duration.between(bidTime, endTime).compareTo(WINDOW) <= 0;
    }

    public static boolean apply(Auction auction, LocalDateTime bidTime) {
        if (auction == null || !isInWindow(auction.getEndTime(), bidTime)) return false;
        auction.setEndTime(auction.getEndTime().plus(EXTENSION));
        return true;
    }
    public static boolean wasExtended(LocalDateTime oldEnd, LocalDateTime newEnd) {
        return oldEnd != null && newEnd != null && newEnd.isAfter(oldEnd);
    }
}
