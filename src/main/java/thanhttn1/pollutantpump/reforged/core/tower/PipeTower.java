/*
 * Pollutant Pump Reforged Unofficial
 * Copyright (C) 2026 thanhtnt2
 *
 * Derived from "Pollutant Pump" by bright_spark (https://github.com/thebrightspark/PollutantPump), GPLv3.
 * Modified: ported from Kotlin/Forge 1.16.5 to Java 21/NeoForge 1.21.1 (2026-10-19).
 *
 * SPDX-License-Identifier: GPL-3.0-only
 */
package thanhttn1.pollutantpump.reforged.core.tower;

import org.jetbrains.annotations.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.state.BlockState;
import thanhttn1.pollutantpump.reforged.api.tag.PumpTags;
import thanhttn1.pollutantpump.reforged.core.block.PumpBlock;
import thanhttn1.pollutantpump.reforged.core.blockentity.PumpBlockEntity;

public final class PipeTower {

    private PipeTower() {
    }

    public static boolean isPipe(BlockState state) {
        return state.is(PumpTags.PUMP_PIPES);
    }

    @Nullable
    public static BlockPos findTop(LevelReader level, BlockPos basePos) {
        if (!level.hasChunkAt(basePos)) {
            return null;
        }
        BlockPos.MutableBlockPos cursor = basePos.mutable();
        int topY = Integer.MIN_VALUE;
        for (int y = basePos.getY() + 1; y < level.getMaxBuildHeight(); y++) {
            cursor.setY(y);
            if (!isPipe(level.getBlockState(cursor))) {
                break;
            }
            topY = y;
        }
        return topY == Integer.MIN_VALUE ? null : new BlockPos(basePos.getX(), topY, basePos.getZ());
    }

    @Nullable
    public static BlockPos findPumpBelow(LevelReader level, BlockPos pipePos) {
        if (!level.hasChunkAt(pipePos)) {
            return null;
        }
        BlockPos.MutableBlockPos cursor = pipePos.mutable().move(Direction.DOWN);
        int remainingSteps = level.getHeight();
        while (remainingSteps-- > 0 && !level.isOutsideBuildHeight(cursor) && isPipe(level.getBlockState(cursor))) {
            cursor.move(Direction.DOWN);
        }
        if (level.isOutsideBuildHeight(cursor)) {
            return null;
        }
        return level.getBlockState(cursor).getBlock() instanceof PumpBlock ? cursor.immutable() : null;
    }

    public static void notifyPumpBelow(Level level, BlockPos pipePos) {
        BlockPos pumpPos = findPumpBelow(level, pipePos);
        if (pumpPos != null && level.getBlockEntity(pumpPos) instanceof PumpBlockEntity pump) {
            pump.markTowerDirty();
        }
    }
}
