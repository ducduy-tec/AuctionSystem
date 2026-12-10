package com.auction.common.protocol.dto;

import com.auction.common.model.item.*;
import java.util.HashMap;
import java.util.Map;

public class ItemDTO {
    public String id;
    public String type;        // "ELECTRONICS" | "ART" | "VEHICLE"
    public String name;
    public String description;
    public double startingPrice;
    public String sellerId;
    public Map<String, Object> attributes;
    public static ItemDTO fromItem(Item item) {
        ItemDTO dto = new ItemDTO();
        dto.id = item.getId();
        dto.type = item.getCategory();
        dto.name = item.getTitle();
        dto.description = item.getDescription();
        dto.startingPrice = item.getStartingPrice();
        dto.sellerId = item.getSellerId();
        dto.attributes = new HashMap<>();
        switch (item) {
            case Art art -> {
                dto.attributes.put("artist", art.getArtist());
                dto.attributes.put("yearCreated", art.getYearCreated());
                dto.attributes.put("medium", art.getMedium());
            }
            case Electronics electronics -> {
                dto.attributes.put("brand", electronics.getBrand());
                dto.attributes.put("model", electronics.getModel());
                dto.attributes.put("warrantyMonths", electronics.getWarrantyMonths());
            }
            case Vehicle vehicle -> {
                dto.attributes.put("make", vehicle.getMake());
                dto.attributes.put("modelName", vehicle.getModelName());
                dto.attributes.put("manufacturingYear", vehicle.getManufacturingYear());
                dto.attributes.put("mileage", vehicle.getMileage());
            }
            default -> { }
        }
        return dto;
    }

    public Item toItem(String owner) {
        if (type == null || name == null || name.isBlank() || attributes == null
                || !Double.isFinite(startingPrice) || startingPrice <= 0) {
            throw new IllegalArgumentException("Sản phẩm không hợp lệ.");
        }
        return switch (type) {
            case "ART" -> new Art(id, name, description, startingPrice, owner, text("artist"), integer("yearCreated"), text("medium"));
            case "ELECTRONICS" -> new Electronics(id, name, description, startingPrice, owner, text("brand"), text("model"), integer("warrantyMonths"));
            case "VEHICLE" -> new Vehicle(id, name, description, startingPrice, owner, text("make"), text("modelName"), integer("manufacturingYear"), number("mileage"));
            default -> throw new IllegalArgumentException("Loại sản phẩm không hợp lệ.");
        };
    }

    private String text(String key) {
        Object value = attributes.get(key);
        return value == null ? "" : value.toString();
    }

    private double number(String key) {
        Object value = attributes.get(key);
        if (value instanceof Number n && Double.isFinite(n.doubleValue())) return n.doubleValue();
        throw new IllegalArgumentException("Giá trị không hợp lệ: " + key);
    }

    private int integer(String key) {
        double value = number(key);
        if (value != (int) value) throw new IllegalArgumentException("Cần số nguyên: " + key);
        return (int) value;
    }
}
