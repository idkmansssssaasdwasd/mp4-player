package dev.customdisc;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Tiny built-in HTTP server that serves base.zip and per-track packs. */
final class PackServer {
    private static final Pattern TRACK = Pattern.compile("^/t/([0-9a-f]{16})\\.zip$");

    private final CustomDiscPlugin plugin;
    private final Path basePack;
    private HttpServer server;
    private ExecutorService exec;

    PackServer(CustomDiscPlugin plugin, Path basePack) {
        this.plugin = plugin;
        this.basePack = basePack;
    }

    void start() throws IOException {
        Settings s = plugin.settings();
        server = HttpServer.create(new InetSocketAddress(s.packBindAddress(), s.packPort()), 32);
        server.createContext("/", this::handle);
        exec = Executors.newFixedThreadPool(4, r -> {
            Thread t = new Thread(r, "CustomDisc-http");
            t.setDaemon(true);
            return t;
        });
        server.setExecutor(exec);
        server.start();
    }

    void stop() {
        if (server != null) server.stop(0);
        if (exec != null) exec.shutdownNow();
    }

    private void handle(HttpExchange ex) throws IOException {
        try {
            String method = ex.getRequestMethod();
            if (!method.equals("GET") && !method.equals("HEAD")) {
                ex.sendResponseHeaders(405, -1);
                return;
            }
            Path file = resolve(ex.getRequestURI().getPath());
            if (file == null || !Files.isRegularFile(file)) {
                ex.sendResponseHeaders(404, -1);
                return;
            }
            long size = Files.size(file);
            ex.getResponseHeaders().set("Content-Type", "application/zip");
            ex.getResponseHeaders().set("Cache-Control", "public, max-age=3600");
            if (method.equals("HEAD")) {
                ex.getResponseHeaders().set("Content-Length", Long.toString(size));
                ex.sendResponseHeaders(200, -1);
                return;
            }
            ex.sendResponseHeaders(200, size);
            try (OutputStream os = ex.getResponseBody()) {
                Files.copy(file, os);
            }
        } finally {
            ex.close();
        }
    }

    private Path resolve(String path) {
        if (path.equals("/base.zip")) return basePack;
        Matcher m = TRACK.matcher(path);
        return m.matches() ? plugin.store().packPath(m.group(1)) : null;
    }
}
