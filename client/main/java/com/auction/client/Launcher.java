package com.auction.client;

import com.auction.client.websocket.AuctionWebSocketClient;
import com.auction.server.websocket.AuctionWebSocketServer;

import java.net.BindException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

public class Launcher {
    private static final System.Logger LOGGER = System.getLogger(Launcher.class.getName());

    public static void main(String[] args) throws InterruptedException, ExecutionException, TimeoutException {
        AuctionWebSocketServer localServer = startLocalServer(AuctionWebSocketClient.shared());
        try {
            MainApp.main(args);
        } finally {
            if (localServer != null) {
                localServer.stop(1000);
            }
        }
    }

    private static AuctionWebSocketServer startLocalServer(AuctionWebSocketClient client)
            throws InterruptedException, ExecutionException, TimeoutException {
        URI address = client.getAddress();
        if (!AuctionWebSocketClient.DEFAULT_ADDRESS.equals(address)) {
            return null;
        }

        AuctionWebSocketServer server = new AuctionWebSocketServer(
                new InetSocketAddress(address.getHost(), address.getPort()));
        boolean started = false;
        server.start();
        try {
            server.awaitStartup();
            started = true;
            return server;
        } catch (ExecutionException e) {
            if (!(e.getCause() instanceof BindException)) {
                throw e;
            }
            try {
                client.ping().get(6, TimeUnit.SECONDS);
                LOGGER.log(System.Logger.Level.INFO, "Đang dùng máy chủ đấu giá tại {0}", address);
                return null;
            } catch (ExecutionException | TimeoutException pingError) {
                client.disconnect();
                throw new IllegalStateException("Cổng " + address.getPort()
                        + " đang được sử dụng và không phản hồi yêu cầu PING của ứng dụng.", pingError);
            }
        } finally {
            if (!started) {
                server.stop(1000);
            }
        }
    }
}
