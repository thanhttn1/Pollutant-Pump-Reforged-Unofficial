/*
 * Pollutant Pump Reforged Unofficial
 * Copyright (C) 2026 thanhtnt2
 * SPDX-License-Identifier: GPL-3.0-only
 */
package thanhttn1.pollutantpump.reforged.core.util;

import java.util.function.Predicate;

import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;

/**
 * Visits every cell of a box once in random order without building and shuffling a position list.
 *
 * <p>Stepping through {@code n} cells with a stride coprime to {@code n} hits each cell exactly once, so a random
 * start plus a random coprime stride is a cheap shuffle.
 */
public final class ShuffledBoxScan {

    private ShuffledBoxScan() {
    }

    /**
     * @param minY    lowest row to visit, already clamped to the world by the caller
     * @param maxY    highest row to visit (inclusive), already clamped to the world by the caller
     * @param visitor gets a reused mutable position, call {@code immutable()} before keeping it
     * @return true as soon as the visitor returned true, false after the whole box was visited
     */
    public static boolean anyMatch(RandomSource random, BlockPos center, int horizontalRadius, int minY, int maxY,
                                   Predicate<BlockPos.MutableBlockPos> visitor) {
        int sizeXZ = horizontalRadius * 2 + 1;
        int sizeY = maxY - minY + 1;
        if (sizeY <= 0) {
            return false;
        }
        int cellCount = sizeXZ * sizeXZ * sizeY;
        int stride = pickCoprimeStride(random, cellCount);
        int cellIndex = random.nextInt(cellCount);

        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int visited = 0; visited < cellCount; visited++) {
            int offsetX = cellIndex % sizeXZ;
            int offsetZ = (cellIndex / sizeXZ) % sizeXZ;
            int offsetY = cellIndex / (sizeXZ * sizeXZ);
            cursor.set(
                    center.getX() - horizontalRadius + offsetX,
                    minY + offsetY,
                    center.getZ() - horizontalRadius + offsetZ);
            if (visitor.test(cursor)) {
                return true;
            }
            // The stride is below cellCount, so one subtraction is enough to wrap around.
            cellIndex += stride;
            if (cellIndex >= cellCount) {
                cellIndex -= cellCount;
            }
        }
        return false;
    }

    private static int pickCoprimeStride(RandomSource random, int cellCount) {
        if (cellCount <= 2) {
            return 1;
        }
        int candidate = 1 + random.nextInt(cellCount - 1);
        while (greatestCommonDivisor(candidate, cellCount) != 1) {
            candidate = candidate == cellCount - 1 ? 1 : candidate + 1;
        }
        return candidate;
    }

    private static int greatestCommonDivisor(int a, int b) {
        while (b != 0) {
            int remainder = a % b;
            a = b;
            b = remainder;
        }
        return a;
    }
}
