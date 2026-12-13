package com.auction.server.concurrency;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.locks.ReentrantLock;

public final class AuctionLockManager {

    private static final ConcurrentMap<String, ReentrantLock> LOCKS = new ConcurrentHashMap<>();

    private AuctionLockManager() {}

    public static ReentrantLock lockFor(String auctionId) {
        if (auctionId == null || auctionId.isBlank()) {
            throw new IllegalArgumentException("auctionId không được để trống.");
        }
        return LOCKS.computeIfAbsent(auctionId, ignored -> new ReentrantLock(true));
    }
}
