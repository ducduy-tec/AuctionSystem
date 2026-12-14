package com.auction.server.service;

import com.auction.common.model.item.Art;
import com.auction.common.model.item.Electronics;
import com.auction.common.model.item.Item;
import com.auction.common.model.item.Vehicle;
import com.auction.common.protocol.dto.ItemDTO;
import com.auction.server.dao.ItemDao;
import com.auction.server.dao.impl.ItemDaoImpl;

import java.util.HashMap;
import java.util.Objects;
import java.util.UUID;

public class ItemService {
    private final ItemDao itemDao;

    public ItemService() {
        this(new ItemDaoImpl());
    }

    ItemService(ItemDao itemDao) {
        this.itemDao = Objects.requireNonNull(itemDao, "itemDao");
    }

    public Item find(String id) {
        return itemDao.findById(id);
    }

    public Item create(String sellerId, String type, String name, String description, long startingPrice) {
        if (name == null || name.isBlank() || startingPrice <= 0) {
            throw new IllegalArgumentException("Tên sản phẩm và giá khởi điểm không hợp lệ");
        }
        String id = UUID.randomUUID().toString();
        String category = (type == null || type.isBlank()) ? "ELECTRONICS" : type.toUpperCase();
        Item item = switch (category) {
            case "ART" -> new Art();
            case "VEHICLE" -> new Vehicle();
            default -> new Electronics();
        };
        item.setId(id);
        item.setTitle(name);
        item.setDescription(description != null ? description : "");
        item.setStartingPrice(startingPrice);
        item.setSellerId(sellerId);

        itemDao.insert(item);
        return item;
    }

    public static ItemDTO describe(Item item) {
        ItemDTO dto = new ItemDTO();
        dto.id = item.getId();
        dto.type = item.getCategory();
        dto.name = item.getTitle();
        dto.description = item.getDescription();
        dto.startingPrice = (long) item.getStartingPrice();
        dto.sellerId = item.getSellerId();
        dto.attributes = new HashMap<>();
        return dto;
    }
}
