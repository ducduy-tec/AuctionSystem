package com.auction.common.model.item;

public class Art extends Item {
    private String artist;
    private int yearCreated;
    private String medium; // Sơn dầu, gốm sứ, tranh chì...

    public Art() { super(); }

    public Art(String id, String title, String description, double startingPrice, String sellerId,
               String artist, int yearCreated, String medium) {
        super(id, title, description, startingPrice, sellerId);
        this.artist = artist;
        this.yearCreated = yearCreated;
        this.medium = medium;
    }

    @Override
    public String getCategory() { return "ART"; }

    public String getArtist() { return artist; }
    public void setArtist(String artist) { this.artist = artist; }
    public int getYearCreated() { return yearCreated; }
    public void setYearCreated(int yearCreated) { this.yearCreated = yearCreated; }
    public String getMedium() { return medium; }
    public void setMedium(String medium) { this.medium = medium; }
}