package com.auction.common.model.user;

public class Seller extends User {
    private double rating;
    private String bankAccountNumber;

    public Seller() { super(); }

    public Seller(String id, String username, String passwordHash, String fullName, String email, String bankAccountNumber) {
        super(id, username, passwordHash, fullName, email);
        this.rating = 5.0;
        this.bankAccountNumber = bankAccountNumber;
    }

    @Override
    public String getRole() { return "SELLER"; }

    public double getRating() { return rating; }
    public void setRating(double rating) { this.rating = rating; }
    public String getBankAccountNumber() { return bankAccountNumber; }
    public void setBankAccountNumber(String bankAccountNumber) { this.bankAccountNumber = bankAccountNumber; }
}