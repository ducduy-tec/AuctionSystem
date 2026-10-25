package com.auction.common.model.user;

public class Admin extends User {
    private int permissionLevel;

    public Admin() { super(); }

    public Admin(String id, String username, String passwordHash, String fullName, String email, int permissionLevel) {
        super(id, username, passwordHash, fullName, email);
        this.permissionLevel = permissionLevel;
    }

    @Override
    public String getRole() { return "ADMIN"; }

    public int getPermissionLevel() { return permissionLevel; }
    public void setPermissionLevel(int permissionLevel) { this.permissionLevel = permissionLevel; }
}