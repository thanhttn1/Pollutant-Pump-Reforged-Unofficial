/*
 * Pollutant Pump Reforged Unofficial
 * Copyright (C) 2026 thanhtnt2
 *
 * Derived from "Pollutant Pump" by bright_spark (https://github.com/thebrightspark/PollutantPump), GPLv3.
 * Added in 1.1.0 (2026-11-02): adapts BranchGraph to a real level.
 * Modified: one pass for the pumps around a removed pipe (2026-12-05, 1.1.2).
 * Modified: unloaded boundary + multi-pump probe, truncation flag, pipe inspection for Jade (2026-12-19, 2.0.0).
 *
 * SPDX-License-Identifier: GPL-3.0-only
 */
package thanhttn1.pollutantpump.reforged.core.tower;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.jetbrains.annotations.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.state.BlockState;
import thanhttn1.pollutantpump.reforged.core.block.PipeBlock;
import thanhttn1.pollutantpump.reforged.core.block.PumpBlock;
import thanhttn1.pollutantpump.reforged.core.blockentity.PumpBlockEntity;
import thanhttn1.pollutantpump.reforged.core.config.PumpConfig;

public final class BranchNetwork {

    private static final int NOTIFY_BUDGET_MARGIN = 64;
    private static final Direction[] HORIZONTAL = {Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST};

    private BranchNetwork() {
    }

    public record Head(BlockPos pos, int pipeCount) {
    }

    public record Discovery(Head[] heads, boolean truncated) {
        public static final Discovery EMPTY = new Discovery(NO_HEADS, false);
    }

    public enum PipeRole {
        UNCONNECTED,
        TOWER_CONDUIT,
        TOWER_TOP,
        BRANCH_CONDUIT,
        BRANCH_HEAD
    }

    public record PipeNetworkInfo(@Nullable BlockPos pumpPos, PipeRole role, int branchPipeCount, int energyCost) {
        public static final PipeNetworkInfo UNCONNECTED = new PipeNetworkInfo(null, PipeRole.UNCONNECTED, 0, 0);
    }

    public static final Head[] NO_HEADS = new Head[0];

    public static Head[] findHeads(LevelReader level, BlockPos pumpPos, BlockPos towerTop) {
        return discoverHeads(level, pumpPos, towerTop).heads();
    }

    public static Discovery discoverHeads(LevelReader level, BlockPos pumpPos, BlockPos towerTop) {
        if (!PumpConfig.BRANCH_PIPES_ENABLED.getAsBoolean() || towerTop.getY() <= pumpPos.getY()) {
            return Discovery.EMPTY;
        }
        BranchGraph.BranchDiscovery raw = BranchGraph.discoverHeads(
                new LevelProbe(level),
                pumpPos.getX(), pumpPos.getY(), pumpPos.getZ(),
                towerTop.getY(),
                PumpConfig.MAX_BRANCH_PIPES.getAsInt());
        if (raw.heads().isEmpty()) {
            return raw.truncated() ? new Discovery(NO_HEADS, true) : Discovery.EMPTY;
        }
        Head[] heads = new Head[raw.heads().size()];
        for (int i = 0; i < heads.length; i++) {
            BranchGraph.Head head = raw.heads().get(i);
            heads[i] = new Head(new BlockPos(head.x(), head.y(), head.z()), head.pipeCount());
        }
        return new Discovery(heads, raw.truncated());
    }

    public static PipeNetworkInfo inspectPipe(Level level, BlockPos pipePos) {
        if (!level.hasChunkAt(pipePos) || !PipeTower.isPipe(level.getBlockState(pipePos))) {
            return PipeNetworkInfo.UNCONNECTED;
        }

        BlockPos directPump = PipeTower.findPumpBelow(level, pipePos);
        if (directPump != null) {
            BlockPos towerTop = PipeTower.findTop(level, directPump);
            if (pipePos.equals(towerTop)) {
                return new PipeNetworkInfo(directPump, PipeRole.TOWER_TOP, 0, PumpConfig.effectiveEnergyPerOperation());
            }
            return new PipeNetworkInfo(directPump, PipeRole.TOWER_CONDUIT, 0, 0);
        }

        if (!PumpConfig.BRANCH_PIPES_ENABLED.getAsBoolean()) {
            return PipeNetworkInfo.UNCONNECTED;
        }

        LevelProbe probe = new LevelProbe(level);
        int maxBranchPipes = PumpConfig.MAX_BRANCH_PIPES.getAsInt();
        int budget = notifyNodeBudget(level);
        List<int[]> nodes = BranchGraph.collect(probe, pipePos.getX(), pipePos.getY(), pipePos.getZ(), budget);
        Set<Long> checkedPumps = new HashSet<>();
        PipeNetworkInfo best = null;

        BlockPos.MutableBlockPos below = new BlockPos.MutableBlockPos();
        for (int[] node : nodes) {
            below.set(node[0], node[1] - 1, node[2]);
            if (!level.hasChunkAt(below) || !(level.getBlockState(below).getBlock() instanceof PumpBlock)) {
                continue;
            }
            if (!checkedPumps.add(below.asLong())) {
                continue;
            }
            BlockPos pumpPos = below.immutable();
            BlockPos towerTop = PipeTower.findTop(level, pumpPos);
            if (towerTop == null) {
                continue;
            }
            BranchGraph.BranchInspection inspection = BranchGraph.inspectBranchPipe(
                    probe,
                    pumpPos.getX(), pumpPos.getY(), pumpPos.getZ(),
                    towerTop.getY(), maxBranchPipes,
                    pipePos.getX(), pipePos.getY(), pipePos.getZ());
            if (!inspection.reached()) {
                continue;
            }
            PipeRole role = inspection.isHead() ? PipeRole.BRANCH_HEAD : PipeRole.BRANCH_CONDUIT;
            int cost = inspection.isHead() ? PumpConfig.branchEnergyPerOperation(inspection.pipeCount()) : 0;
            PipeNetworkInfo candidate = new PipeNetworkInfo(pumpPos, role, inspection.pipeCount(), cost);
            if (isBetterPipeInfo(candidate, best)) {
                best = candidate;
            }
        }
        return best != null ? best : PipeNetworkInfo.UNCONNECTED;
    }

