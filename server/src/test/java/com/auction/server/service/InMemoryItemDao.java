package com.auction.server.service;

import com.auction.common.model.item.Item;
import com.auction.server.dao.ItemDao;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

final class InMemoryItemDao implements ItemDao {
    private final Map<String, Item> items = new HashMap<>();

    @Override
    public void insert(Item item) {
        items.put(item.getId(), item);
    }

    @Override
    public Item findById(String id) {
        return items.get(id);
    }

    @Override
    public List<Item> findAll() {
        return List.copyOf(items.values());
    }

    @Override
    public List<Item> findBySellerId(String sellerId) {
        return items.values().stream().filter(item -> sellerId.equals(item.getSellerId())).toList();
    }

    @Override
    public void update(Item item) {
        items.put(item.getId(), item);
    }

    @Override
    public void delete(String id) {
        items.remove(id);
    }
}
