package com.auction.client.util;

public final class UserSession {

    private static UserSession instance;

    private String username;
    private String fullName;
    private String role;

    private UserSession() {}

    public static UserSession getInstance() {
        if (instance == null) {
            instance = new UserSession();
        }
        return instance;
    }

    public static void login(String username, String fullName, String role) {
        UserSession s = getInstance();
        s.username = username;
        s.fullName = fullName;
        s.role     = role != null ? role.toUpperCase() : "BIDDER";
    }

    public static void logout() {
        getInstance().username = null;
        getInstance().fullName = null;
        getInstance().role     = null;
    }

    public String getUsername() { return username; }
    public String getFullName() { return fullName != null ? fullName : username; }
    public String getRole()     { return role != null ? role : "BIDDER"; }

    public boolean isSeller() { return "SELLER".equals(role); }
    public boolean isAdmin()  { return "ADMIN".equals(role);  }
    public boolean isBidder() { return "BIDDER".equals(role) || role == null; }
}
