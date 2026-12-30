package com.xtracr.realcamera.compat;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class TetrahedralProbeSetTest {
    @Test
    void allFacesAreReachableAndThePreviousHitDoesNotExcludeOtherPasses() {
        for (int i = 0; i < 4; i++) {
            var direction = TetrahedralProbeSet.direction(i);
            assertEquals(1, direction.lengthSquared(), 1e-5);
            assertTrue(TetrahedralProbeSet.projection(i).isFinite());
            for (int j = 0; j < i; j++)
                assertEquals(-1.0 / 3, direction.dot(TetrahedralProbeSet.direction(j)), 1e-5);
        }
        assertArrayEquals(new int[]{1, 3, 0, 2}, TetrahedralProbeSet.prioritizedOrder(0b1010));
        assertArrayEquals(new int[]{0, 1, 2, 3}, TetrahedralProbeSet.prioritizedOrder(0x10));
    }
}
