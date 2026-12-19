/*
 * Pollutant Pump Reforged Unofficial
 * Copyright (C) 2026 thanhtnt2
 * SPDX-License-Identifier: GPL-3.0-only
 */
package thanhttn1.pollutantpump.reforged.core.tower;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.Test;

class BranchGraphTest {

    private static final class MapProbe implements BranchGraph.Probe {
        private final Map<Long, Integer> pipes = new HashMap<>();
        private final Set<Long> pumps = new HashSet<>();
        private final Set<Long> unloaded = new HashSet<>();

        private static long pack(int x, int y, int z) {
            return ((long) (x & 0x3FFFFFF) << 38) | ((long) (z & 0x3FFFFFF) << 12) | ((y + 2048) & 0xFFFL);
        }

        MapProbe addPump(int x, int y, int z) {
            pumps.add(pack(x, y, z));
            return this;
        }

        MapProbe addPipe(int x, int y, int z, int armMask) {
            pipes.put(pack(x, y, z), armMask);
            return this;
        }

        MapProbe linkHorizontal(int x, int y, int z, int dir) {
            int nx = x + BranchGraph.DX[dir];
            int nz = z + BranchGraph.DZ[dir];
            int opp = (dir + 2) & 3;
            pipes.merge(pack(x, y, z), 1 << dir, (a, b) -> a | b);
            pipes.merge(pack(nx, y, nz), 1 << opp, (a, b) -> a | b);
            return this;
        }

        MapProbe markUnloaded(int x, int y, int z) {
            unloaded.add(pack(x, y, z));
            pipes.remove(pack(x, y, z));
            return this;
        }

        @Override
        public boolean isPipe(int x, int y, int z) {
            return !unloaded.contains(pack(x, y, z)) && pipes.containsKey(pack(x, y, z));
        }

        @Override
        public boolean arm(int x, int y, int z, int dir) {
            return (armMask(x, y, z) & (1 << dir)) != 0;
        }

        @Override
        public int armMask(int x, int y, int z) {
            if (unloaded.contains(pack(x, y, z))) {
                return 0;
            }
            return pipes.getOrDefault(pack(x, y, z), 0);
        }

        @Override
        public boolean isUnloaded(int x, int y, int z) {
            return unloaded.contains(pack(x, y, z));
        }

        @Override
        public boolean isPump(int x, int y, int z) {
            return !unloaded.contains(pack(x, y, z)) && pumps.contains(pack(x, y, z));
        }
    }

    @Test
    void unloadedChunkBorderPipeNeverBecomesPhantomHead() {
        MapProbe probe = new MapProbe()
                .addPump(10, 64, 8)
                .addPipe(10, 65, 8, 0);
        for (int x = 11; x <= 15; x++) {
            probe.addPipe(x, 65, 8, 0).linkHorizontal(x - 1, 65, 8, 1);
        }
        probe.addPipe(16, 65, 8, 0).linkHorizontal(15, 65, 8, 1);
        probe.markUnloaded(16, 65, 8);

        BranchGraph.BranchDiscovery discovery = BranchGraph.discoverHeads(probe, 10, 64, 8, 65, 64);
        assertTrue(discovery.heads().isEmpty());
        assertFalse(discovery.truncated());

        BranchGraph.BranchInspection border = BranchGraph.inspectBranchPipe(probe, 10, 64, 8, 65, 64, 15, 65, 8);
        assertTrue(border.reached());
        assertFalse(border.isHead());
        assertEquals(5, border.pipeCount());
    }

    @Test
    void multiPumpSharedBranchNeverAdoptsForeignBasePipeOrTowerTop() {
        MapProbe probe = new MapProbe()
                .addPump(0, 64, 0)
                .addPump(6, 64, 0);
        for (int y = 65; y <= 68; y++) {
            probe.addPipe(0, y, 0, 0);
            probe.addPipe(6, y, 0, 0);
        }
        for (int x = 1; x <= 5; x++) {
            probe.addPipe(x, 66, 0, 0);
        }
        for (int x = 0; x <= 5; x++) {
            probe.linkHorizontal(x, 66, 0, 1);
        }

        BranchGraph.BranchDiscovery fromA = BranchGraph.discoverHeads(probe, 0, 64, 0, 68, 64);
        BranchGraph.BranchDiscovery fromB = BranchGraph.discoverHeads(probe, 6, 64, 0, 68, 64);
        assertTrue(fromA.heads().isEmpty());
        assertTrue(fromB.heads().isEmpty());

        probe.addPipe(3, 67, 0, 0);
        BranchGraph.BranchDiscovery sharedLeafFromA = BranchGraph.discoverHeads(probe, 0, 64, 0, 68, 64);
        BranchGraph.BranchDiscovery sharedLeafFromB = BranchGraph.discoverHeads(probe, 6, 64, 0, 68, 64);
        assertEquals(List.of(new BranchGraph.Head(3, 67, 0, 4)), sharedLeafFromA.heads());
        assertEquals(List.of(new BranchGraph.Head(3, 67, 0, 4)), sharedLeafFromB.heads());
    }

