package com.auction.common.dto;

import com.auction.common.model.BidTransaction;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/** State sent to room listeners after a manual bid and its automatic responses commit. */
public class BidUpdateEvent {
    private String auctionId;
    private double currentPrice;
    private String currentWinnerId;
    private List<BidTransaction> newBids = new ArrayList<>();
    private LocalDateTime updatedAt = LocalDateTime.now();

    public BidUpdateEvent() {}

    public BidUpdateEvent(String auctionId, double currentPrice, String currentWinnerId,
                          List<BidTransaction> newBids, LocalDateTime updatedAt) {
        this.auctionId = auctionId;
        this.currentPrice = currentPrice;
        this.currentWinnerId = currentWinnerId;
        this.newBids = newBids == null ? new ArrayList<>() : new ArrayList<>(newBids);
        this.updatedAt = updatedAt == null ? LocalDateTime.now() : updatedAt;
    }

    public String getAuctionId() { return auctionId; }
    public void setAuctionId(String auctionId) { this.auctionId = auctionId; }
    public double getCurrentPrice() { return currentPrice; }
    public void setCurrentPrice(double currentPrice) { this.currentPrice = currentPrice; }
    public String getCurrentWinnerId() { return currentWinnerId; }
    public void setCurrentWinnerId(String currentWinnerId) { this.currentWinnerId = currentWinnerId; }
    public List<BidTransaction> getNewBids() { return newBids; }
    public void setNewBids(List<BidTransaction> newBids) {
        this.newBids = newBids == null ? new ArrayList<>() : new ArrayList<>(newBids);
    }
    public LocalDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(LocalDateTime updatedAt) { this.updatedAt = updatedAt; }
}
