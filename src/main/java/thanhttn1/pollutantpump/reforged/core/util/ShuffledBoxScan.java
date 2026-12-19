/*
 * Pollutant Pump Reforged Unofficial
 * Copyright (C) 2026 thanhtnt2
 * SPDX-License-Identifier: GPL-3.0-only
 */
package thanhttn1.pollutantpump.reforged.core.util;

import java.util.function.Predicate;

import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;

public final class ShuffledBoxScan {

    private static final int REJECTION_SAMPLING_LIMIT = 64;

    private ShuffledBoxScan() {
    }

    public static boolean anyMatch(RandomSource random, BlockPos center, int horizontalRadius, int minY, int maxY,
                                   Predicate<BlockPos.MutableBlockPos> visitor) {
        if (horizontalRadius < 0) {
            throw new IllegalArgumentException("horizontalRadius must be >= 0: " + horizontalRadius);
        }
        if (minY > maxY) {
            return false;
        }
        int sizeXZ = Math.toIntExact((long) horizontalRadius * 2L + 1L);
        int sizeY = Math.toIntExact((long) maxY - (long) minY + 1L);
        int layerSize = Math.multiplyExact(sizeXZ, sizeXZ);
        int cellCount = Math.multiplyExact(layerSize, sizeY);

        int stride = pickCoprimeStride(random, cellCount);
        int cellIndex = random.nextInt(cellCount);

        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int visited = 0; visited < cellCount; visited++) {
            int offsetX = cellIndex % sizeXZ;
            int offsetZ = (cellIndex / sizeXZ) % sizeXZ;
            int offsetY = cellIndex / layerSize;
            cursor.set(
                    center.getX() - horizontalRadius + offsetX,
                    minY + offsetY,
                    center.getZ() - horizontalRadius + offsetZ);
            if (visitor.test(cursor)) {
                return true;
            }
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
        // rejection sampling avoids linear-probe clustering onto primes after composite runs
        for (int attempt = 0; attempt < REJECTION_SAMPLING_LIMIT; attempt++) {
            int candidate = 1 + random.nextInt(cellCount - 1);
            if (greatestCommonDivisor(candidate, cellCount) == 1) {
                return candidate;
            }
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
