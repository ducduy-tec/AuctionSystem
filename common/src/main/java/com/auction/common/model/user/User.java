package com.auction.common.model.user;

import com.auction.common.model.Entity;

public abstract class User extends Entity {
    protected String username;
    protected String passwordHash;
    protected String fullName;
    protected String email;
    private boolean banned;

    public User() { super(); }

    public User(String id, String username, String passwordHash, String fullName, String email) {
        super(id);
        this.username = username;
        this.passwordHash = passwordHash;
        this.fullName = fullName;
        this.email = email;
    }

    public abstract String getRole();

    public boolean isBanned() { return banned; }
    public void setBanned(boolean banned) { this.banned = banned; }

    public String getUsername() { return username; }
    public void setUsername(String username) { this.username = username; }
    public String getPasswordHash() { return passwordHash; }
    public void setPasswordHash(String passwordHash) { this.passwordHash = passwordHash; }
    public String getFullName() { return fullName; }
    public void setFullName(String fullName) { this.fullName = fullName; }
    public String getEmail() { return email; }
    public void setEmail(String email) { this.email = email; }
}
