package com.tpsbridge.velocity;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.kyori.adventure.text.format.TextColor;
import org.spongepowered.configurate.objectmapping.ConfigSerializable;
import org.spongepowered.configurate.objectmapping.meta.Comment;
import org.spongepowered.configurate.objectmapping.meta.Setting;
import org.spongepowered.configurate.yaml.NodeStyle;
import org.spongepowered.configurate.yaml.YamlConfigurationLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.spongepowered.configurate.ConfigurationNode;

/**
 * TAB 显示样式配置 — 从 display-config.yml 加载
 */
@ConfigSerializable
public class TPSBridgeDisplayConfig {

    public static final String FILENAME = "display-config.yml";

    // ===== 基本颜色 =====
    @Comment("服务器名和标签文字的颜色")
    @Setting("colors")
    public ColorsConfig colors = new ColorsConfig();

    // ===== TPS 颜色阶梯 =====
    @Comment("TPS 颜色阶梯：key=下限值, value=颜色。匹配第一个 >= 下限的项")
    @Setting("tps_levels")
    public Map<Double, String> tpsLevels = new LinkedHashMap<>();

    @Comment("低于所有 TPS 阈值时使用的兜底颜色")
    @Setting("tps_default")
    public String tpsDefault = "#FF5555";

    // ===== MSPT 颜色阶梯 =====
    @Comment("MSPT 颜色阶梯：key=上限值, value=颜色。匹配第一个 <= 上限的项")
    @Setting("mspt_levels")
    public Map<Double, String> msptLevels = new LinkedHashMap<>();

    @Comment("高于所有 MSPT 阈值时使用的兜底颜色")
    @Setting("mspt_default")
    public String msptDefault = "#B10202";

    // ===== 排序缓存（加载时一次性计算，避免每次占位符求值重复排序和颜色解析）=====
    public transient List<Map.Entry<Double, TextColor>> tpsLevelsSorted = new ArrayList<>();
    public transient TextColor tpsDefaultColor;
    
    public transient List<Map.Entry<Double, TextColor>> msptLevelsSorted = new ArrayList<>();
    public transient TextColor msptDefaultColor;

    // ===== 子类 =====
    @ConfigSerializable
    public static class ColorsConfig {
        @Comment("服务器名显示颜色（例如主服、创造 等标签文字的颜色）")
        @Setting("server_name")
        public String serverName = "#00C8FF";

        @Comment("渐变起点（tps:）")
        @Setting("label_start")
        public String labelStart = "#00C8FF";

        @Comment("渐变终点（mspt:）")
        @Setting("label_end")
        public String labelEnd = "#5C78FF";

        @Comment("服务器之间的分隔符颜色")
        @Setting("separator")
        public String separator = "#AAAAAA";
        
        // 缓存解析好的 TextColor
        public transient TextColor serverNameColor;
        public transient TextColor labelStartColor;
        public transient TextColor labelEndColor;
        public transient TextColor separatorColor;
        
        // 预先计算好的渐变色缓存
        public transient TextColor tpsLabelColor;
        public transient TextColor msptLabelColor;
    }

    private static final Logger LOGGER = LoggerFactory.getLogger(TPSBridgeDisplayConfig.class);

    /** 创建默认配置 — TPS 3 档 + 默认，MSPT 4 阈值 + 默认 = 5 档 */
    public static TPSBridgeDisplayConfig defaults() {
        TPSBridgeDisplayConfig cfg = new TPSBridgeDisplayConfig();
        cfg.tpsLevels.put(20.0, "#55FF55");
        cfg.tpsLevels.put(15.0, "#FFFF55");
        cfg.tpsLevels.put(10.0, "#FFAA00");
        cfg.tpsDefault = "#FF5555";

        cfg.msptLevels.put(20.0, "#00AA00");   // 深绿（<20ms 流畅）
        cfg.msptLevels.put(35.0, "#55FF55");   // 绿色（20~34ms 良好）
        cfg.msptLevels.put(45.0, "#FFFF55");   // 黄色（35~44ms 轻微）
        cfg.msptLevels.put(55.0, "#FF5555");   // 红色（45~54ms 严重）
        cfg.msptDefault = "#B10202";            // 深红（>=55ms 极度严重）
        cfg.sortLevels();
        return cfg;
    }

