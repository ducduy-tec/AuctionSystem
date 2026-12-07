package com.auction.common.protocol.dto;

public class BidDTO {
    public int id;
    public int auctionId;
    public int bidderId;
    public String bidderName;
    public long amount;
    public long timestamp;     // Epoch milliseconds (UTC)
    public boolean auto;
}
