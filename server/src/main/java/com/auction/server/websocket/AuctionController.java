package com.auction.server.websocket;

import com.auction.common.model.Auction;
import com.auction.common.protocol.dto.AuctionDTO;
import com.auction.common.protocol.dto.ItemDTO;
import com.auction.server.service.AuctionService;
import com.auction.server.service.AuctionManagementService;
import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;

import static com.auction.server.websocket.RequestPayload.*;

final class AuctionController {
    private final AuctionManagementService management;
    private final AuctionService auctions;
    private final AuctionPayloadMapper mapper;
    private final Gson gson;

    AuctionController(AuctionManagementService management, AuctionService auctions, AuctionPayloadMapper mapper, Gson gson) {
        this.management = management;
        this.auctions = auctions;
        this.mapper = mapper;
        this.gson = gson;
    }

    List<AuctionDTO> list() {
        return auctions.getAllAuctions().stream().map(a -> mapper.currentSnapshot(a.getId())).filter(Objects::nonNull).toList();
    }

    AuctionDTO get(String id) {
        return mapper.toDto(auctions.getAuctionById(id));
    }

    AuctionDTO subscribe(ClientSession session, String id) {
        AuctionDTO snapshot = get(id);
        snapshot.history = mapper.history(id);
        session.subscriptions.add(id);
        return snapshot;
    }

    JsonObject unsubscribe(ClientSession session, String id) {
        session.subscriptions.remove(id);
        return new JsonObject();
    }

    AuctionDTO create(ClientSession session, JsonElement payload) {
        String sellerId = session.requireRole("SELLER").getId();
        JsonObject data = requireObject(payload);
        LocalDateTime start = timestamp(data, "startTime");
        LocalDateTime end = timestamp(data, "endTime");
        Auction auction;
        if (data.has("itemId")) {
            if (data.has("item")) throw new IllegalArgumentException("Chỉ chọn một trong item và itemId.");
            auction = management.createAuction(requireId(data, "itemId"), sellerId, start, end);
        } else {
            ItemDTO dto = gson.fromJson(requireObject(data.get("item")), ItemDTO.class);
            auction = management.createAuction(dto.toItem(sellerId), start, end);
        }
        return mapper.toDto(auction);
    }

    JsonObject cancel(ClientSession session, String id) {
        session.requireRole("ADMIN");
        management.cancel(id);
        return new JsonObject();
    }

    JsonObject delete(ClientSession session, String id) {
        session.requireRole("ADMIN");
        management.deleteAuction(id);
        return new JsonObject();
    }

    JsonObject pay(ClientSession session, String id) {
        management.pay(id, session.requireRole("BIDDER").getId());
        return new JsonObject();
    }
}
