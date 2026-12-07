package com.auction.common.protocol.dto;

import java.util.Map;

public class ItemDTO {
    public String id;
    public String type;        // "ELECTRONICS" | "ART" | "VEHICLE"
    public String name;
    public String description;
    public double startingPrice;
    public String sellerId;
    public Map<String, Object> attributes;
}
