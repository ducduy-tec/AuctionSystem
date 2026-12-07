package com.auction.common.protocol.dto;

public class AuctionDTO {
    public int id;
    public ItemDTO item;
    public String status;      // "PENDING" | "RUNNING" | "FINISHED" | "CANCELLED"
    public long currentPrice;
    public Integer leaderId;
    public String leaderName;
    public long startTime;     // Epoch milliseconds (UTC)
    public long endTime;       // Epoch milliseconds (UTC)
    public int bidCount;
}
