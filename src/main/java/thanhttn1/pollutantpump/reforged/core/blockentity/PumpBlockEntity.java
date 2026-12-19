/*
 * Pollutant Pump Reforged Unofficial
 * Copyright (C) 2026 thanhtnt2
 *
 * Derived from "Pollutant Pump" by bright_spark (https://github.com/thebrightspark/PollutantPump), GPLv3.
 * Modified: ported from Kotlin/Forge 1.16.5 to Java 21/NeoForge 1.21.1 (2026-10-19).
 * Modified: suction rotates over the tower top and branch pipe ends (2026-11-02, 1.1.0).
 * Modified: smart head scheduling, redstone/comparator, immediate chunk persistence, IPumpStatus v2 (2026-12-19, 2.0.0).
 *
 * SPDX-License-Identifier: GPL-3.0-only
 */
package thanhttn1.pollutantpump.reforged.core.blockentity;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

import org.jetbrains.annotations.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.energy.IEnergyStorage;
import thanhttn1.pollutantpump.reforged.api.capability.IPumpStatus;
import thanhttn1.pollutantpump.reforged.core.block.PumpBlock;
import thanhttn1.pollutantpump.reforged.core.config.PumpConfig;
import thanhttn1.pollutantpump.reforged.core.energy.PumpEnergyStorage;
import thanhttn1.pollutantpump.reforged.core.pollution.PollutantSuction;
import thanhttn1.pollutantpump.reforged.core.registry.ModBlockEntities;
import thanhttn1.pollutantpump.reforged.core.registry.ModDataComponents;
import thanhttn1.pollutantpump.reforged.core.tower.BranchNetwork;
import thanhttn1.pollutantpump.reforged.core.tower.HeadRotation;
import thanhttn1.pollutantpump.reforged.core.tower.PipeTower;

public class PumpBlockEntity extends BlockEntity implements IPumpStatus {

    private static final String ENERGY_TAG_KEY = "Energy";
    private static final int TOWER_RECHECK_INTERVAL_TICKS = 100;
    private static final int POWERED_STATE_MIN_HOLD_TICKS = 20;
    private static final int FAN_STOP_GRACE_TICKS = 100;
    private static final int MAX_IDLE_DOUBLINGS = 6;

    private final PumpEnergyStorage energyStorage = new PumpEnergyStorage(this::markEnergyDirty);
    private final int towerRecheckOffsetTicks;
    private final HeadRotation headRotation = new HeadRotation();

    @Nullable
    private BlockPos towerTop;
    private boolean towerDirty = true;
    private boolean energyUnsaved;
    private boolean workScheduled;
    private boolean wasActive;
    private boolean outputsBlocked;
    private boolean branchNetworkTruncated;
    private int idleDoublings;
    private int maxBranchPipeCount;
    private int lastComparatorLevel = -1;
    private BranchNetwork.Head[] branchHeads = BranchNetwork.NO_HEADS;
    private List<BlockPos> branchHeadPositions = List.of();
    private long nextWorkGameTime;
    private long lastWorkingGameTime = Long.MIN_VALUE / 2;
    private long nextPoweredChangeGameTime;

