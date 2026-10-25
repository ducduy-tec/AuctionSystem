package com.auction.common.model;

import java.time.LocalDateTime;

public class AutoBid extends Entity {
    private String auctionId;
    private String bidderId;
    private double maxBid;
    private double increment;
    private LocalDateTime registeredAt;

    public AutoBid() {
        super();
        this.registeredAt = LocalDateTime.now();
    }

    public AutoBid(String id, String auctionId, String bidderId, double maxBid, double increment) {
        super(id);
        this.auctionId = auctionId;
        this.bidderId = bidderId;
        this.maxBid = maxBid;
        this.increment = increment;
        this.registeredAt = LocalDateTime.now();
    }

    public String getAuctionId() { return auctionId; }
    public void setAuctionId(String auctionId) { this.auctionId = auctionId; }
    public String getBidderId() { return bidderId; }
    public void setBidderId(String bidderId) { this.bidderId = bidderId; }
    public double getMaxBid() { return maxBid; }
    public void setMaxBid(double maxBid) { this.maxBid = maxBid; }
    public double getIncrement() { return increment; }
    public void setIncrement(double increment) { this.increment = increment; }
    public LocalDateTime getRegisteredAt() { return registeredAt; }
    public void setRegisteredAt(LocalDateTime registeredAt) { this.registeredAt = registeredAt; }
}