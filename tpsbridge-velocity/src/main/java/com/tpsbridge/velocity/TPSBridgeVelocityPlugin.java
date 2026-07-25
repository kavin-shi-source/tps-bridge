package com.tpsbridge.velocity;

import com.google.gson.Gson;
import com.google.inject.Inject;
import com.velocitypowered.api.event.Subscribe;
import com.velocitypowered.api.event.proxy.ProxyInitializeEvent;
import com.velocitypowered.api.plugin.Dependency;
import com.velocitypowered.api.plugin.Plugin;
import com.velocitypowered.api.plugin.annotation.DataDirectory;
import com.velocitypowered.api.proxy.ProxyServer;
import org.slf4j.Logger;
import org.spongepowered.configurate.ConfigurationNode;
import org.spongepowered.configurate.objectmapping.ConfigSerializable;
import org.spongepowered.configurate.objectmapping.meta.Setting;
import org.spongepowered.configurate.yaml.NodeStyle;
import org.spongepowered.configurate.yaml.YamlConfigurationLoader;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * TPS Bridge - Velocity 端插件
 * 通过 HTTP 轮询各 Forge 子服的 TPS API → MiniPlaceholders → Velocitab
 *
 * 配置文件: plugins/tpsbridge-velocity/servers.yml
 */
@Plugin(
    id = "tpsbridge-velocity",
    name = "TPS Bridge Velocity",
    version = "1.0.0",
    description = "HTTP轮询Forge子服TPS数据",
    authors = {"burgerfarm"},
    dependencies = {@Dependency(id = "miniplaceholders")}
)
public class TPSBridgeVelocityPlugin {
    private final ProxyServer proxyServer;
    private final Logger logger;
    private final Path dataDir;
    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(2)).build();

    private volatile List<ServerEntry> servers = Collections.emptyList();

    private static final Gson GSON = new Gson(); // 用于解析子服返回的 JSON 数据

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

        // 加载显示样式配置
        TPSBridgeExpansion.displayCfg = TPSBridgeDisplayConfig.load(dataDir);
        TPSBridgeExpansion.proxyServer = proxyServer;

        // 构建服务器内部名→显示名映射，供 current_show 使用
        Map<String, String> displayNames = new HashMap<>();
        for (ServerEntry se : servers) {
            if (se.displayName != null && !se.displayName.isEmpty()) {
                displayNames.put(se.name, se.displayName);
            }
        }
        TPSBridgeExpansion.serverDisplayNames = displayNames;

        proxyServer.getScheduler().buildTask(this, this::pollAll)
                .repeat(1, TimeUnit.SECONDS).schedule();

        proxyServer.getScheduler().buildTask(this, () -> {
            TPSBridgeExpansion.register();
        }).schedule();

        logger.info("[TPSBridge] 已启动 (HTTP模式), {} 个服务器配置", servers.size());
    }

    /** 加载 servers.yml，失败时回退到默认配置 */
    void loadConfig() {
        try {
            Files.createDirectories(dataDir);
            Path configFile = dataDir.resolve("servers.yml");
            if (!Files.exists(configFile)) {
                Files.writeString(configFile, defaultServersConfig(), StandardCharsets.UTF_8);
                logger.info("[TPSBridge] 已生成默认配置: {}", configFile);
            }

            YamlConfigurationLoader loader = YamlConfigurationLoader.builder()
                    .path(configFile)
                    .nodeStyle(NodeStyle.BLOCK)
                    .build();
            ConfigurationNode root = loader.load();
            List<ServerEntry> loaded = root.getList(ServerEntry.class, Collections.emptyList());
            if (loaded.isEmpty()) {
                logger.warn("[TPSBridge] servers.yml 为空，请检查配置");
            }
            servers = loaded;
        } catch (Exception e) {
            logger.error("[TPSBridge] 配置文件加载失败，使用空配置（所有占位符将显示离线）", e);
            servers = Collections.emptyList();
        }
    }

    private void pollAll() {
        for (ServerEntry se : servers) {
            poll(se);
        }
    }

    private void poll(ServerEntry se) {
        try {
            // 如果用户未配置 host，则回退到默认的 127.0.0.1
            String host = se.host != null && !se.host.isEmpty() ? se.host : "127.0.0.1";
            HttpRequest req = HttpRequest.newBuilder()
                    .uri(URI.create("http://" + host + ":" + se.port + "/tps"))
                    .timeout(Duration.ofSeconds(1)).GET().build();

            httpClient.sendAsync(req, HttpResponse.BodyHandlers.ofString())
                    .orTimeout(2, TimeUnit.SECONDS)
                    .thenAccept(r -> {
                        if (r.statusCode() == 200) {
                            try {
                                TpsResponse res = GSON.fromJson(r.body(), TpsResponse.class);
                                TPSDataStore.update(se.name, res.tps, res.mspt);
                            } catch (com.google.gson.JsonSyntaxException e) {
                                logger.warn("[TPSBridge] 解析子服 {} 的 TPS 数据失败: {}", se.name, e.getMessage());
                            } catch (Exception e) {
                                // 忽略其他非解析错误
                            }
                        }
                    }).exceptionally(e -> {
                        Throwable cause = (e instanceof java.util.concurrent.CompletionException && e.getCause() != null)
                                ? e.getCause() : e;
                        // 离线/超时类异常静默（每秒轮询，刷屏无意义）
                        if (cause instanceof java.net.ConnectException
                                || cause instanceof java.net.UnknownHostException
                                || cause instanceof java.net.http.HttpTimeoutException) {
                            return null;
                        }
                        // 其他 IO 异常(连接被重置/读取失败等)单行提示,避免刷屏
                        if (cause instanceof java.io.IOException) {
                            logger.warn("[TPSBridge] 轮询 {} IO 异常: {}", se.name, cause.getMessage());
                            return null;
                        }
                        logger.warn("[TPSBridge] 轮询 {} 时发生非预期异常", se.name, cause);
                        return null;
                    });
        } catch (Exception ignored) {}
    }

    @ConfigSerializable
    public static class ServerEntry {
        @Setting
        public String name;
        @Setting
        public String host = "127.0.0.1";
        @Setting
        public int port;
        /** 显示名（可选），用于 current_show 占位符中拼接展示，未配置时回退到 name */
        @Setting("display-name")
        public String displayName;
    }
    
    private static class TpsResponse {
        double tps;
        double mspt;
    }

    private static String defaultServersConfig() {
        return """
                # TPS Bridge Servers
                # by burgerfarm
                #
                # 每个对象对应一个 Forge 子服，需与子服 config/tpsbridge-common.toml 中的设置保持一致
                # name:         对应 Velocity 配置中的服务器内部名（用于匹配 TPS 数据）
                # host:         HTTP 主机地址，跨机部署时请填写对应子服的 IP，单机保持 127.0.0.1
                # port:         HTTP 端口，对应子服中设置的 http-port
                # display-name: 可选，TAB 显示用的友好名称（如"主服"），未配置时回退到 name
                - name: main
                  host: 127.0.0.1
                  port: 41050
                  display-name: 主服
                - name: create
                  host: 127.0.0.1
                  port: 41051
                  display-name: 创造
                - name: limbo
                  host: 127.0.0.1
                  port: 41052
                  display-name: 大厅
                """;
    }
}
