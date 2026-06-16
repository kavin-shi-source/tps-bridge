package com.tpsbridge.velocity;

import io.github.miniplaceholders.api.Expansion;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.minimessage.tag.Tag;
import org.slf4j.Logger;

/**
 * MiniPlaceholders 扩展 — show 占位符带颜色和状态样式
 *
 *   <tpsbridge_show:服务器名:标签>
 *     在线 → 标签 | tps: 20.0 mspt: 1.5   (颜色随数值变化)
 *     离线 → 标签(删除线)
 */
public class TPSBridgeExpansion {

    private static final Logger LOGGER = org.slf4j.LoggerFactory.getLogger(TPSBridgeExpansion.class);

    // 颜色常量
    private static final TextColor SERVER_NAME_COLOR = TextColor.fromHexString("#00C8FF");
    private static final TextColor LABEL_START = TextColor.fromHexString("#5C78FF");
    private static final TextColor LABEL_END   = TextColor.fromHexString("#00C8FF");
    private static final TextColor GREEN  = TextColor.fromHexString("#55FF55");
    private static final TextColor YELLOW = TextColor.fromHexString("#FFFF55");
    private static final TextColor GOLD   = TextColor.fromHexString("#FFAA00");
    private static final TextColor RED    = TextColor.fromHexString("#FF5555");
    private static final TextColor WHITE  = TextColor.fromHexString("#FFFFFF");
    private static final TextColor GRAY   = TextColor.fromHexString("#AAAAAA");

    public static boolean register() {
        try {
            Expansion.builder("tpsbridge")
                .author("burgerfarm").version("1.0.0")

                // tps:<服务器> — 裸数值
                .globalPlaceholder("tps", (q, ctx) -> {
                    String s = q.hasNext() ? q.pop().value() : "main";
                    return TPSDataStore.get(s)
                        .map(d -> Tag.selfClosingInserting(
                                Component.text(String.format("%.1f", d.tps), tpsColor(d.tps))))
                        .orElse(Tag.selfClosingInserting(Component.text("--")));
                })

                // mspt:<服务器> — 裸数值
                .globalPlaceholder("mspt", (q, ctx) -> {
                    String s = q.hasNext() ? q.pop().value() : "main";
                    return TPSDataStore.get(s)
                        .map(d -> Tag.selfClosingInserting(
                                Component.text(String.format("%.1f", d.mspt), msptColor(d.mspt))))
                        .orElse(Tag.selfClosingInserting(Component.text("--")));
                })

                // show:<服务器>:<标签> — 完整一行，带颜色
                .globalPlaceholder("show", (q, ctx) -> {
                    String name = q.hasNext() ? q.pop().value() : "main";
                    String label = q.hasNext() ? q.pop().value() : name;
                    return TPSDataStore.get(name)
                        .map(d -> Tag.selfClosingInserting(
                                buildOnlineLine(label, d.tps, d.mspt)))
                        .orElse(Tag.selfClosingInserting(
                                buildOfflineLine(label)));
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

    // === 颜色逻辑 ===

    private static TextColor tpsColor(double tps) {
        if (tps >= 20) return GREEN;
        if (tps >= 15) return YELLOW;
        if (tps >= 10) return GOLD;
        return RED;
    }

    private static TextColor msptColor(double mspt) {
        if (mspt <= 50) return GREEN;
        if (mspt <= 100) return YELLOW;
        return RED;
    }

    // === 构建组件 ===

    /** 在线时：主服 | tps: 20.0 mspt: 1.5（带颜色） */
    private static Component buildOnlineLine(String label, double tps, double mspt) {
        Component labelComp = Component.text(label, SERVER_NAME_COLOR);
        Component sep = Component.text(" | ", GRAY);

        Component tpsLabel = Component.text("tps: ")
                .color(lerp(LABEL_START, LABEL_END, 0.0f));
        Component tpsVal  = Component.text(String.format("%.1f", tps), tpsColor(tps));

        Component msptLabel = Component.text(" mspt: ")
                .color(lerp(LABEL_START, LABEL_END, 0.5f));
        Component msptVal  = Component.text(String.format("%.1f", mspt), msptColor(mspt));

        return Component.empty()
            .append(labelComp)
            .append(sep)
            .append(tpsLabel).append(tpsVal)
            .append(msptLabel).append(msptVal);
    }

    /** 离线时：~~标签~~ */
    private static Component buildOfflineLine(String label) {
        return Component.text(label, SERVER_NAME_COLOR, TextDecoration.STRIKETHROUGH);
    }

    /** 颜色线性插值（用于渐变标签） */
    private static TextColor lerp(TextColor a, TextColor b, float t) {
        int r = (int)(a.red()   + (b.red()   - a.red())   * t);
        int g = (int)(a.green() + (b.green() - a.green()) * t);
        int bl = (int)(a.blue() + (b.blue()  - a.blue())  * t);
        return TextColor.color(r, g, bl);
    }

    private static Tag styled(Component c) {
        return Tag.selfClosingInserting(c);
    }
}
