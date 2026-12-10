package com.auction.client;

import com.auction.client.websocket.AuctionWebSocketClient;
import com.auction.common.config.AppConfig;
import com.auction.server.websocket.AuctionWebSocketServer;

import java.net.BindException;
import java.net.InetSocketAddress;
import java.net.NetworkInterface;
import java.net.SocketException;
import java.net.URI;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

public class Launcher {
    private static final System.Logger LOGGER = System.getLogger(Launcher.class.getName());

    public static void main(String[] args) throws InterruptedException, ExecutionException, TimeoutException, SocketException {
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
            throws InterruptedException, ExecutionException, TimeoutException, SocketException {
        URI address = client.getAddress();
        if (!AuctionWebSocketClient.DEFAULT_ADDRESS.equals(address)) {
            return null;
        }

        InetSocketAddress bind = new InetSocketAddress(AppConfig.serverHost(), AppConfig.serverPort());
        if (bind.isUnresolved() || (!bind.getAddress().isAnyLocalAddress() && !bind.getAddress().isLoopbackAddress()
                && NetworkInterface.getByInetAddress(bind.getAddress()) == null)) {
            return null;
        }
        AuctionWebSocketServer server = new AuctionWebSocketServer(bind);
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
