package com.auction.common.config;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.NetworkInterface;
import java.net.SocketException;
import java.net.URI;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Enumeration;
import java.util.Locale;
import java.util.Properties;

public final class AppConfig {
    private static final String FILE_NAME = "config.properties";
    private static final Path CONFIG_FILE = locateConfig();
    private static final Properties VALUES = load();
    private static final String SERVER_HOST = resolveServerHost();

    private AppConfig() {}

    private static Path locateConfig() {
        try {
            Path code = Path.of(AppConfig.class.getProtectionDomain().getCodeSource().getLocation().toURI());
            return locateConfig(Path.of("").toAbsolutePath(), code);
        } catch (URISyntaxException e) {
            throw new IllegalStateException("Không thể xác định thư mục ứng dụng.", e);
        }
    }

    static Path locateConfig(Path workingDirectory, Path code) {
        Path local = workingDirectory.resolve(FILE_NAME);
        if (Files.isRegularFile(local)) return local;

        boolean packaged = Files.isRegularFile(code);
        Path directory = packaged ? code.getParent() : code;
        Path adjacent = directory.resolve(FILE_NAME);
        // target/classes contains Maven's copy. Prefer the editable project configuration.
        if (packaged && Files.isRegularFile(adjacent)) return adjacent;
        Path buildDir = packaged ? directory : directory.getParent();
        Path project = buildDir == null ? null : buildDir.getParent();
        if (project != null && Files.isRegularFile(project.resolve("pom.xml"))
                && Files.isRegularFile(project.resolve(FILE_NAME))) {
            return project.resolve(FILE_NAME);
        }
        return packaged ? adjacent : local;
    }

    private static Properties load() {
        Properties values = new Properties();
        try (InputStream defaults = AppConfig.class.getResourceAsStream("/" + FILE_NAME)) {
            if (defaults == null) throw new IllegalStateException("Thiếu tài nguyên " + FILE_NAME);
            values.load(new InputStreamReader(defaults, StandardCharsets.UTF_8));
            if (Files.exists(CONFIG_FILE)) {
                try (Reader reader = Files.newBufferedReader(CONFIG_FILE, StandardCharsets.UTF_8)) {
                    values.load(reader);
                }
            }
            return values;
        } catch (IOException e) {
            throw new IllegalStateException("Không thể đọc " + FILE_NAME, e);
        }
    }

    private static String required(String key) {
        String value = VALUES.getProperty(key, "").strip();
        if (value.isEmpty()) throw new IllegalArgumentException("Thiếu " + key + " trong " + FILE_NAME);
        return value;
    }

    public static String databaseUrl() {
        return resolveDatabaseUrl(required("database.url"), CONFIG_FILE.getParent());
    }

    static String resolveDatabaseUrl(String url, Path directory) {
        String prefix = "jdbc:sqlite:";
        if (!url.startsWith(prefix)) return url;
        String location = url.substring(prefix.length());
        int query = location.indexOf('?');
        String filename = query < 0 ? location : location.substring(0, query);
        if (filename.isEmpty() || filename.startsWith(":") || filename.startsWith("file:")) return url;
        Path path = Path.of(filename);
        if (path.isAbsolute()) return url;
        return prefix + directory.resolve(path).normalize() + location.substring(filename.length());
    }

    public static String serverHost() {
        return SERVER_HOST;
    }

    private static String resolveServerHost() {
        String configured = required("server.host");
        if (!"auto".equalsIgnoreCase(configured)) return configured;

        try {
            Enumeration<NetworkInterface> networks = NetworkInterface.getNetworkInterfaces();
            while (networks.hasMoreElements()) {
                NetworkInterface network = networks.nextElement();
                if (!isWifi(network) || !network.isUp() || network.isLoopback() || network.isVirtual()) continue;
                Enumeration<InetAddress> addresses = network.getInetAddresses();
                while (addresses.hasMoreElements()) {
                    InetAddress address = addresses.nextElement();
                    if (address instanceof Inet4Address && !address.isLinkLocalAddress()
                            && !address.isLoopbackAddress() && !address.isAnyLocalAddress()) {
                        return address.getHostAddress();
                    }
                }
            }
        } catch (SocketException e) {
            System.getLogger(AppConfig.class.getName()).log(System.Logger.Level.WARNING,
                    "Không thể đọc danh sách card mạng, dùng địa chỉ loopback.", e);
        }
        return InetAddress.getLoopbackAddress().getHostAddress();
    }

    private static boolean isWifi(NetworkInterface network) {
        String name = network.getName().toLowerCase(Locale.ROOT);
        String displayName = network.getDisplayName();
        String label = (name + " " + (displayName == null ? "" : displayName)).toLowerCase(Locale.ROOT);
        if (label.contains("virtual") || label.contains("wi-fi direct")) return false;
        return name.startsWith("wl") || label.contains("wi-fi") || label.contains("wifi")
                || label.contains("wireless") || label.contains("802.11") || label.contains("airport");
    }

    public static int serverPort() {
        try {
            int port = Integer.parseInt(required("server.port"));
            if (port >= 1 && port <= 65535) return port;
        } catch (NumberFormatException ignored) {
            // Báo cùng một lỗi cho giá trị sai kiểu hoặc ngoài phạm vi.
        }
        throw new IllegalArgumentException("server.port trong " + FILE_NAME + " phải là số từ 1 đến 65535.");
    }

    public static URI defaultWebSocketAddress() {
        InetSocketAddress bind = new InetSocketAddress(serverHost(), serverPort());
        String host = bind.getHostString();
        if (bind.getAddress() != null && bind.getAddress().isAnyLocalAddress()) host = "localhost";
        try {
            return new URI("ws", null, host, bind.getPort(), null, null, null);
        } catch (URISyntaxException e) {
            throw new IllegalArgumentException("server.host không hợp lệ trong " + FILE_NAME, e);
        }
    }

    public static URI websocketAddress() {
        String url = System.getProperty("auction.websocket.url", VALUES.getProperty("auction.websocket.url"));
        if (url == null) return defaultWebSocketAddress();
        URI address = URI.create(url.strip());
        if (address.getHost() == null || !("ws".equalsIgnoreCase(address.getScheme())
                || "wss".equalsIgnoreCase(address.getScheme())) || address.getPort() > 65535 || address.getPort() == 0) {
            throw new IllegalArgumentException("auction.websocket.url phải là địa chỉ ws:// hoặc wss:// hợp lệ.");
        }
        return address;
    }
}
