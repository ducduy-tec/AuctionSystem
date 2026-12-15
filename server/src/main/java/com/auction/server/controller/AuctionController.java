package com.auction.server.controller;

import com.auction.common.model.Auction;
import com.auction.common.model.AuctionStatus;
import com.auction.common.model.item.Item;
import com.auction.common.model.user.User;
import com.auction.common.protocol.ErrorCode;
import com.auction.common.protocol.dto.AuctionDTO;
import com.auction.server.concurrency.AuctionLockManager;
import com.auction.server.service.AuctionReadService;
import com.auction.server.service.AuctionService;
import com.auction.server.service.AutoBidService;
import com.auction.server.service.ItemService;
import com.google.gson.JsonObject;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;

import static com.auction.server.controller.RequestData.*;

public class AuctionController {
    private final AuctionService auctionService = new AuctionService();
    private final ItemService items = new ItemService();
    private final AuctionReadService views;
    private final AutoBidService bids;

    public AuctionController(AuctionReadService views, AutoBidService bids) {
        this.views = views;
        this.bids = bids;
    }

    public JsonObject list(JsonObject payload) {
        String statusFilter = getString(payload, "status");
        String keyword = getString(payload, "keyword");

        List<Auction> auctions = auctionService.getAllAuctions();
        List<AuctionDTO> result = new ArrayList<>();

        for (Auction a : auctions) {
            if (statusFilter != null && !statusFilter.isBlank()
                    && !a.getStatus().name().equalsIgnoreCase(statusFilter)) {
                continue;
            }
            AuctionDTO dto = views.describe(a);
            if (keyword != null && !keyword.isBlank()) {
                String kw = keyword.toLowerCase();
                String itemName = (dto.item != null && dto.item.name != null) ? dto.item.name.toLowerCase() : "";
                if (!itemName.contains(kw)) {
                    continue;
                }
            }
            result.add(dto);
        }

        JsonObject data = new JsonObject();
        data.add("auctions", gson.toJsonTree(result));
        return data;
    }

    public JsonObject get(String id, User user) {
        JsonObject result = new JsonObject();
        result.add("auction", gson.toJsonTree(views.describe(auctionService.getAuctionById(id))));
        result.add("recentBids", gson.toJsonTree(views.history(id)));
        if (user != null) {
            var settings = bids.getSettings(id, user.getId());
            if (settings != null) result.add("autoBid", gson.toJsonTree(settings));
        }
        return result;
    }

    public JsonObject create(User currentUser, JsonObject payload) {
        String itemId = getString(payload, "itemId");
        long stepPrice = getLong(payload, "stepPrice", 10000L);
        long startMillis = getLong(payload, "startTime", System.currentTimeMillis());
        long endMillis = getLong(payload, "endTime", startMillis + 3600_000L);

        Item item = items.find(itemId);
        if (item == null) {
            throw new RequestFailure(ErrorCode.NOT_FOUND, "Không tìm thấy sản phẩm");
        }

        LocalDateTime startTime = fromEpochMillis(startMillis);
        LocalDateTime endTime = fromEpochMillis(endMillis);

        Auction auction = auctionService.createAuction(
                itemId, currentUser.getId(), item.getStartingPrice(), stepPrice, startTime, endTime
        );

        JsonObject data = new JsonObject();
        data.add("auction", gson.toJsonTree(views.describe(auction)));
        return data;
    }

    public JsonObject cancel(String id, User user) {
        Auction auction = auctionService.getAuctionById(id);
        if (!"ADMIN".equalsIgnoreCase(user.getRole()) && !user.getId().equals(auction.getSellerId())) {
            throw new RequestFailure(ErrorCode.FORBIDDEN, "Bạn không có quyền hủy phiên đấu giá này");
        }
        auctionService.cancelAuction(id);
        JsonObject event = new JsonObject();
        event.addProperty("auctionId", id);
        event.addProperty("status", "CANCELED");
        return event;
    }

    public boolean pay(String id, User user) {
        Auction auction = auctionService.getAuctionById(id);
        if (!user.getId().equals(auction.getCurrentWinnerId())) {
            throw new RequestFailure(ErrorCode.FORBIDDEN, "Chỉ người thắng phiên mới có thể thanh toán");
        }
        if (auction.getStatus() == AuctionStatus.PAID) return false;
        if (auctionService.paymentExpired(auction, LocalDateTime.now())) {
            throw new IllegalStateException("Đã hết thời hạn thanh toán");
        }
        auctionService.markAsPaid(id);
        return true;
    }

    public void expire(BiConsumer<String, JsonObject> notify, java.util.function.Consumer<String> canceled) {
        try {
            auctionService.startDueAuctions();
            List<Auction> running = auctionService.getRunningAuctions();
            LocalDateTime now = LocalDateTime.now();
            for (Auction a : running) {
                if (a.getEndTime() == null || now.isBefore(a.getEndTime())) continue;
                var lock = AuctionLockManager.lockFor(a.getId());
                lock.lock();
                try {
                    Auction fresh = auctionService.getAuctionById(a.getId());
                    if (fresh.getStatus() == AuctionStatus.RUNNING && !now.isBefore(fresh.getEndTime())) {
                        AuctionDTO view = views.describe(fresh);
                        auctionService.endAuction(fresh.getId());
                        JsonObject event = new JsonObject();
                        event.addProperty("auctionId", view.id);
                        event.addProperty("winnerId", view.leaderId);
                        event.addProperty("winnerName", view.leaderName);
                        event.addProperty("finalPrice", view.currentPrice);
                        notify.accept(view.id, event);
                    }
                } finally {
                    lock.unlock();
                }
            }
            for (Auction auction : auctionService.getFinishedAuctions()) {
                if (!auctionService.paymentExpired(auction, now)) continue;
                String id = auction.getId();
                var lock = AuctionLockManager.lockFor(id);
                lock.lock();
                try {
                    if (auctionService.cancelIfUnpaid(id, now)) canceled.accept(id);
                } finally {
                    lock.unlock();
                }
            }
        } catch (Exception e) {
            System.err.println("Error checking expired auctions: " + e.getMessage());
        }
    }

    private LocalDateTime fromEpochMillis(long millis) {
        return Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).toLocalDateTime();
    }
    public void delete(String id, User user) {
        Auction auction = auctionService.getAuctionById(id);
        boolean seller = "SELLER".equalsIgnoreCase(user.getRole());
        if (!"ADMIN".equalsIgnoreCase(user.getRole())
                && !(seller && user.getId().equals(auction.getSellerId()))) {
            throw new RequestFailure(ErrorCode.FORBIDDEN, "Bạn không có quyền xóa sản phẩm này.");
        }
        auctionService.deleteAuction(auction, seller);
    }
}
