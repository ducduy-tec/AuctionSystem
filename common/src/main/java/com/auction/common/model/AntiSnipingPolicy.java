package com.auction.common.model;

import java.time.Duration;
import java.time.LocalDateTime;

public final class AntiSnipingPolicy {
    public static final Duration WINDOW = Duration.ofSeconds(30);
    public static final Duration EXTENSION = Duration.ofSeconds(30);

    private AntiSnipingPolicy() {}

    public static boolean shouldExtend(LocalDateTime endTime, LocalDateTime bidTime) {
        return endTime != null && bidTime != null && bidTime.isBefore(endTime)
                && Duration.between(bidTime, endTime).compareTo(WINDOW) <= 0;
    }

    public static LocalDateTime apply(LocalDateTime endTime, LocalDateTime bidTime) {
        return shouldExtend(endTime, bidTime) ? endTime.plus(EXTENSION) : endTime;
    }

    public static String message() {
        return "Phiên được gia hạn thêm " + EXTENSION.toSeconds() + " giây!";
    }
}
