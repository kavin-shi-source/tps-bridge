package com.tpsbridge.forge;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TPSBridgePeriodicLogTest {

    @Test
    void periodicTpsLogIsDisabledByDefault() {
        assertFalse(TPSBridgeConfig.enablePeriodicTpsLog.getDefault());
    }

    @Test
    void periodicTpsLogOnlyEmitsWhenEnabledAndIntervalReached() {
        assertFalse(TPSBridgeMod.shouldLogPeriodicTps(false, 60));
        assertFalse(TPSBridgeMod.shouldLogPeriodicTps(true, 59));
        assertTrue(TPSBridgeMod.shouldLogPeriodicTps(true, 60));
    }
}