    private static boolean isBetterPipeInfo(PipeNetworkInfo candidate, @Nullable PipeNetworkInfo current) {
        if (current == null) {
            return true;
        }
        if (candidate.role() == PipeRole.BRANCH_HEAD && current.role() != PipeRole.BRANCH_HEAD) {
            return true;
        }
        if (candidate.role() != PipeRole.BRANCH_HEAD && current.role() == PipeRole.BRANCH_HEAD) {
            return false;
        }
        return candidate.branchPipeCount() < current.branchPipeCount();
    }

    public static void notifyPumps(Level level, BlockPos start) {
        notifyPumpsFrom(level, List.of(new int[] {start.getX(), start.getY(), start.getZ()}));
    }

    public static void notifyPumpsAround(Level level, BlockPos pos) {
        List<int[]> starts = new ArrayList<>(6);
        for (Direction direction : Direction.values()) {
            BlockPos neighbour = pos.relative(direction);
            starts.add(new int[] {neighbour.getX(), neighbour.getY(), neighbour.getZ()});
        }
        notifyPumpsFrom(level, starts);
    }

    private static int notifyNodeBudget(Level level) {
        return level.getHeight() + PumpConfig.MAX_BRANCH_PIPES.getAsInt() + NOTIFY_BUDGET_MARGIN;
    }

    private static void notifyPumpsFrom(Level level, List<int[]> starts) {
        if (!PumpConfig.BRANCH_PIPES_ENABLED.getAsBoolean()) {
            return;
        }
        List<int[]> nodes = BranchGraph.collectFrom(new LevelProbe(level), starts, notifyNodeBudget(level));
        Set<Long> notified = new HashSet<>();
        BlockPos.MutableBlockPos below = new BlockPos.MutableBlockPos();
        for (int[] node : nodes) {
            below.set(node[0], node[1] - 1, node[2]);
            if (!level.hasChunkAt(below) || !(level.getBlockState(below).getBlock() instanceof PumpBlock)) {
                continue;
            }
            if (notified.add(below.asLong()) && level.getBlockEntity(below) instanceof PumpBlockEntity pump) {
                pump.markTowerDirty();
            }
        }
    }

    private static final class LevelProbe implements BranchGraph.Probe {
        private final LevelReader level;
        private final BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();

        private LevelProbe(LevelReader level) {
            this.level = level;
        }

        @Nullable
        private BlockState stateAt(int x, int y, int z) {
            cursor.set(x, y, z);
            if (level.isOutsideBuildHeight(cursor) || !level.hasChunkAt(cursor)) {
                return null;
            }
            return level.getBlockState(cursor);
        }

        @Override
        public boolean isPipe(int x, int y, int z) {
            BlockState state = stateAt(x, y, z);
            return state != null && PipeTower.isPipe(state);
        }

        @Override
        public boolean isUnloaded(int x, int y, int z) {
            cursor.set(x, y, z);
            return !level.isOutsideBuildHeight(cursor) && !level.hasChunkAt(cursor);
        }

        @Override
        public boolean isPump(int x, int y, int z) {
            BlockState state = stateAt(x, y, z);
            return state != null && state.getBlock() instanceof PumpBlock;
        }

        @Override
        public int armMask(int x, int y, int z) {
            BlockState state = stateAt(x, y, z);
            if (state == null || !(state.getBlock() instanceof PipeBlock)) {
                return 0;
            }
            int mask = 0;
            for (int dir = 0; dir < 4; dir++) {
                if (state.getValue(PipeBlock.armProperty(HORIZONTAL[dir]))) {
                    mask |= 1 << dir;
                }
            }
            return mask;
        }

        @Override
        public boolean arm(int x, int y, int z, int dir) {
            BlockState state = stateAt(x, y, z);
            return state != null && state.getBlock() instanceof PipeBlock
                    && state.getValue(PipeBlock.armProperty(HORIZONTAL[dir]));
        }
    }
}
