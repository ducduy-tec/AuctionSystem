package com.auction.server.websocket;

import com.auction.common.model.item.Item;
import com.auction.common.protocol.dto.AuctionDTO;
import com.auction.common.protocol.dto.ItemDTO;
import com.auction.server.service.ItemService;
import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.List;
import java.util.Objects;

import static com.auction.server.websocket.RequestPayload.requireId;
import static com.auction.server.websocket.RequestPayload.requireObject;

final class ItemController {
    private final ItemService catalog;
    private final AuctionPayloadMapper mapper;
    private final Gson gson;

    ItemController(ItemService catalog, AuctionPayloadMapper mapper, Gson gson) {
        this.catalog = catalog;
        this.mapper = mapper;
        this.gson = gson;
    }

    ItemDTO save(ClientSession session, JsonElement payload, boolean update) {
        String sellerId = session.requireRole("SELLER").getId();
        JsonObject data = requireObject(requireObject(payload).get("item"));
        Item item = gson.fromJson(data, ItemDTO.class).toItem(sellerId);
        if (update) {
            requireId(data, "id");
            catalog.updateItem(item);
        } else {
            catalog.createItem(item);
        }
        return ItemDTO.fromItem(item);
    }

    JsonObject delete(ClientSession session, JsonElement data) {
        String sellerId = session.requireRole("SELLER").getId();
        catalog.deleteItem(requireId(requireObject(data), "itemId"), sellerId);
        return new JsonObject();
    }

    List<AuctionDTO> list(ClientSession session) {
        String sellerId = session.requireRole("SELLER").getId();
        return catalog.sellerListings(sellerId).stream().map(listing -> {
            if (listing.auctionId() != null) return mapper.currentSnapshot(listing.auctionId());
            AuctionDTO draft = new AuctionDTO();
            draft.item = ItemDTO.fromItem(listing.item());
            return draft;
        }).filter(Objects::nonNull).toList();
    }
}
