package com.auction.server.concurrency;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantLock;

/** Coordinates price changes for the same auction inside this application process. */
public final class AuctionLockManager {

    private static final ConcurrentHashMap<String, ReentrantLock> LOCKS = new ConcurrentHashMap<>();

    private AuctionLockManager() {}

    public static ReentrantLock lockFor(String auctionId) {
        return LOCKS.computeIfAbsent(auctionId, ignored -> new ReentrantLock());
    }
}
