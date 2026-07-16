package com.tpsbridge.velocity;

import com.velocitypowered.api.proxy.Player;
import com.velocitypowered.api.proxy.ProxyServer;
import io.github.miniplaceholders.api.Expansion;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.minimessage.tag.Tag;
import org.slf4j.Logger;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * MiniPlaceholders 扩展 — show 占位符带颜色和状态样式
 *
 *   <tpsbridge_show:服务器名:标签>
 *     在线 → 标签 | tps: 20.0 mspt: 1.5   (颜色随数值变化)
 *     离线 → 标签(删除线)
 *
 *   <tpsbridge_current_show:标签>
 *     自动取玩家所在服务器名，其他同上
 *
 *   颜色和阈值由 display-config.yml 控制
 */
public class TPSBridgeExpansion {

    private static final Logger LOGGER = org.slf4j.LoggerFactory.getLogger(TPSBridgeExpansion.class);

    /** 运行时配置（由 VelocityPlugin 注入） */
    static volatile TPSBridgeDisplayConfig displayCfg = TPSBridgeDisplayConfig.defaults();
    static volatile ProxyServer proxyServer;
    /** 服务器内部名 → 显示名映射（由 VelocityPlugin 注入，未配置时为空 Map） */
    static volatile Map<String, String> serverDisplayNames = Collections.emptyMap();

    public static boolean register() {
        try {
            Expansion.builder("tpsbridge")
                .author("burgerfarm").version("1.0.0")

                .globalPlaceholder("tps", (q, ctx) -> {
                    String s = q.hasNext() ? q.pop().value() : "main";
                    return TPSDataStore.get(s)
                        .map(d -> Tag.selfClosingInserting(
                                Component.text(String.format("%.1f", d.tps),
                                        colorHigherBetter(d.tps, displayCfg.tpsLevelsSorted, displayCfg.tpsDefaultColor))))
                        .orElse(Tag.selfClosingInserting(Component.text("--")));
                })

                .globalPlaceholder("mspt", (q, ctx) -> {
                    String s = q.hasNext() ? q.pop().value() : "main";
                    return TPSDataStore.get(s)
                        .map(d -> Tag.selfClosingInserting(
                                Component.text(String.format("%.1f", d.mspt),
                                        colorLowerBetter(d.mspt, displayCfg.msptLevelsSorted, displayCfg.msptDefaultColor))))
                        .orElse(Tag.selfClosingInserting(Component.text("--")));
                })

                .globalPlaceholder("show", (q, ctx) -> {
                    String name = q.hasNext() ? q.pop().value() : "main";
                    String label = q.hasNext() ? q.pop().value() : name;
                    return TPSDataStore.get(name)
                        .map(d -> Tag.selfClosingInserting(
                                buildOnlineLine(label, d.tps, d.mspt)))
                        .orElse(Tag.selfClosingInserting(
                                buildOfflineLine(label)));
                })

                // current_show:<标签> — 自动取玩家所在服
                // 显示格式："<标签>:<显示名> | tps: X mspt: Y"
                // 显示名优先取 servers.yml 的 display-name，未配置时回退到内部名
                .audiencePlaceholder("current_show", (aud, q, ctx) -> {
                    String label = q.hasNext() ? q.pop().value() : "当前所在";
                    String serverName = resolveServerName(aud);
                    if (serverName == null) {
                        return Tag.selfClosingInserting(buildOfflineLine(label));
                    }
                    String displayName = serverDisplayNames.getOrDefault(serverName, serverName);
                    String fullLabel = label + ":" + displayName;
                    return TPSDataStore.get(serverName)
                        .map(d -> Tag.selfClosingInserting(
                                buildOnlineLine(fullLabel, d.tps, d.mspt)))
                        .orElse(Tag.selfClosingInserting(
                                buildOfflineLine(fullLabel)));
                })

                .build().register();

            LOGGER.info("[TPSBridge] MiniPlaceholders 扩展已注册");
            return true;

        } catch (NoClassDefFoundError e) {
            LOGGER.info("[TPSBridge] MiniPlaceholders 未安装");
            return false;
        } catch (Exception e) {
            LOGGER.warn("[TPSBridge] 扩展注册失败: {}", e.getMessage());
            return false;
        }
    }

    // === 颜色查找 ===

    /** 根据层级阈值查找颜色（越高越好，如 TPS）— 使用已排序缓存 */
    private static TextColor colorHigherBetter(double value, List<Map.Entry<Double, TextColor>> sorted, TextColor defaultColor) {
        for (Map.Entry<Double, TextColor> e : sorted) {
            if (value >= e.getKey()) {
                return e.getValue();
            }
        }
        return defaultColor;
    }

    /** 根据层级阈值查找颜色（越低越好，如 MSPT）— 使用已排序缓存 */
    private static TextColor colorLowerBetter(double value, List<Map.Entry<Double, TextColor>> sorted, TextColor defaultColor) {
        for (Map.Entry<Double, TextColor> e : sorted) {
            if (value <= e.getKey()) {
                return e.getValue();
            }
        }
        return defaultColor;
    }

    // === 构建组件 ===

    /** 从 Audience 解析当前所在服务器名 */
    private static String resolveServerName(net.kyori.adventure.audience.Audience aud) {
        if (proxyServer == null || !(aud instanceof Player)) return null;
        return ((Player) aud).getCurrentServer()
                .map(c -> c.getServerInfo().getName())
                .orElse(null);
    }

    private static Component buildOnlineLine(String label, double tps, double mspt) {
        TPSBridgeDisplayConfig.ColorsConfig c = displayCfg.colors;

        Component labelComp = Component.text(label, c.serverNameColor);
        Component sep = Component.text(" | ", c.separatorColor);

        Component tpsLabel = Component.text("tps: ").color(c.tpsLabelColor);
        Component tpsVal  = Component.text(String.format("%.1f", tps),
                colorHigherBetter(tps, displayCfg.tpsLevelsSorted, displayCfg.tpsDefaultColor));

        Component msptLabel = Component.text(" mspt: ").color(c.msptLabelColor);
        Component msptVal  = Component.text(String.format("%.1f", mspt),
                colorLowerBetter(mspt, displayCfg.msptLevelsSorted, displayCfg.msptDefaultColor));

        return Component.empty()
            .append(labelComp)
            .append(sep)
            .append(tpsLabel).append(tpsVal)
            .append(msptLabel).append(msptVal);
    }

    private static Component buildOfflineLine(String label) {
        return Component.text(label, displayCfg.colors.serverNameColor, TextDecoration.STRIKETHROUGH);
    }
}
