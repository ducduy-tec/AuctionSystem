package com.auction.client.service;

import com.auction.common.model.item.Item;
import com.auction.common.protocol.dto.ItemDTO;
import com.google.gson.Gson;
import com.google.gson.JsonObject;

final class RequestPayloads {
    private static final Gson GSON = new Gson();

    private RequestPayloads() {}

    static JsonObject item(Item item) {
        JsonObject payload = new JsonObject();
        payload.add("item", GSON.toJsonTree(ItemDTO.fromItem(item)));
        return payload;
    }

    static JsonObject byId(String field, String id) {
        JsonObject payload = new JsonObject();
        payload.addProperty(field, id);
        return payload;
    }
}