    public PumpBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.PUMP.get(), pos, state);
        // Mth.getSeed breaks BlockPos.hashCode clustering across regular factory grids
        this.towerRecheckOffsetTicks = Math.floorMod(Mth.getSeed(pos), TOWER_RECHECK_INTERVAL_TICKS);
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, PumpBlockEntity pump) {
        if (level instanceof ServerLevel serverLevel) {
            pump.tickServer(serverLevel);
        }
    }

    private void tickServer(ServerLevel level) {
        long gameTime = level.getGameTime();
        refreshTowerIfNeeded(level, gameTime);

        BlockPos top = towerTop;
        boolean redstonePaused = isRedstonePaused(level);
        boolean active = !redstonePaused && top != null && hasEnergyForOperation();

        if (active && !outputsBlocked) {
            lastWorkingGameTime = gameTime;
        }
        boolean fanSpinning = !redstonePaused && top != null && !outputsBlocked
                && (active || gameTime - lastWorkingGameTime < FAN_STOP_GRACE_TICKS);
        updatePoweredState(level, gameTime, fanSpinning);

        if (!active) {
            wasActive = false;
            return;
        }

        if (!workScheduled) {
            scheduleFirstOperation(level, gameTime);
        } else if (!wasActive && gameTime > nextWorkGameTime) {
            // re-jitter after power/redstone outage so pumps don't phase-lock on the same tick
            nextWorkGameTime = gameTime + level.getRandom().nextInt(Math.max(1, PumpConfig.WORK_INTERVAL_TICKS.getAsInt()));
        } else {
            long maxAllowed = gameTime + maxConfiguredDelay();
            if (nextWorkGameTime > maxAllowed) {
                nextWorkGameTime = maxAllowed;
            }
        }
        wasActive = true;

        if (gameTime >= nextWorkGameTime) {
            runOperation(level, gameTime, top);
        }
    }

    private void scheduleFirstOperation(ServerLevel level, long gameTime) {
        nextWorkGameTime = gameTime + level.getRandom().nextInt(Math.max(1, PumpConfig.WORK_INTERVAL_TICKS.getAsInt()));
        workScheduled = true;
    }

    private void runOperation(ServerLevel level, long gameTime, BlockPos top) {
        PollutantSuction.Destinations destinations = PollutantSuction.resolveDestinations(level, worldPosition);
        if (destinations.availability() == PollutantSuction.DestinationAvailability.BLOCKED) {
            outputsBlocked = true;
            if (idleDoublings < MAX_IDLE_DOUBLINGS) {
                idleDoublings++;
            }
            nextWorkGameTime = gameTime + nextOperationDelay();
            return;
        }
        outputsBlocked = false;

        BranchNetwork.Head[] heads = branchHeads;
        int slots = heads.length + 1;
        int baseCost = PumpConfig.effectiveEnergyPerOperation();
        int capacity = energyStorage.getMaxEnergyStored();
        int antiStarvation = PumpConfig.BRANCH_ANTI_STARVATION_LIMIT.getAsInt();

        HeadRotation.Outcome outcome = headRotation.runAttempt(
                slots,
                energyStorage.getEnergyStored(),
                capacity,
                antiStarvation,
                slot -> slot == 0 ? baseCost : PumpConfig.branchEnergyPerOperation(heads[slot - 1].pipeCount()),
                (slot, cost) -> {
                    boolean branch = slot > 0;
                    BlockPos headPos = branch ? heads[slot - 1].pos() : top;
                    return PollutantSuction.suckOnePollutant(
                            level, worldPosition, headPos, branch, destinations,
                            () -> energyStorage.consume(cost));
                });

        if (outcome == HeadRotation.Outcome.SUCCEEDED) {
            idleDoublings = 0;
        } else if (outcome == HeadRotation.Outcome.ALL_EMPTY && idleDoublings < MAX_IDLE_DOUBLINGS) {
            idleDoublings++;
        }

        int delay = outcome == HeadRotation.Outcome.RESERVED_FOR_BRANCH
                ? PumpConfig.WORK_INTERVAL_TICKS.getAsInt()
                : nextOperationDelay();
        nextWorkGameTime = gameTime + delay;
    }

    private int nextOperationDelay() {
        int baseInterval = PumpConfig.WORK_INTERVAL_TICKS.getAsInt();
        int ceiling = maxConfiguredDelay();
        return (int) Math.min((long) baseInterval << idleDoublings, ceiling);
    }

    private int maxConfiguredDelay() {
        int baseInterval = PumpConfig.WORK_INTERVAL_TICKS.getAsInt();
        return Math.max(baseInterval, PumpConfig.MAX_IDLE_INTERVAL_TICKS.getAsInt());
    }

    private void refreshTowerIfNeeded(ServerLevel level, long gameTime) {
        boolean periodicRecheck = (gameTime + towerRecheckOffsetTicks) % TOWER_RECHECK_INTERVAL_TICKS == 0;
        if (!towerDirty && !periodicRecheck) {
            return;
        }
        BlockPos oldTop = this.towerTop;
        BranchNetwork.Head[] oldHeads = this.branchHeads;
        boolean oldTruncated = this.branchNetworkTruncated;

        BlockPos newTop = PipeTower.findTop(level, worldPosition);
        BranchNetwork.Discovery discovery = newTop == null
                ? BranchNetwork.Discovery.EMPTY
                : BranchNetwork.discoverHeads(level, worldPosition, newTop);

        this.towerTop = newTop;
        this.branchHeads = discovery.heads();
        this.branchNetworkTruncated = discovery.truncated();
        this.branchHeadPositions = buildBranchHeadPositions(this.branchHeads);
        this.maxBranchPipeCount = computeMaxBranchPipeCount(this.branchHeads);
        this.towerDirty = false;

        if (!Objects.equals(oldTop, newTop)
                || !Arrays.equals(oldHeads, this.branchHeads)
                || oldTruncated != this.branchNetworkTruncated) {
            this.idleDoublings = 0;
            this.headRotation.reset();
            this.workScheduled = false;
        }
    }

    private static List<BlockPos> buildBranchHeadPositions(BranchNetwork.Head[] heads) {
        if (heads.length == 0) {
            return List.of();
        }
        List<BlockPos> positions = new ArrayList<>(heads.length);
        for (BranchNetwork.Head head : heads) {
            positions.add(head.pos());
        }
        return Collections.unmodifiableList(positions);
    }

    private static int computeMaxBranchPipeCount(BranchNetwork.Head[] heads) {
        int max = 0;
        for (BranchNetwork.Head head : heads) {
            if (head.pipeCount() > max) {
                max = head.pipeCount();
            }
        }
        return max;
    }

    private boolean isRedstonePaused(Level level) {
        return PumpConfig.REDSTONE_CONTROL_ENABLED.getAsBoolean() && level.hasNeighborSignal(worldPosition);
    }

    private void updatePoweredState(ServerLevel level, long gameTime, boolean fanSpinning) {
        BlockState state = getBlockState();
        if (state.getValue(PumpBlock.POWERED) == fanSpinning || gameTime < nextPoweredChangeGameTime) {
            return;
        }
        nextPoweredChangeGameTime = gameTime + POWERED_STATE_MIN_HOLD_TICKS;
        // flag 2 so purely visual fan flips don't wake neighbors
        level.setBlock(worldPosition, state.setValue(PumpBlock.POWERED, fanSpinning), Block.UPDATE_CLIENTS);
    }

    private void markEnergyDirty() {
        if (level == null || level.isClientSide) {
            return;
        }
        energyUnsaved = true;
        // O(1) chunk unsaved mark without comparator spam
        level.blockEntityChanged(worldPosition);
        updateComparatorIfChanged();
    }

    private void updateComparatorIfChanged() {
        if (level == null || level.isClientSide) {
            return;
        }
        int signal = getComparatorOutput();
        if (signal != lastComparatorLevel) {
            lastComparatorLevel = signal;
            level.updateNeighbourForOutputSignal(worldPosition, getBlockState().getBlock());
        }
    }

    public int getComparatorOutput() {
        int capacity = energyStorage.getMaxEnergyStored();
        int stored = energyStorage.getEnergyStored();
        if (capacity <= 0 || stored <= 0) {
            return 0;
        }
        return Math.clamp(1 + (int) ((long) stored * 14L / capacity), 1, 15);
    }

    private boolean hasEnergyForOperation() {
        return energyStorage.canConsume(PumpConfig.effectiveEnergyPerOperation());
    }

    public void markTowerDirty() {
        this.towerDirty = true;
        this.idleDoublings = 0;
        this.headRotation.reset();
        this.workScheduled = false;
    }

    public void onNeighborChanged() {
        if (outputsBlocked) {
            outputsBlocked = false;
            idleDoublings = 0;
            workScheduled = false;
        }
    }

    public IEnergyStorage getEnergyStorage() {
        return energyStorage;
    }

    @Override
    public void onChunkUnloaded() {
        flushUnsavedEnergy();
        super.onChunkUnloaded();
    }

    @Override
    public void setRemoved() {
        flushUnsavedEnergy();
        super.setRemoved();
    }

    private void flushUnsavedEnergy() {
        if (energyUnsaved && level != null && !level.isClientSide && level.hasChunkAt(worldPosition)) {
            level.blockEntityChanged(worldPosition);
            energyUnsaved = false;
        }
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putInt(ENERGY_TAG_KEY, energyStorage.getEnergyStored());
        energyUnsaved = false;
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        energyStorage.setStored(tag.getInt(ENERGY_TAG_KEY));
        energyUnsaved = false;
    }

    @Override
    protected void collectImplicitComponents(DataComponentMap.Builder components) {
        super.collectImplicitComponents(components);
        int storedEnergy = energyStorage.getEnergyStored();
        if (PumpConfig.SPEC.isLoaded() && PumpConfig.KEEP_ENERGY_WHEN_BROKEN.getAsBoolean() && storedEnergy > 0) {
            components.set(ModDataComponents.STORED_ENERGY.get(), storedEnergy);
        }
    }

    @Override
    protected void applyImplicitComponents(BlockEntity.DataComponentInput componentInput) {
        super.applyImplicitComponents(componentInput);
        Integer storedEnergy = componentInput.get(ModDataComponents.STORED_ENERGY.get());
        if (storedEnergy != null) {
            energyStorage.setStored(storedEnergy);
        }
    }

    @Override
    public void removeComponentsFromTag(CompoundTag tag) {
        super.removeComponentsFromTag(tag);
        if (PumpConfig.SPEC.isLoaded() && PumpConfig.KEEP_ENERGY_WHEN_BROKEN.getAsBoolean()) {
            tag.remove(ENERGY_TAG_KEY);
        }
    }

    @Override
    public OperationState getOperationState() {
        if (level instanceof ServerLevel serverLevel) {
            if (isRedstonePaused(serverLevel)) {
                return OperationState.PAUSED_REDSTONE;
            }
            if (towerTop == null) {
                return OperationState.NO_TOWER;
            }
            if (!hasEnergyForOperation()) {
                return OperationState.IDLE_NO_POWER;
            }
            boolean blocked = PollutantSuction.checkDestinations(serverLevel, worldPosition)
                    == PollutantSuction.DestinationAvailability.BLOCKED;
            outputsBlocked = blocked;
            return blocked ? OperationState.OUTPUT_BLOCKED : OperationState.WORKING;
        }
        if (towerTop == null) {
            return OperationState.NO_TOWER;
        }
        if (!hasEnergyForOperation()) {
            return OperationState.IDLE_NO_POWER;
        }
        return outputsBlocked ? OperationState.OUTPUT_BLOCKED : OperationState.WORKING;
    }

    @Override
    public Optional<BlockPos> getTowerTop() {
        return Optional.ofNullable(towerTop);
    }

    @Override
    public int getStoredEnergy() {
        return energyStorage.getEnergyStored();
    }

    @Override
    public int getEnergyCapacity() {
        return energyStorage.getMaxEnergyStored();
    }

    @Override
    public int getEnergyPerOperation() {
        return PumpConfig.effectiveEnergyPerOperation();
    }

    @Override
    public int getHorizontalRadius() {
        return PumpConfig.PUMP_RADIUS.getAsInt();
    }

    @Override
    public int getVerticalRange() {
        return PumpConfig.PUMP_HEIGHT_RANGE.getAsInt();
    }

    @Override
    public int getBranchHeadCount() {
        return branchHeads.length;
    }

    @Override
    public List<BlockPos> getBranchHeads() {
        return branchHeadPositions;
    }

    @Override
    public int getMaxBranchEnergyCost() {
        return maxBranchPipeCount > 0 ? PumpConfig.branchEnergyPerOperation(maxBranchPipeCount) : 0;
    }

    @Override
    public boolean isBranchNetworkTruncated() {
        return branchNetworkTruncated;
    }
}
