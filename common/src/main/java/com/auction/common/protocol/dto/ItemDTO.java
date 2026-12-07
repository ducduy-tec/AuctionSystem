package com.auction.common.protocol.dto;

import java.util.Map;

public class ItemDTO {
    public int id;
    public String type;        // "ELECTRONICS" | "ART" | "VEHICLE"
    public String name;
    public String description;
    public long startingPrice;
    public int sellerId;
    public Map<String, Object> attributes;
}
