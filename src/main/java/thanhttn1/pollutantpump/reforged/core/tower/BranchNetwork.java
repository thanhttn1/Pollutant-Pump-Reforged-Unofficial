/*
 * Pollutant Pump Reforged Unofficial
 * Copyright (C) 2026 thanhtnt2
 *
 * Derived from "Pollutant Pump" by bright_spark (https://github.com/thebrightspark/PollutantPump), GPLv3.
 * Added in 1.1.0 (2026-11-02): adapts BranchGraph to a real level.
 * Modified: one pass for the pumps around a removed pipe (2026-12-05, 1.1.2).
 *
 * SPDX-License-Identifier: GPL-3.0-only
 */
package thanhttn1.pollutantpump.reforged.core.tower;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.state.BlockState;
import thanhttn1.pollutantpump.reforged.core.block.PipeBlock;
import thanhttn1.pollutantpump.reforged.core.block.PumpBlock;
import thanhttn1.pollutantpump.reforged.core.blockentity.PumpBlockEntity;
import thanhttn1.pollutantpump.reforged.core.config.PumpConfig;

/**
 * Finds the branches of a pump tower. It only reads chunks that are already loaded, so a long branch can't make the
 * server load a chunk from inside a block entity tick.
 */
public final class BranchNetwork {

    /** Upper bound of pipes visited when looking for the pumps a changed branch belongs to, tower included. */
    private static final int NOTIFY_EXTRA_NODES = 512;

    private static final Direction[] HORIZONTAL = {Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST};

    private BranchNetwork() {
    }

    /** A branch suction mouth: where to scan from and how many branch pipes lie between it and the tower. */
    public record Head(BlockPos pos, int pipeCount) {
    }

    public static final Head[] NO_HEADS = new Head[0];

    /** @return the open ends of all branches of the tower above {@code pumpPos}, empty when there are none */
    public static Head[] findHeads(LevelReader level, BlockPos pumpPos, BlockPos towerTop) {
        if (!PumpConfig.BRANCH_PIPES_ENABLED.getAsBoolean() || towerTop.getY() <= pumpPos.getY()) {
            return NO_HEADS;
        }
        List<BranchGraph.Head> found = BranchGraph.findHeads(new LevelProbe(level), pumpPos.getX(), pumpPos.getY(),
                pumpPos.getZ(), towerTop.getY(), PumpConfig.MAX_BRANCH_PIPES.getAsInt());
        if (found.isEmpty()) {
            return NO_HEADS;
        }
        Head[] heads = new Head[found.size()];
        for (int i = 0; i < heads.length; i++) {
            BranchGraph.Head head = found.get(i);
            heads[i] = new Head(new BlockPos(head.x(), head.y(), head.z()), head.pipeCount());
        }
        return heads;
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

    private static void notifyPumpsFrom(Level level, List<int[]> starts) {
        if (!PumpConfig.BRANCH_PIPES_ENABLED.getAsBoolean()) {
            return;
        }
        List<int[]> nodes = BranchGraph.collectFrom(new LevelProbe(level), starts,
                PumpConfig.MAX_BRANCH_PIPES.getAsInt() + NOTIFY_EXTRA_NODES);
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
