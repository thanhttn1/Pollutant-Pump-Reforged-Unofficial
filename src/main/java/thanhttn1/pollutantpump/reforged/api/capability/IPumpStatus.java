/*
 * Pollutant Pump Reforged Unofficial - public API
 * Copyright (C) 2026 thanhtnt2
 * SPDX-License-Identifier: GPL-3.0-only
 */
package thanhttn1.pollutantpump.reforged.api.capability;

import java.util.List;
import java.util.Optional;

import net.minecraft.core.BlockPos;

public interface IPumpStatus {

    enum OperationState {
        WORKING,
        IDLE_NO_POWER,
        NO_TOWER,
        OUTPUT_BLOCKED,
        PAUSED_REDSTONE
    }

    OperationState getOperationState();

    default boolean isWorking() {
        return getOperationState() == OperationState.WORKING;
    }

    default boolean isTowerConnected() {
        return getTowerTop().isPresent();
    }

    Optional<BlockPos> getTowerTop();

    int getStoredEnergy();

    int getEnergyCapacity();

    int getEnergyPerOperation();

    int getHorizontalRadius();

    int getVerticalRange();

    int getBranchHeadCount();

    List<BlockPos> getBranchHeads();

    int getMaxBranchEnergyCost();

    boolean isBranchNetworkTruncated();
}
