package io.github.y15173334444.create_schematic_compute.client.renderer;

import org.junit.jupiter.api.Test;

import static io.github.y15173334444.create_schematic_compute.client.renderer.RadarBlockEntityRenderer.*;
import static org.junit.jupiter.api.Assertions.*;

class RadarScanPreviewTest {
    @Test
    void scanUsesCubeWithExclusiveUpperEdges() {
        assertEquals(SCAN_ELIGIBLE_COLOR, scanSampleColor(-3, 2, 2, 3, 0));
        assertEquals(SCAN_OUTSIDE_COLOR, scanSampleColor(2, 2, 3, 3, 0));
        assertEquals(SCAN_OUTSIDE_COLOR, scanSampleColor(-3.01f, 0, 0, 3, 10));
    }

    @Test
    void lockUsesEuclideanMinimumAndIncludesEquality() {
        assertEquals(SCAN_ELIGIBLE_COLOR, scanSampleColor(0, 0, 0, 6, 0));
        assertEquals(SCAN_ELIGIBLE_COLOR, scanSampleColor(3, 4, 0, 6, 5));
        assertEquals(SCAN_TOO_NEAR_COLOR, scanSampleColor(3, 4, 0, 6, 5.1f));
    }

    @Test
    void distantBoundaryDoesNotChangeSampleClassification() {
        assertFalse(isScanLockRadiusOffscreen(16, 64));
        assertTrue(isScanLockRadiusOffscreen(16, 64.1f));
        assertFalse(isScanLockRadiusOffscreen(64, 128));
        assertTrue(isScanLockRadiusOffscreen(64, Float.MAX_VALUE));
        assertEquals(SCAN_TOO_NEAR_COLOR, scanSampleColor(20, 20, 20, 64, Float.MAX_VALUE));
    }
}
