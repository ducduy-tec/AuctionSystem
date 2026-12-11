package com.auction.common.protocol.dto;

public class AuctionDTO {
    public long serverTime;
    public String id;
    public ItemDTO item;
    public String status;      // "OPEN" | "RUNNING" | "FINISHED" | "CANCELED" | "PAID"
    public double currentPrice;
    public double stepPrice;
    public String leaderId;
    public String leaderName;
    public long startTime;     // Epoch milliseconds (UTC)
    public long paymentDeadline;
    public long endTime;       // Epoch milliseconds (UTC)
    public int bidCount;
    public BidDTO[] history; // Included in the SUBSCRIBE snapshot.
}
