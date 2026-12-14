package com.auction.server.controller;

import com.auction.common.model.user.User;
import com.auction.common.protocol.Action;
import com.auction.common.protocol.dto.AuctionDTO;
import com.auction.common.protocol.dto.BidDTO;
import com.auction.server.pattern.observer.AuctionSubject;
import com.auction.server.service.AuctionReadService.BidResult;
import com.auction.server.service.AuctionReadService;
import com.auction.server.service.AutoBidService;
import com.google.gson.JsonObject;

import java.util.function.Consumer;

import static com.auction.server.controller.RequestData.*;

public class BidController {
    private final AutoBidService bids;
    private final AuctionReadService views;
    private final AuctionSubject events;

    public BidController(AutoBidService bids, AuctionReadService views, AuctionSubject events) {
        this.bids = bids;
        this.views = views;
        this.events = events;
    }

    public void place(Action action, User user, JsonObject payload, Consumer<JsonObject> reply) {
        String id = getString(payload, "auctionId");
        JsonObject response = new JsonObject();
        BidResult result;
        if (action == Action.PLACE_BID) {
            result = bids.placeBidAndResolve(id, user.getId(), getLong(payload, "amount", 0), views::prepareBidResult);
            response.add("bid", gson.toJsonTree(result.bids().getFirst()));
        } else if (payload.has("enabled") && !payload.get("enabled").getAsBoolean()) {
            bids.disableAutoBid(id, user.getId());
            reply.accept(response);
            return;
        } else {
            long max = getLong(payload, "maxBid", 0);
            long increment = getLong(payload, "increment", 0);
            result = bids.enableAutoBid(id, user.getId(), max, increment, views::prepareBidResult);
            response.add("autoBid", gson.toJsonTree(new AutoBidService.Settings(max, increment)));
        }
        response.add("auction", gson.toJsonTree(result.auction()));
        try {
            reply.accept(response);
        } finally {
            for (BidDTO bid : result.bids()) {
                events.notifyBidPlaced(result.auction(), bid);
            }
        }
    }

    public JsonObject history(String id) {
        JsonObject result = new JsonObject();
        result.add("bids", gson.toJsonTree(views.history(id)));
        return result;
    }

    public static JsonObject eventData(AuctionDTO auction, BidDTO bid) {
        JsonObject data = new JsonObject();
        data.addProperty("auctionId", auction.id);
        data.add("bid", gson.toJsonTree(bid));
        data.addProperty("newPrice", bid.amount);
        data.addProperty("leaderId", bid.bidderId);
        data.addProperty("leaderName", bid.bidderName);
        data.addProperty("endTime", auction.endTime);
        return data;
    }
}
