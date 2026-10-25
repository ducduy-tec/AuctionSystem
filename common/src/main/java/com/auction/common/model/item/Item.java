package com.auction.common.model.item;

import com.auction.common.model.Entity;

public abstract class Item extends Entity {
    protected String title;
    protected String description;
    protected double startingPrice;
    protected String sellerId;

    public Item() { super(); }

    public Item(String id, String title, String description, double startingPrice, String sellerId) {
        super(id);
        this.title = title;
        this.description = description;
        this.startingPrice = startingPrice;
        this.sellerId = sellerId;
    }

    public abstract String getCategory();

    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }
    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }
    public double getStartingPrice() { return startingPrice; }
    public void setStartingPrice(double startingPrice) { this.startingPrice = startingPrice; }
    public String getSellerId() { return sellerId; }
    public void setSellerId(String sellerId) { this.sellerId = sellerId; }
}