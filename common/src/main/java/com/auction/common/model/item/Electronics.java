package com.auction.common.model.item;

public class Electronics extends Item {
    private String brand;
    private String model;
    private int warrantyMonths;

    public Electronics() { super(); }

    public Electronics(String id, String title, String description, double startingPrice, String sellerId,
                       String brand, String model, int warrantyMonths) {
        super(id, title, description, startingPrice, sellerId);
        this.brand = brand;
        this.model = model;
        this.warrantyMonths = warrantyMonths;
    }

    @Override
    public String getCategory() { return "ELECTRONICS"; }

    public String getBrand() { return brand; }
    public void setBrand(String brand) { this.brand = brand; }
    public String getModel() { return model; }
    public void setModel(String model) { this.model = model; }
    public int getWarrantyMonths() { return warrantyMonths; }
    public void setWarrantyMonths(int warrantyMonths) { this.warrantyMonths = warrantyMonths; }
}