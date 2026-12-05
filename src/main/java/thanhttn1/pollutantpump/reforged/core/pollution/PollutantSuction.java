/*
 * Pollutant Pump Reforged Unofficial
 * Copyright (C) 2026 thanhtnt2
 *
 * Derived from "Pollutant Pump" by bright_spark (https://github.com/thebrightspark/PollutantPump), GPLv3.
 * Modified: ported from Kotlin/Forge 1.16.5 to Java 21/NeoForge 1.21.1 (2026-10-19).
 * Modified: filter frame checks and scan bounds (2026-12-05, 1.1.2).
 *
 * SPDX-License-Identifier: GPL-3.0-only
 */
package thanhttn1.pollutantpump.reforged.core.pollution;

import com.endertech.minecraft.mods.adpother.blocks.AbstractGas;
import com.endertech.minecraft.mods.adpother.blocks.FilterFrame;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.common.NeoForge;
import thanhttn1.pollutantpump.reforged.api.event.PumpPollutantSuckedEvent;
import thanhttn1.pollutantpump.reforged.api.event.PumpPollutantSuckedEvent.Destination;
import thanhttn1.pollutantpump.reforged.core.config.PumpConfig;
import thanhttn1.pollutantpump.reforged.core.util.ShuffledBoxScan;

/**
 * Moves one cloud of air pollution from around a suction point into a Filter Frame next to the pump, or back into
 * the air beside it when no filter can take it. This is the only class that touches Pollution of the Realms.
 */
public final class PollutantSuction {

    /** Give up after this many clouds we could not deliver (or an addon vetoed). */
    private static final int MAX_FAILED_CANDIDATES = 8;

    private static final Direction[] HORIZONTAL_SIDES = {
            Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST
    };

    private PollutantSuction() {
    }

    private record Transfer(ServerLevel level, BlockPos pumpPos, BlockPos sourcePos, BlockState state,
                            AbstractGas pollutant, int amount) {
    }

    /**
     * @param towerTop centre of the scan box
     * @return true if a cloud was moved, so the caller can charge the energy
     */
    public static boolean suckOnePollutant(ServerLevel level, BlockPos pumpPos, BlockPos towerTop) {
        if (!hasPossibleDestination(level, pumpPos)) {
            return false;
        }
        int radius = PumpConfig.PUMP_RADIUS.getAsInt();
        ScanVolume volume = ScanVolume.resolve(level, towerTop, radius, PumpConfig.PUMP_HEIGHT_RANGE.getAsInt());
        if (!volume.anySectionMayContain(PollutantSuction::isPollutant)) {
            return false;
        }

        Attempt attempt = new Attempt(level, pumpPos, volume);
        ShuffledBoxScan.anyMatch(level.getRandom(), towerTop, radius, volume.minY(), volume.maxY(), attempt::visit);
        return attempt.succeeded;
    }

    /**
     * Touches the classes the first suction needs while the game is still loading, so that cost doesn't land in the
     * middle of a server tick.
     *
     * @return how many classes were touched, for the debug log
     */
    public static int preload() {
        Class<?>[] hotClasses = {
                AbstractGas.class, FilterFrame.class, FilterFrame.BlockTile.class,
                ScanVolume.class, Attempt.class, Transfer.class,
                PumpPollutantSuckedEvent.Pre.class, PumpPollutantSuckedEvent.Post.class
        };
        return hotClasses.length;
    }

    private static boolean isPollutant(BlockState state) {
        return state.getBlock() instanceof AbstractGas;
    }

    /** True if a side of the pump is a working Filter Frame, or free for a release. */
    private static boolean hasPossibleDestination(ServerLevel level, BlockPos pumpPos) {
        boolean releaseAllowed = PumpConfig.RELEASE_INTO_OPEN_AIR.getAsBoolean();
        BlockPos.MutableBlockPos sidePos = new BlockPos.MutableBlockPos();
        for (Direction side : HORIZONTAL_SIDES) {
            sidePos.setWithOffset(pumpPos, side);
            BlockState state = level.getBlockState(sidePos);
            if (releaseAllowed && state.isAir()) {
                return true;
            }
            if (state.getBlock() instanceof FilterFrame && isWorkingFilter(level, sidePos)) {
                return true;
            }
        }
        return false;
    }

    private static boolean isWorkingFilter(ServerLevel level, BlockPos pos) {
        return level.getBlockEntity(pos) instanceof FilterFrame.BlockTile tile && tile.isActive();
    }

    /** One scan over the shuffled cells, stops at the first delivered cloud or after too many failures. */
    private static final class Attempt {
        private final ServerLevel level;
        private final BlockPos pumpPos;
        private final ScanVolume volume;
        private int failedCandidates;
        private boolean succeeded;

