package com.auction.common.protocol.dto;

public class UserDTO {
    public int id;
    public String username;
    public String role;    // "BIDDER" | "SELLER" | "ADMIN"
    public long balance;
}
