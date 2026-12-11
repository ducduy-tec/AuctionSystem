package com.auction.server.websocket;

import com.auction.common.model.Auction;
import com.auction.common.model.BidTransaction;
import com.auction.common.model.user.User;
import com.auction.common.protocol.dto.BidDTO;
import com.auction.server.pattern.observer.AuctionObserver;
import com.auction.server.service.AuctionService.PlacedBid;
import com.auction.server.service.BidService;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.function.Consumer;

final class BidController implements AuctionObserver {
    private final BidService bids;
    private final Consumer<BidDTO> publish;

    BidController(BidService bids, Consumer<BidDTO> publish) {
        this.bids = bids;
        this.publish = publish;
    }

    void place(ClientSession session, String id, JsonObject payload, Consumer<Object> reply) {
        User bidder = session.requireRole("BIDDER");
        JsonElement amount = payload.get("amount");
        if (amount == null || !amount.isJsonPrimitive()
                || !amount.getAsJsonPrimitive().isNumber()) {
            throw new IllegalArgumentException("amount phải là một số.");
        }
        String name = AuctionPayloadMapper.displayName(bidder);
        bids.place(id, bidder.getId(), name, amount.getAsDouble(), placed -> reply.accept(toDto(placed, name)));
    }

    @Override
    public void onBidPlaced(Auction auction, BidTransaction bid) {
        onBidPlaced(auction, new PlacedBid(bid, auction.getEndTime(), false), bid.getBidderId());
    }

    @Override
    public void onBidPlaced(Auction auction, PlacedBid placed, String bidderName) {
        publish.accept(toDto(placed, bidderName));
    }

    private static BidDTO toDto(PlacedBid placed, String name) {
        return AuctionPayloadMapper.toDto(placed.bid(), name, placed.endTime(), placed.extended());
    }
}