        private Attempt(ServerLevel level, BlockPos pumpPos, ScanVolume volume) {
            this.level = level;
            this.pumpPos = pumpPos;
            this.volume = volume;
        }

        /** @return true to stop the scan */
        private boolean visit(BlockPos.MutableBlockPos cursor) {
            BlockState state = volume.stateAt(cursor);
            if (state == null || !(state.getBlock() instanceof AbstractGas gas)) {
                return false;
            }
            int amount = gas.getCarriedPollutionAmount(state);
            if (amount <= 0) {
                return false;
            }

            Transfer transfer = new Transfer(level, pumpPos, cursor.immutable(), state, gas, amount);
            succeeded = deliverToFilter(transfer) || releaseIntoOpenAir(transfer);
            if (!succeeded) {
                failedCandidates++;
            }
            return succeeded || failedCandidates >= MAX_FAILED_CANDIDATES;
        }
    }

    private static boolean deliverToFilter(Transfer transfer) {
        RandomSource random = transfer.level().getRandom();
        int firstSide = random.nextInt(HORIZONTAL_SIDES.length);
        for (int step = 0; step < HORIZONTAL_SIDES.length; step++) {
            Direction side = HORIZONTAL_SIDES[(firstSide + step) % HORIZONTAL_SIDES.length];
            if (tryFillFilterAt(transfer, transfer.pumpPos().relative(side))) {
                return true;
            }
        }
        return false;
    }

    private static boolean tryFillFilterAt(Transfer transfer, BlockPos filterPos) {
        ServerLevel level = transfer.level();
        if (!(level.getBlockState(filterPos).getBlock() instanceof FilterFrame filterFrame)) {
            return false;
        }
        if (!(level.getBlockEntity(filterPos) instanceof FilterFrame.BlockTile filterTile) || !filterTile.isActive()) {
            return false;
        }
        int freeSpace = filterFrame.getContent(filterTile).getFreeSpaceFor(transfer.pollutant());
        if (freeSpace < transfer.amount()) {
            return false;
        }

        PumpPollutantSuckedEvent.Pre event = postPre(transfer, filterPos, Destination.FILTER_FRAME);
        if (event.isCanceled()) {
            return false;
        }

        int requested = Math.min(event.getAmount(), freeSpace);
        int stored = requested > 0 ? filterFrame.fill(filterTile, transfer.pollutant(), requested) : 0;
        if (requested > 0 && stored <= 0) {
            return false;
        }
        completeTransfer(transfer, filterPos, Destination.FILTER_FRAME, stored);
        return true;
    }

    private static boolean releaseIntoOpenAir(Transfer transfer) {
        if (!PumpConfig.RELEASE_INTO_OPEN_AIR.getAsBoolean()) {
            return false;
        }
        if (isBesidePump(transfer.pumpPos(), transfer.sourcePos())) {
            return false;
        }
        ServerLevel level = transfer.level();
        int firstSide = level.getRandom().nextInt(HORIZONTAL_SIDES.length);
        for (int step = 0; step < HORIZONTAL_SIDES.length; step++) {
            Direction side = HORIZONTAL_SIDES[(firstSide + step) % HORIZONTAL_SIDES.length];
            BlockPos outputPos = transfer.pumpPos().relative(side);
            if (!level.isEmptyBlock(outputPos)) {
                continue;
            }
            PumpPollutantSuckedEvent.Pre event = postPre(transfer, outputPos, Destination.OPEN_AIR);
            if (event.isCanceled()) {
                continue;
            }
            level.setBlock(outputPos, transfer.state(), Block.UPDATE_CLIENTS);
            completeTransfer(transfer, outputPos, Destination.OPEN_AIR, transfer.amount());
            return true;
        }
        return false;
    }

    private static boolean isBesidePump(BlockPos pumpPos, BlockPos sourcePos) {
        return sourcePos.getY() == pumpPos.getY() && pumpPos.distManhattan(sourcePos) == 1;
    }

    private static PumpPollutantSuckedEvent.Pre postPre(Transfer transfer, BlockPos destinationPos, Destination destination) {
        return NeoForge.EVENT_BUS.post(new PumpPollutantSuckedEvent.Pre(
                transfer.level(), transfer.pumpPos(), transfer.sourcePos(), destinationPos,
                transfer.state(), destination, transfer.amount()));
    }

    private static void completeTransfer(Transfer transfer, BlockPos destinationPos, Destination destination, int amount) {
        transfer.level().setBlock(transfer.sourcePos(), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
        NeoForge.EVENT_BUS.post(new PumpPollutantSuckedEvent.Post(
                transfer.level(), transfer.pumpPos(), transfer.sourcePos(), destinationPos,
                transfer.state(), destination, amount));
    }
}
