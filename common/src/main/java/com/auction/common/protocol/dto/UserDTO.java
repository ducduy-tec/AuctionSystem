package com.auction.common.protocol.dto;

public class UserDTO {
    public String id;
    public String username;
    public String fullName;
    public String role;    // "BIDDER" | "SELLER" | "ADMIN"
    public double balance;
    public boolean banned;
}
