package com.auction.common.config;

import java.io.IOException;
import java.io.InputStreamReader;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;

public final class AppConfig {
    private static final System.Logger LOG = System.getLogger(AppConfig.class.getName());
    private static final String CONFIG_NAME = "config.properties";
    private static final String SQLITE_PREFIX = "jdbc:sqlite:";
    private static final AppConfig INSTANCE = load(applicationDirectory());

    private final Path directory;
    private final Properties defaults;
    private final Properties external;
    private final Map<String, String> environment;

    AppConfig(Path directory, Properties defaults, Properties external, Map<String, String> environment) {
        this.directory = directory;
        this.defaults = defaults;
        this.external = external;
        this.environment = environment;
    }

    public static AppConfig load() {
        return INSTANCE;
    }

    static AppConfig load(Path directory) {
        Path file = directory.resolve(CONFIG_NAME);
        Properties defaults = new Properties();
        Properties external = new Properties();
        try (var input = AppConfig.class.getResourceAsStream("/" + CONFIG_NAME)) {
            if (input != null) {
                defaults.load(new InputStreamReader(input, StandardCharsets.UTF_8));
            }
            if (Files.exists(file)) {
                try (var reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
                    external.load(reader);
                }
            }
        } catch (IOException | IllegalArgumentException e) {
            throw new IllegalStateException("Không đọc được cấu hình: " + file, e);
        }
        return new AppConfig(directory, defaults, external, System.getenv());
    }

    public InetSocketAddress serverAddress() {
        return new InetSocketAddress(property("server.host", "0.0.0.0"), serverPort());
    }

    public int serverPort() {
        return firstPort(8080, environment.get("PORT"), environment.get("SERVER_PORT"),
                property("server.port", ""));
    }

    private static int firstPort(int fallback, String... candidates) {
        for (String candidate : candidates) {
            if (candidate == null || candidate.isBlank()) {
                continue;
            }
            try {
                int port = Integer.parseInt(candidate.strip());
                if (port >= 1 && port <= 65535) {
                    return port;
                }
            } catch (NumberFormatException ignored) {
                // Thử cổng tiếp theo.
            }
            LOG.log(System.Logger.Level.WARNING, "Cổng không hợp lệ: {0}", candidate);
        }
        return fallback;
    }

    public URI clientAddress() {
        Properties source = sourceFor("auction.websocket.url", "server.host", "server.port");
        String url = nonBlank(environment.get("SOCKET_SERVER_URL"),
                source.getProperty("auction.websocket.url"));
        if (url != null) {
            return websocketUri(url);
        }

        String host = nonBlank(source.getProperty("server.host"), "localhost");
        if ("0.0.0.0".equals(host) || "::".equals(host) || "[::]".equals(host)) {
            host = "localhost";
        }
        int port = serverPort();
        boolean render = host.toLowerCase(Locale.ROOT).endsWith(".onrender.com");
        String scheme = render || port == 443 ? "wss" : "ws";
        try {
            return new URI(scheme, null, host, render ? -1 : port, null, null, null);
        } catch (URISyntaxException e) {
            throw new IllegalArgumentException("Tên máy WebSocket không hợp lệ: " + host, e);
        }
    }

    private static URI websocketUri(String url) {
        URI uri;
        try {
            uri = URI.create(url);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("URL WebSocket không hợp lệ: " + url, e);
        }
        String scheme = uri.getScheme();
        boolean validScheme = "ws".equalsIgnoreCase(scheme) || "wss".equalsIgnoreCase(scheme);
        if (validScheme && uri.getHost() != null && uri.getFragment() == null
                && uri.getPort() != 0 && uri.getPort() <= 65535) {
            return uri;
        }
        throw new IllegalArgumentException("URL WebSocket không hợp lệ: " + url);
    }

    public String databaseUrl() {
        String url = nonBlank(property("database.url", ""), SQLITE_PREFIX + "auction.db");
        if (!url.startsWith(SQLITE_PREFIX) || url.length() == SQLITE_PREFIX.length()) {
            throw new IllegalArgumentException(
                    "database.url phải bắt đầu bằng jdbc:sqlite: và có tên database");
        }

        String location = url.substring(SQLITE_PREFIX.length());
        if (location.equals(":memory:") || location.startsWith("file::memory:")) {
            return url;
        }

        int query = location.indexOf('?');
        String name = query < 0 ? location : location.substring(0, query);
        String options = query < 0 ? "" : location.substring(query);

        if (name.startsWith("file:")) {
            URI uri = URI.create(name);
            if (!uri.isOpaque()) {
                return url;
            }
            return SQLITE_PREFIX + directory.resolve(uri.getSchemeSpecificPart()).normalize().toUri() + options;
        }
        return SQLITE_PREFIX + directory.resolve(name).normalize() + options;
    }

    private String property(String key, String fallback) {
        return external.getProperty(key, defaults.getProperty(key, fallback)).strip();
    }
    private Properties sourceFor(String... keys) {
        for (String key : keys) {
            if (external.containsKey(key)) {
                return external;
            }
        }
        return defaults;
    }

    private static String nonBlank(String... values) {
        for (String value : values) {
            if (value != null && !value.isBlank()) {
                return value.strip();
            }
        }
        return null;
    }

    private static Path applicationDirectory() {
        try {
            var source = AppConfig.class.getProtectionDomain().getCodeSource().getLocation();
            Path location = Path.of(source.toURI());
            if (Files.isDirectory(location)) {
                for (Path parent = location; parent != null; parent = parent.getParent()) {
                    if (Files.isRegularFile(parent.resolve("pom.xml"))) {
                        return parent;
                    }
                }
                return location;
            }
            Path directory = location.getParent();
            Path parent = directory.getParent();
            if (parent != null && (directory.endsWith("releases")
                    || directory.endsWith("target") && Files.isRegularFile(parent.resolve("pom.xml")))) {
                return parent;
            }
            return directory;
        } catch (URISyntaxException e) {
            throw new IllegalStateException("Không xác định được thư mục ứng dụng.", e);
        }
    }
}