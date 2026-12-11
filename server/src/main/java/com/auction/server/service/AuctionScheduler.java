package com.auction.server.service;

import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

public final class AuctionScheduler implements AutoCloseable {
    private final AuctionService auctions;
    private final ScheduledExecutorService worker = Executors.newSingleThreadScheduledExecutor(
            Thread.ofPlatform().daemon().name("auction-scheduler").factory());

    public AuctionScheduler(AuctionService auctions) {
        this.auctions = auctions;
    }

    public void start() {
        auctions.autoCloseExpiredAuctions();
        worker.scheduleWithFixedDelay(() -> {
            try {
                auctions.autoCloseExpiredAuctions();
            } catch (RuntimeException ex) {
                System.getLogger(getClass().getName()).log(System.Logger.Level.ERROR, "Lỗi cập nhật các phiên đến hạn", ex);
            }
        }, 1, 1, TimeUnit.SECONDS);
    }

    @Override
    public void close() {
        worker.close();
    }
}
