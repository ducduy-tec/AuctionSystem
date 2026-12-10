package com.auction.client.service;

import com.auction.client.websocket.AuctionWebSocketClient;
import com.auction.common.protocol.dto.BidDTO;

import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

public final class BidService {
    private static final AuctionWebSocketClient SOCKET = AuctionWebSocketClient.shared();

    private BidService() {}

    public static CompletableFuture<BidDTO> placeBid(String id, long amount) {
        return SOCKET.placeBid(id, amount);
    }

    public static Runnable onBid(Consumer<BidDTO> listener) {
        return SOCKET.addBidListener(listener);
    }
}
