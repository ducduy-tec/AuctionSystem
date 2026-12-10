package com.auction.client.util;

import com.auction.client.websocket.AuctionWebSocketClient;
import com.auction.common.protocol.dto.UserDTO;

public final class UserSession {

    private static UserSession instance;

    private String userId;
    private String username;
    private String fullName;
    private String role;
    private double balance;

    public static void login(UserDTO user) {
        login(user.id, user.username, user.fullName, user.role);
        getInstance().balance = user.balance;
    }

    public double getBalance() { return balance; }

    private UserSession() {}

    public static UserSession getInstance() {
        if (instance == null) {
            instance = new UserSession();
        }
        return instance;
    }

    public static void login(String userId, String username, String fullName, String role) {
        UserSession s = getInstance();
        s.userId   = userId;
        s.username = username;
        s.fullName = fullName;
        s.role     = role != null ? role.toUpperCase() : "BIDDER";
    }
    public static void login(String username, String fullName, String role) {
        login(null, username, fullName, role);
    }

    public static void logout() {
        AuctionWebSocketClient.shared().disconnect();
        UserSession s = getInstance();
        s.userId   = null;
        s.username = null;
        s.fullName = null;
        s.role     = null;
        s.balance  = 0;
    }

    public String getUserId()   { return userId; }
    public String getUsername() { return username; }
    public String getFullName() { return fullName != null ? fullName : username; }
    public String getRole()     { return role != null ? role : "BIDDER"; }

    public boolean isSeller() { return "SELLER".equals(role); }
    public boolean isAdmin()  { return "ADMIN".equals(role);  }
    public boolean isBidder() { return "BIDDER".equals(role) || role == null; }
}
