package com.tpsbridge.forge;

import net.minecraftforge.common.ForgeConfigSpec;

public class TPSBridgeConfig {

    public static final ForgeConfigSpec SPEC;

    public static final ForgeConfigSpec.ConfigValue<String> serverName;
    public static final ForgeConfigSpec.IntValue sendInterval;
    public static final ForgeConfigSpec.ConfigValue<String> httpHost;
    public static final ForgeConfigSpec.IntValue httpPort;
    public static final ForgeConfigSpec.BooleanValue enablePeriodicTpsLog;

    static {
        ForgeConfigSpec.Builder builder = new ForgeConfigSpec.Builder();

        builder.comment("TPS Bridge Configuration",
                "server-name: 当前子服名称，对应 velocity.toml [servers] 中的 key",
                "http-host: HTTP API 监听的 IP 地址，单机填 127.0.0.1，跨机填 0.0.0.0",
                "http-port: HTTP API 端口，Velocity 端通过 HTTP 轮询获取 TPS");

        builder.push("general");
        serverName = builder
                .comment("子服名称")
                .define("server-name", "main");
        sendInterval = builder
                .comment("TPS 数据更新间隔（tick）")
                .defineInRange("send-interval", 20, 10, 200);
        httpHost = builder
                .comment("HTTP API 监听的 IP 地址")
                .define("http-host", "127.0.0.1");
        httpPort = builder
                .comment("HTTP API 端口，每个子服需要不同端口")
                .defineInRange("http-port", 41050, 1024, 65535);
        enablePeriodicTpsLog = builder
                .comment("是否输出周期性 TPS/MSPT 日志")
                .define("enable-periodic-tps-log", false);
        builder.pop();

        SPEC = builder.build();
    }
}
