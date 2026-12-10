package com.auction.client.util;

import com.auction.client.websocket.AuctionWebSocketClient;
import javafx.application.Platform;

import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

public final class FxRequests {
    private FxRequests() {}

    public static <T> void display(CompletableFuture<T> request, Consumer<T> success, Consumer<String> failure) {
        request.whenCompleteAsync((result, error) -> {
            if (error == null) success.accept(result);
            else failure.accept(AuctionWebSocketClient.describeError(error));
        }, Platform::runLater);
    }
}
