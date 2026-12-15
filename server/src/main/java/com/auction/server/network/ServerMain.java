package com.auction.server.network;

import com.auction.common.config.AppConfig;
import com.auction.server.pattern.singleton.DatabaseConnection;
import com.auction.server.dao.impl.UserDaoImpl;
import com.auction.server.service.AccountService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

public class ServerMain {
    public static void main(String[] args) {
        var address = AppConfig.load().serverAddress();
        DatabaseConnection.getInstance();
        seedAdmin();
        AuctionWebSocketServer server = new AuctionWebSocketServer(address);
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
    private static void seedAdmin() {
        if (new UserDaoImpl().findByUsername("admin") == null) {
        new AccountService().register("admin", "admin", "ADMIN", "Admin", "admin@auction.local");
        }
    }
}
