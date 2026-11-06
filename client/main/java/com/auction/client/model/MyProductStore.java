package com.auction.client.model;

import com.auction.common.model.item.Item;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public final class MyProductStore {
    private static final List<Item> ITEMS = new ArrayList<>();

    private MyProductStore() {
    }

    public static List<Item> items() {
        return Collections.unmodifiableList(ITEMS);
    }

    public static void add(Item item) {
        ITEMS.add(item);
    }
}
