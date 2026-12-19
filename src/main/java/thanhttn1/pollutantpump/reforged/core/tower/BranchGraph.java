/*
 * Pollutant Pump Reforged Unofficial
 * Copyright (C) 2026 thanhtnt2
 *
 * Derived from "Pollutant Pump" by bright_spark (https://github.com/thebrightspark/PollutantPump), GPLv3.
 * Added in 1.1.0 (2026-11-02): branch pipe network search.
 * Modified: unloaded chunk boundary, multi-pump ownership, symmetric tower arms, truncation reporting (2026-12-19, 2.0.0).
 *
 * SPDX-License-Identifier: GPL-3.0-only
 */
package thanhttn1.pollutantpump.reforged.core.tower;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class BranchGraph {

    public static final int[] DX = {0, 1, 0, -1};
    public static final int[] DZ = {-1, 0, 1, 0};

    private static final int MAX_TRUNK_WALK = 1024;

    private BranchGraph() {
    }

    public interface Probe {
        boolean isPipe(int x, int y, int z);

        boolean arm(int x, int y, int z, int dir);

        default int armMask(int x, int y, int z) {
            int mask = 0;
            for (int dir = 0; dir < 4; dir++) {
                if (arm(x, y, z, dir)) {
                    mask |= 1 << dir;
                }
            }
            return mask;
        }

        default boolean isUnloaded(int x, int y, int z) {
            return false;
        }

        default boolean isPump(int x, int y, int z) {
            return false;
        }
    }

    public record Head(int x, int y, int z, int pipeCount) {
    }

    public record BranchDiscovery(List<Head> heads, boolean truncated) {
        public static final BranchDiscovery EMPTY = new BranchDiscovery(List.of(), false);
    }

    public record BranchInspection(boolean reached, boolean isHead, int pipeCount) {
        public static final BranchInspection NONE = new BranchInspection(false, false, 0);
    }

    private static int opposite(int dir) {
        return (dir + 2) & 3;
    }

    private static boolean horizontalEdge(Probe probe, int x, int y, int z, int dir, int selfArmMask) {
        int nx = x + DX[dir];
        int nz = z + DZ[dir];
        if (!probe.isPipe(nx, y, nz)) {
            return false;
        }
        return (selfArmMask & (1 << dir)) != 0 || probe.arm(nx, y, nz, opposite(dir));
    }

    private static boolean touchesUnloadedBoundary(Probe probe, int x, int y, int z, int selfArmMask) {
        for (int dir = 0; dir < 4; dir++) {
            if ((selfArmMask & (1 << dir)) != 0 && probe.isUnloaded(x + DX[dir], y, z + DZ[dir])) {
                return true;
            }
        }
        return false;
    }

    private static boolean isOwnTower(int x, int y, int z, int baseX, int baseY, int baseZ, int topY) {
        return x == baseX && z == baseZ && y > baseY && y <= topY;
    }

    private static boolean isForeignPumpTrunk(
            Probe probe, int x, int y, int z,
            int ownBaseX, int ownBaseY, int ownBaseZ,
            Map<Long, Boolean> foreignCache) {
        long posKey = key(x, y, z);
        Boolean cached = foreignCache.get(posKey);
        if (cached != null) {
            return cached;
        }
        // walk straight down inside the same chunk to see if another pump owns this vertical stack
        int cy = y - 1;
        int steps = MAX_TRUNK_WALK;
        while (steps-- > 0 && probe.isPipe(x, cy, z)) {
            cy--;
        }
        boolean foreign = probe.isPump(x, cy, z) && (x != ownBaseX || cy != ownBaseY || z != ownBaseZ);
        for (int fillY = cy + 1; fillY <= y; fillY++) {
            foreignCache.put(key(x, fillY, z), foreign);
        }
        return foreign;
    }

    private static long key(int x, int y, int z) {
        return ((long) (x & 0x3FFFFFF) << 38) | ((long) (z & 0x3FFFFFF) << 12) | ((y + 2048) & 0xFFFL);
    }

    private static int degree(Probe probe, int x, int y, int z, int selfArmMask) {
        int degree = 0;
        if (probe.isPipe(x, y + 1, z)) {
            degree++;
        }
        if (probe.isPipe(x, y - 1, z) || probe.isPump(x, y - 1, z)) {
            degree++;
        }
        for (int dir = 0; dir < 4; dir++) {
            if (horizontalEdge(probe, x, y, z, dir, selfArmMask)) {
                degree++;
            }
        }
        return degree;
    }

    public static List<Head> findHeads(Probe probe, int baseX, int baseY, int baseZ, int topY, int maxBranchPipes) {
        return discoverHeads(probe, baseX, baseY, baseZ, topY, maxBranchPipes).heads();
    }

    public static BranchDiscovery discoverHeads(
            Probe probe, int baseX, int baseY, int baseZ, int topY, int maxBranchPipes) {
        if (topY <= baseY || maxBranchPipes <= 0) {
            return BranchDiscovery.EMPTY;
        }
        ArrayDeque<int[]> queue = new ArrayDeque<>();
        Set<Long> visited = new HashSet<>();
        Map<Long, Boolean> foreignCache = new HashMap<>();
        seedFromTower(probe, baseX, baseY, baseZ, topY, queue, visited, foreignCache);
        if (queue.isEmpty()) {
            return BranchDiscovery.EMPTY;
        }

        List<Head> heads = new ArrayList<>();
        int visitedCount = 0;
        boolean truncated = false;
        while (!queue.isEmpty()) {
            if (visitedCount >= maxBranchPipes) {
                truncated = true;
                break;
            }
            int[] node = queue.poll();
            visitedCount++;
            int x = node[0];
            int y = node[1];
            int z = node[2];
            int depth = node[3];
            int selfArmMask = probe.armMask(x, y, z);
            if (!touchesUnloadedBoundary(probe, x, y, z, selfArmMask) && degree(probe, x, y, z, selfArmMask) <= 1) {
                heads.add(new Head(x, y, z, depth));
            }
            expandOwned(probe, queue, visited, foreignCache, x, y, z, depth, selfArmMask, baseX, baseY, baseZ, topY);
        }
        return new BranchDiscovery(heads, truncated);
    }

    public static BranchInspection inspectBranchPipe(
            Probe probe, int baseX, int baseY, int baseZ, int topY, int maxBranchPipes,
            int targetX, int targetY, int targetZ) {
        if (topY <= baseY || maxBranchPipes <= 0) {
            return BranchInspection.NONE;
        }
        ArrayDeque<int[]> queue = new ArrayDeque<>();
        Set<Long> visited = new HashSet<>();
        Map<Long, Boolean> foreignCache = new HashMap<>();
        seedFromTower(probe, baseX, baseY, baseZ, topY, queue, visited, foreignCache);
        if (queue.isEmpty()) {
            return BranchInspection.NONE;
        }

        int visitedCount = 0;
        while (!queue.isEmpty() && visitedCount < maxBranchPipes) {
            int[] node = queue.poll();
            visitedCount++;
            int x = node[0];
            int y = node[1];
            int z = node[2];
            int depth = node[3];
            int selfArmMask = probe.armMask(x, y, z);
            if (x == targetX && y == targetY && z == targetZ) {
                boolean isHead = !touchesUnloadedBoundary(probe, x, y, z, selfArmMask)
                        && degree(probe, x, y, z, selfArmMask) <= 1;
                return new BranchInspection(true, isHead, depth);
            }
            expandOwned(probe, queue, visited, foreignCache, x, y, z, depth, selfArmMask, baseX, baseY, baseZ, topY);
        }
        return BranchInspection.NONE;
    }

    private static void seedFromTower(
            Probe probe, int baseX, int baseY, int baseZ, int topY,
            ArrayDeque<int[]> queue, Set<Long> visited, Map<Long, Boolean> foreignCache) {
        for (int y = baseY + 1; y <= topY; y++) {
            int selfArmMask = probe.armMask(baseX, y, baseZ);
            for (int dir = 0; dir < 4; dir++) {
                // check both outgoing and incoming arms so tag pipes like adchimneys:pipe can anchor branches
                if (!horizontalEdge(probe, baseX, y, baseZ, dir, selfArmMask)) {
                    continue;
                }
                int nx = baseX + DX[dir];
                int nz = baseZ + DZ[dir];
                if (!isForeignPumpTrunk(probe, nx, y, nz, baseX, baseY, baseZ, foreignCache)) {
                    enqueue(queue, visited, nx, y, nz, 1);
                }
            }
        }
    }

    public static List<int[]> collect(Probe probe, int startX, int startY, int startZ, int maxNodes) {
        return collectFrom(probe, List.of(new int[] {startX, startY, startZ}), maxNodes);
    }

    public static List<int[]> collectFrom(Probe probe, List<int[]> starts, int maxNodes) {
        List<int[]> result = new ArrayList<>();
        if (maxNodes <= 0) {
            return result;
        }
        ArrayDeque<int[]> queue = new ArrayDeque<>();
        Set<Long> visited = new HashSet<>();
        for (int[] start : starts) {
            if (probe.isPipe(start[0], start[1], start[2])) {
                enqueue(queue, visited, start[0], start[1], start[2], 0);
            }
        }
        while (!queue.isEmpty() && result.size() < maxNodes) {
            int[] node = queue.poll();
            int x = node[0];
            int y = node[1];
            int z = node[2];
            int depth = node[3];
            result.add(new int[] {x, y, z});
            int selfArmMask = probe.armMask(x, y, z);
            if (probe.isPipe(x, y + 1, z)) {
                enqueue(queue, visited, x, y + 1, z, depth + 1);
            }
            if (probe.isPipe(x, y - 1, z)) {
                enqueue(queue, visited, x, y - 1, z, depth + 1);
            }
            for (int dir = 0; dir < 4; dir++) {
                if (horizontalEdge(probe, x, y, z, dir, selfArmMask)) {
                    enqueue(queue, visited, x + DX[dir], y, z + DZ[dir], depth + 1);
                }
            }
        }
        return result;
    }

    private static void expandOwned(
            Probe probe, ArrayDeque<int[]> queue, Set<Long> visited, Map<Long, Boolean> foreignCache,
            int x, int y, int z, int depth, int selfArmMask,
            int baseX, int baseY, int baseZ, int topY) {
        if (probe.isPipe(x, y + 1, z)
                && !isOwnTower(x, y + 1, z, baseX, baseY, baseZ, topY)
                && !isForeignPumpTrunk(probe, x, y + 1, z, baseX, baseY, baseZ, foreignCache)) {
            enqueue(queue, visited, x, y + 1, z, depth + 1);
        }
        if (probe.isPipe(x, y - 1, z)
                && !isOwnTower(x, y - 1, z, baseX, baseY, baseZ, topY)
                && !isForeignPumpTrunk(probe, x, y - 1, z, baseX, baseY, baseZ, foreignCache)) {
            enqueue(queue, visited, x, y - 1, z, depth + 1);
        }
        for (int dir = 0; dir < 4; dir++) {
            if (!horizontalEdge(probe, x, y, z, dir, selfArmMask)) {
                continue;
            }
            int nx = x + DX[dir];
            int nz = z + DZ[dir];
            if (!isOwnTower(nx, y, nz, baseX, baseY, baseZ, topY)
                    && !isForeignPumpTrunk(probe, nx, y, nz, baseX, baseY, baseZ, foreignCache)) {
                enqueue(queue, visited, nx, y, nz, depth + 1);
            }
        }
    }

    private static void enqueue(ArrayDeque<int[]> queue, Set<Long> visited, int x, int y, int z, int depth) {
        if (visited.add(key(x, y, z))) {
            queue.add(new int[] {x, y, z, depth});
        }
    }

    public static int branchCost(int baseCost, int capacity, int percent, int percentPerPipe, int pipeCount) {
        if (baseCost <= 0) {
            return 0;
        }
        long total = (long) percent + (long) percentPerPipe * Math.max(pipeCount - 1, 0);
        long cost = ((long) baseCost * total + 99L) / 100L;
        return (int) Math.max(baseCost, Math.min(cost, Math.max(capacity, baseCost)));
    }
}
