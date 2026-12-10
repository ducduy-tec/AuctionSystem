package com.auction.client.service;

import com.auction.client.websocket.AuctionWebSocketClient;
import com.auction.common.model.item.Item;
import com.auction.common.protocol.Action;
import com.auction.common.protocol.dto.AuctionDTO;
import com.auction.common.protocol.dto.ItemDTO;
import com.google.gson.JsonObject;

import java.util.concurrent.CompletableFuture;

public final class ItemService {
    private static final AuctionWebSocketClient SOCKET = AuctionWebSocketClient.shared();

    private ItemService() {}

    public static CompletableFuture<AuctionDTO[]> listMyItems() {
        return SOCKET.request(Action.LIST_MY_ITEMS, new JsonObject(), AuctionDTO[].class);
    }

    public static CompletableFuture<ItemDTO> createItem(Item item) {
        return SOCKET.request(Action.CREATE_ITEM, RequestPayloads.item(item), ItemDTO.class);
    }

    public static CompletableFuture<ItemDTO> updateItem(Item item) {
        return SOCKET.request(Action.UPDATE_ITEM, RequestPayloads.item(item), ItemDTO.class);
    }

    public static CompletableFuture<Void> deleteItem(String id) {
        return SOCKET.request(Action.DELETE_ITEM, RequestPayloads.byId("itemId", id), Void.class);
    }
}
