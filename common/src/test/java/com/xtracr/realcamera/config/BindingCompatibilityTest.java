package com.xtracr.realcamera.config;

import com.google.gson.Gson;
import com.xtracr.realcamera.config.binding.RenderConfig;
import com.xtracr.realcamera.config.binding.RenderConfig.DisableConfig;
import com.xtracr.realcamera.config.binding.UVRectangle;
import com.xtracr.realcamera.config.codec.CodecDispatcher;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class BindingCompatibilityTest {
    // Independent fixtures for the same target, including a multi-byte priority and negative UV.
    private static final String OLD = "eNpj2s+WlpOZnlHCWZJaXGJVnJ2Zt5bJ7gADgx0DEDcwMNgDaXsHIE4AYiCfF8hm2A+TBCoE8R2AhAOQz8hWnJOaWpbKBTYsOSe/JIOBkQGkAWoSCAAAFUUYNA==";
    private static final String CURRENT = "eNpjOiZYlJqYk5yYm1qUaJWWk5meUcJZklpcYlWcnZlnx8DAYNfAwGAPpO0dgDgBiIF8uwMMDIxsxTmpqWWpXGDVyTn5JRkMjEB1DPuhGkCA1wEkADMFqAvEdwASDkD+WiYAQ8QcjQ==";

    @Test
    void importAndReexportBothFormats() {
        for (String input : List.of(OLD, CURRENT)) {
            BindTarget target = CodecDispatcher.fromCompressedBase64(input).result().orElseThrow();
            checkTarget(target);
            String exported = CodecDispatcher.toCompressedBase64(target).result().orElseThrow();
            checkTarget(CodecDispatcher.fromCompressedBase64(exported).result().orElseThrow());
        }
        assertTrue(CodecDispatcher.fromCompressedBase64("not a target").error().isPresent());
    }

    private void checkTarget(BindTarget target) {
        assertEquals("realcamera:flight", target.id().toString());
        assertEquals(301, target.priority());
        assertEquals("test:skin", target.targetConfig().textureId());
        assertEquals(0.125f, target.targetConfig().forwardU());
        assertEquals(0.75f, target.targetConfig().upwardV());
        assertEquals(0.875f, target.targetConfig().posU());
        assertEquals(-0.5f, target.offsets().x);
        assertEquals(4f, target.offsets().roll);
        assertTrue(target.offsets().bindX && target.offsets().bindZ && target.offsets().bindRotation);
        assertFalse(target.offsets().bindY);
        assertEquals(0.375f, target.renderConfig().disablingDepth);
        var rect = new UVRectangle(0, -1, 0.5f, 0);
        assertEquals(List.of(new DisableConfig("sleeve", "test:cloth", false, List.of(rect))),
                target.renderConfig().disableConfigs());
    }

    @Test
    void negativeVDoesNotOverwriteTheUHalfOfTheCacheKey() {
        var rect = new UVRectangle(0, -1, 0.5f, 0);
        var original = new ArrayList<>(List.of(rect));
        var config = new RenderConfig(0.2f, List.of(new DisableConfig("sleeve", "test:", false, original)));
        var cache = config.disableCache("test:cloth");
        original.clear();
        for (float v : new float[]{-0.25f, -0.0f, 0f, 0.25f}) {
            for (float u : new float[]{0.75f, 0.25f, 0.5f, 0.75f, 0.25f}) {
                assertEquals(rect.contains(u, v), cache.disable(u, v), "UV " + u + ", " + v);
            }
        }
        assertFalse(config.disableCache("other:cloth").disable(0.125f, -0.5f));
    }

    @Test
    void classicExitDelaySurvivesOldAndNewNames() {
        var gson = new Gson();
        var config = gson.fromJson("{\"outTick\":21}", ModConfig.Classic.class);
        assertEquals(21, config.exitTick);
        var json = gson.toJsonTree(config).getAsJsonObject();
        assertFalse(json.has("outTick"));
        assertEquals(21, json.get("exitTick").getAsInt());
        assertEquals(21, gson.fromJson(json, ModConfig.Classic.class).exitTick);
    }
}
