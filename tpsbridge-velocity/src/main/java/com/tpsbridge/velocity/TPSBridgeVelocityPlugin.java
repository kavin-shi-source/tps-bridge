package com.tpsbridge.velocity;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import com.google.inject.Inject;
import com.velocitypowered.api.event.Subscribe;
import com.velocitypowered.api.event.proxy.ProxyInitializeEvent;
import com.velocitypowered.api.plugin.Dependency;
import com.velocitypowered.api.plugin.Plugin;
import com.velocitypowered.api.plugin.annotation.DataDirectory;
import com.velocitypowered.api.proxy.ProxyServer;
import org.slf4j.Logger;

import java.lang.reflect.Type;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * TPS Bridge - Velocity 端插件
 * 通过 HTTP 轮询各 Forge 子服的 TPS API → MiniPlaceholders → Velocitab
 *
 * 配置文件: plugins/tpsbridge-velocity/servers.json
 */
@Plugin(
    id = "tpsbridge-velocity",
    name = "TPS Bridge Velocity",
    version = "1.0.0",
    description = "HTTP轮询Forge子服TPS数据",
    authors = {"burgerfarm"},
    dependencies = {@Dependency(id = "miniplaceholders", optional = true)}
)
public class TPSBridgeVelocityPlugin {

    private final ProxyServer proxyServer;
    private final Logger logger;
    private final Path dataDir;
    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(2)).build();

    private volatile List<ServerEntry> servers = Collections.emptyList();

    private static final Gson GSON = new Gson();
    private static final Type LIST_TYPE = new TypeToken<List<ServerEntry>>() {}.getType();

    @Inject
    public TPSBridgeVelocityPlugin(ProxyServer proxyServer, Logger logger,
                                   @DataDirectory Path dataDirectory) {
        this.proxyServer = proxyServer;
        this.logger = logger;
        this.dataDir = dataDirectory;
    }

    @Subscribe
    public void onProxyInitialize(ProxyInitializeEvent event) {
        loadConfig();

        proxyServer.getScheduler().buildTask(this, this::pollAll)
                .repeat(1, TimeUnit.SECONDS).schedule();

        proxyServer.getScheduler().buildTask(this, () -> {
            TPSBridgeExpansion.register();
        }).schedule();

        logger.info("[TPSBridge] 已启动 (HTTP模式), {} 个服务器配置", servers.size());
    }

    private void loadConfig() {
        try {
            Files.createDirectories(dataDir);
            Path configFile = dataDir.resolve("servers.json");
            if (!Files.exists(configFile)) {
                String defaults = "[{\"name\":\"main\",\"port\":41050}," +
                        "{\"name\":\"create\",\"port\":41051}," +
                        "{\"name\":\"limbo\",\"port\":41052}]";
                Files.writeString(configFile, defaults);
                logger.info("[TPSBridge] 已生成默认配置: {}", configFile);
            }
            String json = Files.readString(configFile);
            servers = GSON.fromJson(json, LIST_TYPE);
        } catch (Exception e) {
            logger.error("[TPSBridge] 配置文件加载失败", e);
        }
    }

    private void pollAll() {
        for (ServerEntry se : servers) {
            poll(se);
        }
    }

    private void poll(ServerEntry se) {
        try {
            HttpRequest req = HttpRequest.newBuilder()
                    .uri(URI.create("http://127.0.0.1:" + se.port + "/tps"))
                    .timeout(Duration.ofSeconds(1)).GET().build();

            httpClient.sendAsync(req, HttpResponse.BodyHandlers.ofString())
                    .orTimeout(2, TimeUnit.SECONDS)
                    .thenAccept(r -> {
                        if (r.statusCode() == 200) {
                            try {
                                Map<?, ?> m = GSON.fromJson(r.body(), Map.class);
                                double tps = ((Number) m.get("tps")).doubleValue();
                                double mspt = ((Number) m.get("mspt")).doubleValue();
                                TPSDataStore.update(se.name, tps, mspt);
                            } catch (Exception ignored) {}
                        }
                    }).exceptionally(e -> null);
        } catch (Exception ignored) {}
    }

    public static class ServerEntry {
        public String name;
        public int port;
    }
}
