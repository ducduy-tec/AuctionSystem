package com.auction.common.model.item;

public class Vehicle extends Item {
    private String make;
    private String modelName;
    private int manufacturingYear;
    private double mileage;

    public Vehicle() { super(); }

    public Vehicle(String id, String title, String description, double startingPrice, String sellerId,
                   String make, String modelName, int manufacturingYear, double mileage) {
        super(id, title, description, startingPrice, sellerId);
        this.make = make;
        this.modelName = modelName;
        this.manufacturingYear = manufacturingYear;
        this.mileage = mileage;
    }

    @Override
    public String getCategory() { return "VEHICLE"; }

    public String getMake() { return make; }
    public void setMake(String make) { this.make = make; }
    public String getModelName() { return modelName; }
    public void setModelName(String modelName) { this.modelName = modelName; }
    public int getManufacturingYear() { return manufacturingYear; }
    public void setManufacturingYear(int manufacturingYear) { this.manufacturingYear = manufacturingYear; }
    public double getMileage() { return mileage; }
    public void setMileage(double mileage) { this.mileage = mileage; }
}