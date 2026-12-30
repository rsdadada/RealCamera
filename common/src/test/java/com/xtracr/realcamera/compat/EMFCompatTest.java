package com.xtracr.realcamera.compat;

import it.unimi.dsi.fastutil.objects.Object2FloatOpenHashMap;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class EMFCompatTest {
    private static void mutate(Map<String, Float> variables) {
        variables.put("var.height", 1.25f);
        variables.put("var.leg", -2.5f);
        try (var ignored = EMFCompat.Snapshot.capture(variables)) {
            variables.remove("var.height");
            variables.put("var.leg", 8.0f);
            variables.put("var.transient", 4.0f);
        }
        assertEquals(Map.of("var.height", 1.25f, "var.leg", -2.5f), variables);
    }

    @Test
    void restoresValuesAndRemovesNewKeysOnBothEmfMapTypes() {
        mutate(new HashMap<>());
        var primitive = new Object2FloatOpenHashMap<String>();
        primitive.defaultReturnValue(-1f);
        mutate(primitive);
        assertEquals(-1f, primitive.getFloat("absent"));
        mutate(new HashMap<>());
    }

    @Test
    void evenAnEmptyMapNeedsProtectionOnTheFirstFrame() {
        mutate(new HashMap<>()); // reuse the same scratch space after a non-empty frame
        var variables = new HashMap<String, Float>();
        try (var ignored = EMFCompat.Snapshot.capture(variables)) {
            variables.put("var.loaded", 1f);
        }
        assertTrue(variables.isEmpty());
        assertDoesNotThrow(() -> EMFCompat.Snapshot.capture(Map.of()).close());
    }

    @Test
    void nestedPreviewRestoresTheOuterFrameBeforeItUnwinds() {
        var variables = new HashMap<String, Float>();
        variables.put("var.frame", 1f);
        try (var shadow = EMFCompat.Snapshot.capture(variables)) {
            variables.put("var.frame", 2f);
            try (var preview = EMFCompat.Snapshot.capture(variables)) {
                variables.clear();
            }
            assertEquals(Map.of("var.frame", 2f), variables);
        }
        assertEquals(Map.of("var.frame", 1f), variables);
    }

    @Test
    void anExceptionDoesNotLeakStateToAnotherEntityOrFrame() {
        var variables = new HashMap<String, Float>();
        var failure = new IllegalStateException("bad pose");
        assertSame(failure, assertThrows(IllegalStateException.class, () -> {
            try (var ignored = EMFCompat.Snapshot.capture(variables)) {
                variables.put("var.loaded", 1f);
                throw failure;
            }
        }));
        assertTrue(variables.isEmpty());
        mutate(new HashMap<>());
    }

    @Test
    void noCameraDoesNotRequireEmf() {
        assertDoesNotThrow(() -> EMFCompat.preserve(null).close());
    }
}
