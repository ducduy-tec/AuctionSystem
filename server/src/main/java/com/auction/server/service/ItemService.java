package com.auction.server.service;

import com.auction.common.model.item.Art;
import com.auction.common.model.item.Electronics;
import com.auction.common.model.item.Item;
import com.auction.common.model.item.Vehicle;
import com.auction.server.pattern.factory.ItemFactory;
import com.auction.server.pattern.factory.ItemFactoryRegistry;
import com.auction.common.protocol.dto.ItemDTO;
import com.auction.server.dao.ItemDao;
import com.auction.server.dao.impl.ItemDaoImpl;

import java.util.HashMap;
import java.util.Objects;
import java.util.UUID;

public class ItemService {
    private final ItemDao itemDao;
    private final ItemFactoryRegistry factories;
    public ItemService() {
        this(new ItemDaoImpl(),  ItemFactoryRegistry.withDefaults());
    }

    ItemService(ItemDao itemDao) { 
        this(itemDao, ItemFactoryRegistry.withDefaults());
    }
    ItemService(ItemDao itemDao, ItemFactoryRegistry factories    ) {
        this.itemDao = Objects.requireNonNull(itemDao, "itemDao");
        this.factories = Objects.requireNonNull(factories, "factori");
    }

    public Item find(String id) {
        return itemDao.findById(id);
    }

    public Item create(String sellerId, String type, String name, String description, long startingPrice) {
        Item item = factories.get(type).create(sellerId, name, description, startingPrice);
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
