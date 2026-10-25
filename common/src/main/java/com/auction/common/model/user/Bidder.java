package com.auction.common.model.user;

public class Bidder extends User {
    private double balance;
    private String shippingAddress;

    public Bidder() { super(); }

    public Bidder(String id, String username, String passwordHash, String fullName, String email, double balance, String shippingAddress) {
        super(id, username, passwordHash, fullName, email);
        this.balance = balance;
        this.shippingAddress = shippingAddress;
    }

    @Override
    public String getRole() { return "BIDDER"; }

    public double getBalance() { return balance; }
    public void setBalance(double balance) { this.balance = balance; }
    public String getShippingAddress() { return shippingAddress; }
    public void setShippingAddress(String shippingAddress) { this.shippingAddress = shippingAddress; }
}