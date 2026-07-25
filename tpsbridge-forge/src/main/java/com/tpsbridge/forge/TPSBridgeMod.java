package com.tpsbridge.forge;

import com.mojang.logging.LogUtils;
import com.sun.net.httpserver.HttpServer;
import net.minecraft.server.MinecraftServer;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.config.ModConfig;
import org.slf4j.Logger;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;

/**
 * TPS Bridge - Forge 端模组
 * 启动本地 HTTP API，Velocity 端通过轮询获取 TPS/MSPT
 */
@Mod(TPSBridgeMod.MOD_ID)
public class TPSBridgeMod {

    public static final String MOD_ID = "tpsbridge";
    private static final Logger LOGGER = LogUtils.getLogger();

    private MinecraftServer server;
    private HttpServer httpServer;
    private volatile double currentMSPT = 0;
    private int tickCounter = 0;
    private int sendInterval;
    private int logCounter = 0;

    public TPSBridgeMod() {
        ModLoadingContext.get().registerConfig(ModConfig.Type.COMMON, TPSBridgeConfig.SPEC);
        MinecraftForge.EVENT_BUS.register(this);
    }

    @SubscribeEvent
    public void onServerStarted(ServerStartedEvent event) {
        this.server = event.getServer();
        this.sendInterval = TPSBridgeConfig.sendInterval.get();

        // 启动 HTTP API
        try {
            String host = TPSBridgeConfig.httpHost.get();
            int port = TPSBridgeConfig.httpPort.get();
            httpServer = HttpServer.create(new InetSocketAddress(host, port), 0);
            httpServer.createContext("/tps", exchange -> {
                try {
                    double mspt = currentMSPT;
                    double tps = Math.min(20.0, 1000.0 / Math.max(mspt, 0.001));
                    String json = String.format("{\"tps\":%.1f,\"mspt\":%.1f}", tps, mspt);
                    byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
                    exchange.getResponseHeaders().set("Content-Type", "application/json");
                    exchange.sendResponseHeaders(200, bytes.length);
                    try (var os = exchange.getResponseBody()) {
                        os.write(bytes);
                    }
                } catch (java.io.IOException e) {
                    // 客户端(Velocity)提前关闭连接(轮询收尾RST/防火墙介入),功能正常,单行输出避免刷屏
                    LOGGER.warn("[TPSBridge] HTTP 客户端断开: {}", e.getMessage());
                } catch (Exception e) {
                    LOGGER.warn("[TPSBridge] HTTP 处理异常", e);
                } finally {
                    exchange.close();
                }
            });
            httpServer.setExecutor(null); // 使用默认 executor（handler 极快，无需线程池）
            httpServer.start();
            LOGGER.info("[TPSBridge] HTTP API 已启动: http://{}:{}/tps", host, port);
        } catch (Exception e) {
            LOGGER.error("[TPSBridge] HTTP API 启动失败", e);
        }
    }

    @SubscribeEvent
    public void onServerStopping(ServerStoppingEvent event) {
        if (httpServer != null) {
            httpServer.stop(0);
        }
        this.server = null;
    }

    @SubscribeEvent
    public void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        if (server == null) return;

        // 每次 tick 更新 MSPT
        currentMSPT = server.getAverageTickTime();

        // 动态配置
        int currentInterval = TPSBridgeConfig.sendInterval.get();
        if (currentInterval != sendInterval) sendInterval = currentInterval;

        tickCounter++;
        if (tickCounter % sendInterval != 0) return;

        // 每60次输出一次日志（无人在线时也累加，保持周期独立于玩家存在与否）
        logCounter++;
        if (!shouldLogPeriodicTps(TPSBridgeConfig.enablePeriodicTpsLog.get(), logCounter)) return;
        if (server.getPlayerCount() == 0) return;

        double tps = Math.min(20.0, 1000.0 / Math.max(currentMSPT, 0.001));
        LOGGER.info("[TPSBridge] TPS={} MSPT={}ms",
                String.format("%.1f", tps), String.format("%.1f", currentMSPT));
    }

    static boolean shouldLogPeriodicTps(boolean enabled, int logCounter) {
        return enabled && logCounter % 60 == 0;
    }
}
