package com.auction.server.pattern.factory;

import com.auction.common.model.item.Art;
import com.auction.common.model.item.Electronics;
import com.auction.common.model.item.Item;
import com.auction.common.model.item.Vehicle;

import java.util.Map;

public class ItemFactory {

    private ItemFactory() {}

    /**
     * Factory Method tạo Item đa hình theo loại (type).
     */
    public static Item createItem(String type, String id, String title, String description,
                                  double startingPrice, String sellerId, Map<String, Object> extraAttributes) {
        if (type == null || type.isBlank()) {
            throw new IllegalArgumentException("Loại sản phẩm không được để trống!");
        }

        return switch (type.trim().toUpperCase()) {
            case "ELECTRONICS" -> {
                String brand = (String) extraAttributes.getOrDefault("brand", "");
                String model = (String) extraAttributes.getOrDefault("model", "");
                int warranty = (int) extraAttributes.getOrDefault("warrantyMonths", 0);
                yield new Electronics(id, title, description, startingPrice, sellerId, brand, model, warranty);
            }
            case "ART" -> {
                String artist = (String) extraAttributes.getOrDefault("artist", "");
                int year = (int) extraAttributes.getOrDefault("yearCreated", 0);
                String medium = (String) extraAttributes.getOrDefault("medium", "");
                yield new Art(id, title, description, startingPrice, sellerId, artist, year, medium);
            }
            case "VEHICLE" -> {
                String make = (String) extraAttributes.getOrDefault("make", "");
                String modelName = (String) extraAttributes.getOrDefault("modelName", "");
                int year = (int) extraAttributes.getOrDefault("manufacturingYear", 0);
                double mileage = (double) extraAttributes.getOrDefault("mileage", 0.0);
                yield new Vehicle(id, title, description, startingPrice, sellerId, make, modelName, year, mileage);
            }
            default -> throw new IllegalArgumentException("Loại sản phẩm không hợp lệ: " + type);
        };
    }

    /** Tạo trực tiếp Art */
    public static Art createArt(String id, String title, String description, double startingPrice,
                               String sellerId, String artist, int yearCreated, String medium) {
        return new Art(id, title, description, startingPrice, sellerId, artist, yearCreated, medium);
    }

    /** Tạo trực tiếp Electronics */
    public static Electronics createElectronics(String id, String title, String description, double startingPrice,
                                               String sellerId, String brand, String model, int warrantyMonths) {
        return new Electronics(id, title, description, startingPrice, sellerId, brand, model, warrantyMonths);
    }
    

        public static Vehicle createVehicle(String id, String title, String description, double startingPrice,
                                       String sellerId, String make, String modelName, int manufacturingYear, doub
            on, startingPrice, sellerId, make, modelName, manufacturingYear, mileage);
    }
}


            
                
