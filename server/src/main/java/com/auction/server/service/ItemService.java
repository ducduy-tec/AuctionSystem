package com.auction.server.service;

import com.auction.common.model.Auction;
import com.auction.common.model.item.Item;
import com.auction.common.protocol.ErrorCode;
import com.auction.server.dao.impl.AuctionDaoImpl;
import com.auction.server.dao.impl.ItemDaoImpl;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class ItemService {
    private final ItemDaoImpl items;
    private final AuctionDaoImpl auctions;

    public ItemService(ItemDaoImpl items, AuctionDaoImpl auctions) {
        this.items = items;
        this.auctions = auctions;
    }

    public void createItem(Item item) {
        items.insert(item);
    }

    public void updateItem(Item item) {
        requireOwnedItem(item.getId(), item.getSellerId());
        requireUnlisted(items.updateUnlisted(item));
    }

    public void deleteItem(String itemId, String sellerId) {
        requireOwnedItem(itemId, sellerId);
        requireUnlisted(items.deleteUnlisted(itemId, sellerId));
    }

    public record Listing(Item item, String auctionId) {}

    public List<Listing> sellerListings(String sellerId) {
        Map<String, String> byItem = new HashMap<>();
        for (Auction auction : auctions.findAll()) {
            if (sellerId.equals(auction.getSellerId())) byItem.putIfAbsent(auction.getItemId(), auction.getId());
        }
        return items.findBySellerId(sellerId).stream().map(item -> new Listing(item, byItem.get(item.getId()))).toList();
    }

    void requireOwnedItem(String id, String sellerId) {
        Item item = items.findById(id);
        if (item == null) throw new RequestException(ErrorCode.NOT_FOUND, "Không tìm thấy sản phẩm.");
        if (!sellerId.equals(item.getSellerId())) {
            throw new RequestException(ErrorCode.UNAUTHORIZED, "Sản phẩm thuộc người bán khác.");
        }
    }

    private static void requireUnlisted(boolean changed) {
        if (!changed) throw new IllegalArgumentException("Chỉ được sửa hoặc xóa sản phẩm chưa gắn với phiên đấu giá.");
    }
}
