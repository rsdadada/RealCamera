package com.xtracr.realcamera.api;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class RenderHookTest {
    @Test
    void computeAndEditorNotifyIndependentlyAndExposeTheCurrentState() {
        var events = new ArrayList<String>();
        RealCameraAPI.registerRenderInComputeHook(active -> {
            assertEquals(active, RealCameraAPI.isRenderInCompute());
            events.add("compute " + active);
        });
        RealCameraAPI.registerRenderInScreenHook(active -> {
            assertEquals(active, RealCameraAPI.isRenderInScreen());
            events.add("editor " + active);
        });
        RealCameraAPI.setRenderInScreen(true);
        try {
            RealCameraAPI.setRenderInCompute(true);
            RealCameraAPI.setRenderInCompute(false);
            assertTrue(RealCameraAPI.isRenderInScreen());
        } finally {
            RealCameraAPI.setRenderInScreen(false);
        }
        assertFalse(RealCameraAPI.isRenderInCompute());
        assertFalse(RealCameraAPI.isRenderInScreen());
        assertEquals(List.of("editor true", "compute true", "compute false", "editor false"), events);
    }
}
