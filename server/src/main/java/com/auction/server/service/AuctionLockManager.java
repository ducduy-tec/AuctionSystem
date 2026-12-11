package com.auction.server.service;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantLock;

public final class AuctionLockManager {
    private static final AuctionLockManager SHARED = new AuctionLockManager();
    private final ConcurrentHashMap<String, Entry> entries = new ConcurrentHashMap<>();

    public static AuctionLockManager shared() {
        return SHARED;
    }

    public interface Guard extends AutoCloseable {
        @Override void close();
    }

    public Guard acquire(String auctionId) {
        Entry entry = retain(auctionId);
        entry.lock.lock();
        return () -> release(auctionId, entry);
    }

    Guard tryAcquire(String auctionId) {
        Entry entry = retain(auctionId);
        if (entry.lock.tryLock()) return () -> release(auctionId, entry);
        forget(auctionId);
        return null;
    }

    private Entry retain(String id) {
        if (id == null || id.isBlank()) throw new IllegalArgumentException("Thiếu mã phiên đấu giá.");
        return entries.compute(id, (key, current) -> {
            Entry entry = current == null ? new Entry() : current;
            entry.users++;
            return entry;
        });
    }

    private void release(String id, Entry entry) {
        entry.lock.unlock();
        forget(id);
    }

    private void forget(String id) {
        // Count waiters as well as owners so the same ID never has two live locks.
        entries.computeIfPresent(id, (key, entry) -> --entry.users == 0 ? null : entry);
    }

    private static final class Entry {
        final ReentrantLock lock = new ReentrantLock();
        int users;
    }
}
