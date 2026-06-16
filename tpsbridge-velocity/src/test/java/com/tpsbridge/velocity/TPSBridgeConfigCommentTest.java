package com.tpsbridge.velocity;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.slf4j.LoggerFactory;

import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertTrue;

class TPSBridgeConfigCommentTest {

    @TempDir
    Path tempDir;

    @Test
    void displayConfigIncludesHeaderAndFieldComments() throws Exception {
        TPSBridgeDisplayConfig.load(tempDir);

        String content = Files.readString(tempDir.resolve(TPSBridgeDisplayConfig.FILENAME));
        assertTrue(content.contains("TPS Bridge Display"), content);
        assertTrue(content.contains("服务器名和标签文字的颜色"), content);
    }

    @Test
    void serversConfigIncludesHeaderComment() throws Exception {
        TPSBridgeVelocityPlugin plugin =
                new TPSBridgeVelocityPlugin(null, LoggerFactory.getLogger("test"), tempDir);
        Method loadConfig = TPSBridgeVelocityPlugin.class.getDeclaredMethod("loadConfig");
        loadConfig.setAccessible(true);
        loadConfig.invoke(plugin);

        String content = Files.readString(tempDir.resolve("servers.yml"));
        assertTrue(content.contains("TPS Bridge Servers"), content);
    }
}
