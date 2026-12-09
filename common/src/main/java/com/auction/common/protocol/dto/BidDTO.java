package com.auction.common.protocol.dto;

public class BidDTO {
    public String id;
    public String auctionId;
    public String bidderId;
    public String bidderName;
    public double amount;
    public long timestamp;     // Epoch milliseconds (UTC)
    public long endTime;       // Epoch milliseconds (UTC)
    public boolean extended;
    public boolean auto;
}