    /** 一次性排序两个阶梯缓存，并解析为 TextColor */
    void sortLevels() {
        tpsLevelsSorted = new ArrayList<>();
        List<Map.Entry<Double, String>> tempTps = new ArrayList<>(tpsLevels.entrySet());
        tempTps.sort(Map.Entry.<Double, String>comparingByKey().reversed()); // 降序
        for (Map.Entry<Double, String> e : tempTps) {
            tpsLevelsSorted.add(Map.entry(e.getKey(), parseColor(e.getValue(), "#AAAAAA")));
        }
        tpsDefaultColor = parseColor(tpsDefault, "#AAAAAA");

        msptLevelsSorted = new ArrayList<>();
        List<Map.Entry<Double, String>> tempMspt = new ArrayList<>(msptLevels.entrySet());
        tempMspt.sort(Map.Entry.comparingByKey()); // 升序
        for (Map.Entry<Double, String> e : tempMspt) {
            msptLevelsSorted.add(Map.entry(e.getKey(), parseColor(e.getValue(), "#AAAAAA")));
        }
        msptDefaultColor = parseColor(msptDefault, "#AAAAAA");
        
        // 缓存基本颜色
        if (colors != null) {
            colors.serverNameColor = parseColor(colors.serverName, "#00C8FF");
            colors.labelStartColor = parseColor(colors.labelStart, "#00C8FF");
            colors.labelEndColor = parseColor(colors.labelEnd, "#5C78FF");
            colors.separatorColor = parseColor(colors.separator, "#AAAAAA");
            
            // 提前计算渐变颜色
            colors.tpsLabelColor = lerp(colors.labelStartColor, colors.labelEndColor, 0.0f);
            colors.msptLabelColor = lerp(colors.labelStartColor, colors.labelEndColor, 0.5f);
        }
    }
    
    private TextColor parseColor(String hex, String defaultHex) {
        try {
            return TextColor.fromHexString(hex);
        } catch (IllegalArgumentException | NullPointerException e) {
            return TextColor.fromHexString(defaultHex);
        }
    }
    
    private TextColor lerp(TextColor a, TextColor b, float t) {
        if (a == null || b == null) return TextColor.fromHexString("#AAAAAA");
        int r = (int)(a.red()   + (b.red()   - a.red())   * t);
        int g = (int)(a.green() + (b.green() - a.green()) * t);
        int bl = (int)(a.blue() + (b.blue()  - a.blue())  * t);
        return TextColor.color(r, g, bl);
    }

    // ─── 加载逻辑 ─────────────────────────────────────────────────

    /** 从文件加载，失败则返回默认 */
    public static TPSBridgeDisplayConfig load(Path configDir) {
        Path file = configDir.resolve(FILENAME);
        YamlConfigurationLoader loader = YamlConfigurationLoader.builder()
                .path(file)
                .nodeStyle(NodeStyle.BLOCK)
                .build();
        
        TPSBridgeDisplayConfig cfg;
        try {
            if (!Files.exists(file)) {
                Files.writeString(file, defaultDisplayConfig(), StandardCharsets.UTF_8);
            }

            ConfigurationNode root = loader.load();
            cfg = root.get(TPSBridgeDisplayConfig.class);
            if (cfg == null) cfg = defaults();
            
            // 补齐空值
            if (cfg.colors == null) cfg.colors = new ColorsConfig();
            if (cfg.colors.serverName == null) cfg.colors.serverName = "#00C8FF";
            if (cfg.colors.labelStart == null) cfg.colors.labelStart = "#00C8FF";
            if (cfg.colors.labelEnd == null) cfg.colors.labelEnd = "#5C78FF";
            if (cfg.colors.separator == null) cfg.colors.separator = "#AAAAAA";
            if (cfg.tpsLevels == null || cfg.tpsLevels.isEmpty())
                cfg.tpsLevels = defaults().tpsLevels;
            if (cfg.tpsDefault == null) cfg.tpsDefault = "#FF5555";
            if (cfg.msptLevels == null || cfg.msptLevels.isEmpty())
                cfg.msptLevels = defaults().msptLevels;
            if (cfg.msptDefault == null) cfg.msptDefault = "#B10202";

            cfg.sortLevels();
        } catch (Exception e) {
            LOGGER.warn("[TPSBridge] display-config.yml 加载失败，使用默认配置", e);
            return defaults();
        }
        return cfg;
    }

    private static String defaultDisplayConfig() {
        return """
                # TPS Bridge Display
                # by burgerfarm
                #
                # 此文件控制 TAB 列表中 TPS 与 MSPT 的颜色显示
                # 所有颜色都支持 16 进制颜色代码，例如 #FF5555
                # TPS 越高越好，MSPT 越低越好，会按照梯级自动变色
                # 服务器名和标签文字的颜色
                colors:
                  # 服务器名显示颜色（例如主服、创造 等标签文字的颜色）
                  server_name: '#00C8FF'
                  # 渐变起点（tps:）
                  label_start: '#00C8FF'
                  # 渐变终点（mspt:）
                  label_end: '#5C78FF'
                  # 服务器之间的分隔符颜色
                  separator: '#AAAAAA'
                # TPS 颜色阶梯：key=下限值, value=颜色。匹配第一个 >= 下限的项
                tps_levels:
                  20.0: '#55FF55'
                  15.0: '#FFFF55'
                  10.0: '#FFAA00'
                # 低于所有 TPS 阈值时使用的兜底颜色
                tps_default: '#FF5555'
                # MSPT 颜色阶梯：key=上限值, value=颜色。匹配第一个 <= 上限的项
                mspt_levels:
                  20.0: '#00AA00'
                  35.0: '#55FF55'
                  45.0: '#FFFF55'
                  55.0: '#FF5555'
                # 高于所有 MSPT 阈值时使用的兜底颜色
                mspt_default: '#B10202'
                """;
    }
}
