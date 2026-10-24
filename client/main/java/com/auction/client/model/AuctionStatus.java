package com.auction.client.model;

public enum AuctionStatus {
    OPEN("Open"),
    RUNNING("Running"),
    FINISHED("Finished"),
    PAID("Paid"),
    CANCELLED("Cancelled");

    private final String label;

    AuctionStatus(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }

    public boolean isSettled() {
        return this == PAID || this == CANCELLED;
    }
}
