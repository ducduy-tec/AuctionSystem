package com.auction.common.protocol.dto;

public class BidDTO {
    public String id;
    public String auctionId;
    public String bidderId;
    public String bidderName;
    public long amount;
    public long timestamp;     // Epoch milliseconds (UTC)
    public boolean auto;
}
