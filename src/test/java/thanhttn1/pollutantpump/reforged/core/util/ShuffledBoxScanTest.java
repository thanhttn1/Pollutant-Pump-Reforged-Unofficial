/*
 * Pollutant Pump Reforged Unofficial
 * Copyright (C) 2026 thanhtnt2
 * SPDX-License-Identifier: GPL-3.0-only
 */
package thanhttn1.pollutantpump.reforged.core.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.BitSet;
import java.util.HashMap;
import java.util.Map;

import org.junit.jupiter.api.Test;

import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;

class ShuffledBoxScanTest {

    @Test
    void visitsEveryCellOnceAcrossRadiiAndClippedHeights() {
        BlockPos center = new BlockPos(12, 64, -30);
        int[][] cases = {
                {0, 64, 64},
                {1, 63, 65},
                {5, 63, 65},
                {5, -64, -63},
                {7, 312, 319},
                {16, 56, 72},
                {16, 310, 319}
        };

        for (int[] c : cases) {
            int r = c[0];
            int minY = c[1];
            int maxY = c[2];
            int sizeXZ = r * 2 + 1;
            int sizeY = maxY - minY + 1;
            int expected = sizeXZ * sizeXZ * sizeY;

            for (long seed = 1; seed <= 50; seed++) {
                RandomSource rng = RandomSource.create(seed * 997L + r * 31L + sizeY);
                BitSet seen = new BitSet(expected);
                int[] visited = {0};

                boolean matched = ShuffledBoxScan.anyMatch(rng, center, r, minY, maxY, pos -> {
                    int ox = pos.getX() - (center.getX() - r);
                    int oy = pos.getY() - minY;
                    int oz = pos.getZ() - (center.getZ() - r);
                    assertTrue(ox >= 0 && ox < sizeXZ);
                    assertTrue(oz >= 0 && oz < sizeXZ);
                    assertTrue(oy >= 0 && oy < sizeY);
                    int idx = (oy * sizeXZ + oz) * sizeXZ + ox;
                    assertFalse(seen.get(idx));
                    seen.set(idx);
                    visited[0]++;
                    return false;
                });

                assertFalse(matched);
                assertEquals(expected, visited[0]);
                assertEquals(expected, seen.cardinality());
            }
        }
    }

    @Test
    void stopsImmediatelyWhenVisitorMatches() {
        BlockPos center = new BlockPos(0, 64, 0);
        int[] visits = {0};
        boolean matched = ShuffledBoxScan.anyMatch(RandomSource.create(42L), center, 5, 63, 65, pos -> {
            visits[0]++;
            return visits[0] == 7;
        });
        assertTrue(matched);
        assertEquals(7, visits[0]);
    }

    @Test
    void emptyVerticalRangeReturnsFalseWithoutVisiting() {
        int[] visits = {0};
        boolean matched = ShuffledBoxScan.anyMatch(RandomSource.create(1L), BlockPos.ZERO, 5, 65, 64, pos -> {
            visits[0]++;
            return true;
        });
        assertFalse(matched);
        assertEquals(0, visits[0]);
    }

    @Test
    void negativeRadiusThrowsIllegalArgumentException() {
        assertThrows(IllegalArgumentException.class, () ->
                ShuffledBoxScan.anyMatch(RandomSource.create(1L), BlockPos.ZERO, -1, 64, 64, pos -> false));
    }

    @Test
    void integerOverflowThrowsArithmeticException() {
        assertThrows(ArithmeticException.class, () ->
                ShuffledBoxScan.anyMatch(RandomSource.create(1L), BlockPos.ZERO, 23_170, 64, 64, pos -> false));
        assertThrows(ArithmeticException.class, () ->
                ShuffledBoxScan.anyMatch(RandomSource.create(1L), BlockPos.ZERO, 32_768, 64, 64, pos -> false));
        assertThrows(ArithmeticException.class, () ->
                ShuffledBoxScan.anyMatch(RandomSource.create(1L), BlockPos.ZERO, 1, Integer.MIN_VALUE, Integer.MAX_VALUE,
                        pos -> false));
    }

    @Test
    void rejectionSamplingKeepsStrideDistributionNearUniform() {
        int radius = 5;
        int minY = 0;
        int maxY = 1;
        int sizeXZ = radius * 2 + 1;
        int n = sizeXZ * sizeXZ * (maxY - minY + 1);
        BlockPos center = new BlockPos(0, 0, 0);
        RandomSource rng = RandomSource.create(1234567L);
        Map<Integer, Integer> strideCounts = new HashMap<>();
        int trials = 110_000;

        for (int t = 0; t < trials; t++) {
            int[] pair = {-1, -1};
            ShuffledBoxScan.anyMatch(rng, center, radius, minY, maxY, pos -> {
                int flat = ((pos.getY() - minY) * sizeXZ + (pos.getZ() + radius)) * sizeXZ + (pos.getX() + radius);
                if (pair[0] == -1) {
                    pair[0] = flat;
                    return false;
                }
                pair[1] = flat;
                return true;
            });
            int stride = Math.floorMod(pair[1] - pair[0], n);
            strideCounts.merge(stride, 1, Integer::sum);
        }

        assertEquals(110, strideCounts.size());
        int minCount = Integer.MAX_VALUE;
        int maxCount = 0;
        for (int count : strideCounts.values()) {
            minCount = Math.min(minCount, count);
            maxCount = Math.max(maxCount, count);
        }
        double ratio = (double) maxCount / minCount;
        assertTrue(ratio < 1.35, "Expected near-uniform coprime stride ratio (<1.35), got " + ratio);
    }
}
