package com.auction.server.network;

import com.auction.server.pattern.singleton.DatabaseConnection;

import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

public class ServerMain {
    public static void main(String[] args) {
        int port = 8080;
        DatabaseConnection.getInstance();

        AuctionWebSocketServer server = new AuctionWebSocketServer(port);
        server.start();

        ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor();
        scheduler.scheduleAtFixedRate(server::checkAndBroadcastExpiredAuctions, 1, 1, TimeUnit.SECONDS);

        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            try {
                scheduler.shutdown();
                server.stop(1000);
            } catch (InterruptedException ignored) {
            }
        }));
    }
}
