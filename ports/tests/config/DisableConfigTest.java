package com.xtracr.realcamera.config;

import com.xtracr.realcamera.renderer.state.VertexData;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DisableConfigTest {
    @Test
    void editingTheSourceListCannotInvalidateCachedResults() {
        var rules = new ArrayList<UVRectangle>();
        var empty = new DisableConfig("none", "test", false, rules);
        rules.add(new UVRectangle(0, 0, 1, 1));
        var filled = new DisableConfig("all", "test", false, rules);
        var vertex = VertexData.mutable();
        vertex.u = vertex.v = 0.25f;
        assertFalse(empty.disable(vertex));
        assertTrue(filled.disable(vertex));
        rules.clear();
        vertex.u = 0.5f;
        assertTrue(filled.disable(vertex));
    }

    @Test
    void negativeVDoesNotOverwriteTheUHalfOfTheCacheKey() {
        var rectangle = new UVRectangle(0, -1, 0.5f, 0);
        var rule = new DisableConfig("sleeve", "test", false, List.of(rectangle));
        var vertex = VertexData.mutable();
        for (float v : new float[]{-0.25f, -0.0f, 0f, 0.25f}) {
            for (float u : new float[]{0.75f, 0.25f, 0.5f, 0.75f, 0.25f}) {
                vertex.u = u;
                vertex.v = v;
                assertEquals(rectangle.contains(u, v), rule.disable(vertex), "UV " + u + ", " + v);
            }
        }
    }
}