    @Test
    void asymmetricTagPipeInTrunkStillAnchorsBranchHeads() {
        MapProbe probe = new MapProbe()
                .addPump(0, 64, 0)
                .addPipe(0, 65, 0, 0)
                .addPipe(0, 66, 0, 0)
                .addPipe(1, 66, 0, 1 << 3)
                .addPipe(2, 66, 0, 0)
                .linkHorizontal(1, 66, 0, 1);

        BranchGraph.BranchDiscovery discovery = BranchGraph.discoverHeads(probe, 0, 64, 0, 66, 64);
        assertEquals(List.of(new BranchGraph.Head(2, 66, 0, 2)), discovery.heads());
        assertFalse(discovery.truncated());
    }

    @Test
    void overflowSetsTruncatedDeterministically() {
        MapProbe probe = new MapProbe()
                .addPump(0, 64, 0)
                .addPipe(0, 65, 0, 0);
        for (int x = 1; x <= 65; x++) {
            probe.addPipe(x, 65, 0, 0).linkHorizontal(x - 1, 65, 0, 1);
        }
        BranchGraph.BranchDiscovery exact = BranchGraph.discoverHeads(probe, 0, 64, 0, 65, 65);
        assertEquals(List.of(new BranchGraph.Head(65, 65, 0, 65)), exact.heads());
        assertFalse(exact.truncated());

        BranchGraph.BranchDiscovery cut = BranchGraph.discoverHeads(probe, 0, 64, 0, 65, 64);
        assertTrue(cut.heads().isEmpty());
        assertTrue(cut.truncated());
    }

    @Test
    void inspectBranchPipeDistinguishesHeadConduitAndUnreached() {
        MapProbe probe = new MapProbe()
                .addPump(0, 64, 0)
                .addPipe(0, 65, 0, 0)
                .addPipe(1, 65, 0, 0)
                .addPipe(2, 65, 0, 0)
                .addPipe(2, 66, 0, 0)
                .addPipe(10, 65, 0, 0)
                .linkHorizontal(0, 65, 0, 1)
                .linkHorizontal(1, 65, 0, 1);

        BranchGraph.BranchInspection conduit = BranchGraph.inspectBranchPipe(probe, 0, 64, 0, 65, 64, 1, 65, 0);
        assertTrue(conduit.reached());
        assertFalse(conduit.isHead());
        assertEquals(1, conduit.pipeCount());

        BranchGraph.BranchInspection head = BranchGraph.inspectBranchPipe(probe, 0, 64, 0, 65, 64, 2, 66, 0);
        assertTrue(head.reached());
        assertTrue(head.isHead());
        assertEquals(3, head.pipeCount());

        BranchGraph.BranchInspection disconnected = BranchGraph.inspectBranchPipe(probe, 0, 64, 0, 65, 64, 10, 65, 0);
        assertFalse(disconnected.reached());
        assertFalse(disconnected.isHead());
        assertEquals(0, disconnected.pipeCount());
    }

    @Test
    void branchCostScalesAndClampsToCapacity() {
        assertEquals(0, BranchGraph.branchCost(0, 1000, 200, 10, 5));
        assertEquals(80, BranchGraph.branchCost(40, 1000, 200, 10, 1));
        assertEquals(116, BranchGraph.branchCost(40, 1000, 200, 10, 10));
        assertEquals(100, BranchGraph.branchCost(40, 100, 200, 50, 10));
        assertEquals(40, BranchGraph.branchCost(40, 20, 200, 10, 1));
    }
}
