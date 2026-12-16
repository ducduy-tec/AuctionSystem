package com.auction.server.pattern.factory;

import com.auction.common.model.item.Item;
import java.util.UUID;
public abstract class ItemFactory {
    public abstract String type();
    protected abstract Item newItem();

    public final Item create(String sellerId, String name, String description, double startingPrice) {
        if (name == null || name.isBlank() || startingPrice <= 0) {
            throw new IllegalArgumentException("Tên sản phẩm và giá khởi điểm không hợp lệ");
        }
        Item item = newItem();
        item.setId(UUID.randomUUID().toString());
        item.setTitle(name);
        item.setDescription(description != null ? description : "");
        item.setStartingPrice(startingPrice);
        item.setSellerId(sellerId);
        return item;
    }
}