package com.auction.server.service;

import com.auction.common.exception.AuctionClosedException;
import com.auction.common.model.Auction;
import com.auction.common.model.AuctionStatus;
import com.auction.common.model.item.Item;
import com.auction.common.protocol.ErrorCode;
import com.auction.server.dao.impl.AuctionDaoImpl;

import java.time.LocalDateTime;
import java.util.function.Consumer;

public final class AuctionManagementService {
    private final ItemService items;
    private final AuctionDaoImpl auctions;
    private final AuctionService lifecycle;
    private final Consumer<Auction> statusChanged;

    public AuctionManagementService(ItemService items, AuctionDaoImpl auctions, AuctionService lifecycle, Consumer<Auction> statusChanged) {
        this.items = items;
        this.auctions = auctions;
        this.lifecycle = lifecycle;
        this.statusChanged = statusChanged;
    }

    public Auction createAuction(Item item, LocalDateTime start, LocalDateTime end) {
        validateDates(start, end);
        return auctions.createWithItem(item, start, end);
    }

    public Auction createAuction(String itemId, String sellerId, LocalDateTime start, LocalDateTime end) {
        validateDates(start, end);
        items.requireOwnedItem(itemId, sellerId);
        return auctions.createForItem(itemId, sellerId, start, end);
    }

    private static void validateDates(LocalDateTime start, LocalDateTime end) {
        if (!end.isAfter(start) || !end.isAfter(LocalDateTime.now())) {
            throw new IllegalArgumentException("Thời gian kết thúc không hợp lệ.");
        }
    }

    public void deleteAuction(String id) {
        Auction auction = lifecycle.getAuctionById(id);
        auctions.deleteWithItem(auction);
        auction.setStatus(AuctionStatus.CANCELED);
        statusChanged.accept(auction);
    }

    public void pay(String id, String actorId) {
        if (!actorId.equals(lifecycle.getAuctionById(id).getCurrentWinnerId())) {
            throw new RequestException(ErrorCode.UNAUTHORIZED, "Chỉ người thắng mới được thanh toán.");
        }
        try {
            lifecycle.markAsPaid(id);
        } catch (IllegalStateException ex) {
            throw new AuctionClosedException(ex.getMessage());
        }
    }

    public void cancel(String id) {
        if (lifecycle.getAuctionById(id).getStatus() == AuctionStatus.CANCELED) {
            throw new AuctionClosedException("Trạng thái phiên không cho phép thao tác này.");
        }
        try {
            lifecycle.cancelAuction(id);
        } catch (IllegalStateException ex) {
            throw new AuctionClosedException(ex.getMessage());
        }
    }

}
