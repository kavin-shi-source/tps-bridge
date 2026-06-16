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
import io.leangen.geantyref.TypeToken;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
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
            Path configFile = dataDir.resolve("servers.yml");
            YamlConfigurationLoader loader = YamlConfigurationLoader.builder()
                    .path(configFile)
                    .nodeStyle(NodeStyle.BLOCK)
                    .build();

            ConfigurationNode root;
            if (!Files.exists(configFile)) {
                root = loader.createNode();
                
                if (root instanceof org.spongepowered.configurate.CommentedConfigurationNode) {
                    org.spongepowered.configurate.CommentedConfigurationNode cNode = (org.spongepowered.configurate.CommentedConfigurationNode) root;
                    cNode.comment("┏━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━┓\n" +
                                 "┃      TPS Bridge Servers      ┃\n" +
                                 "┃         by burgerfarm        ┃\n" +
                                 "┣━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━┛\n" +
                                 "┣╸ 每个对象对应一个 Forge 子服，需与子服 config/tpsbridge-common.toml 中的设置保持一致\n" +
                                 "┣╸ name: 对应 Velocitab 占位符中的名字，例如 main=主服\n" +
                                 "┣╸ host: HTTP 主机地址 — 跨机部署时请填写对应子服的 IP，单机保持 127.0.0.1\n" +
                                 "┗╸ port: HTTP 端口 — 子服中设置的 http-port");
                }
                
                // 构建默认列表
                List<ServerEntry> defaultServers = new ArrayList<>();
                ServerEntry main = new ServerEntry();
                main.name = "main";
                main.host = "127.0.0.1";
                main.port = 41050;
                defaultServers.add(main);
                
                ServerEntry create = new ServerEntry();
                create.name = "create";
                create.host = "127.0.0.1";
                create.port = 41051;
                defaultServers.add(create);
                
                ServerEntry limbo = new ServerEntry();
                limbo.name = "limbo";
                limbo.host = "127.0.0.1";
                limbo.port = 41052;
                defaultServers.add(limbo);

                // 保存默认配置
                root.set(new TypeToken<List<ServerEntry>>() {}, defaultServers);
                loader.save(root);
                logger.info("[TPSBridge] 已生成默认配置: {}", configFile);
            } else {
                root = loader.load();
            }

            servers = root.getList(ServerEntry.class, Collections.emptyList());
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
                    }).exceptionally(e -> null);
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
    }
    
    private static class TpsResponse {
        double tps;
        double mspt;
    }
}
