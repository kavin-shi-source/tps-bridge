package com.tpsbridge.velocity;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.Optional;

/**
 * 线程安全的 TPS 数据存储器
 * 缓存来自各子服的最新 TPS/MSPT 数据
 */
public class TPSDataStore {

    /** 每个服务器的最新 TPS 数据 */
    private static final Map<String, TPSData> serverData = new ConcurrentHashMap<>();

    /** 数据保活时间（毫秒），超过此时间数据视为过期 */
    private static final long TTL_MS = 10_000; // 10秒

    /**
     * 更新某个服务器的 TPS 数据
     */
    public static void update(String serverName, double tps, double mspt) {
        serverData.put(serverName, new TPSData(tps, mspt, System.currentTimeMillis()));
    }

    /**
     * 获取某个服务器的 TPS 数据
     */
    public static Optional<TPSData> get(String serverName) {
        TPSData data = serverData.get(serverName);
        if (data == null) return Optional.empty();
        if (data.isExpired(TTL_MS)) {
            serverData.remove(serverName);
            return Optional.empty();
        }
        return Optional.of(data);
    }

    /**
     * 获取所有已知服务器名称
     */
    public static Iterable<String> getServerNames() {
        serverData.entrySet().removeIf(e -> e.getValue().isExpired(TTL_MS));
        return serverData.keySet();
    }

    /**
     * TPS 数据记录
     */
    public static class TPSData {
        public final double tps;
        public final double mspt;
        public final long timestamp;

        TPSData(double tps, double mspt, long timestamp) {
            this.tps = tps;
            this.mspt = mspt;
            this.timestamp = timestamp;
        }

        boolean isExpired(long ttl) {
            return System.currentTimeMillis() - timestamp > ttl;
        }
    }
}
