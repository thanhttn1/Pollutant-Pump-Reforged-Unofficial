/*
 * Pollutant Pump Reforged Unofficial
 * Copyright (C) 2026 thanhtnt2
 * SPDX-License-Identifier: GPL-3.0-only
 */
package thanhttn1.pollutantpump.reforged.integration.compat.jade;

import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import snownee.jade.api.BlockAccessor;
import snownee.jade.api.IServerDataProvider;
import thanhttn1.pollutantpump.reforged.api.PollutantPumpApi;
import thanhttn1.pollutantpump.reforged.api.capability.IPumpStatus;
import thanhttn1.pollutantpump.reforged.api.capability.PumpCapabilities;
import thanhttn1.pollutantpump.reforged.core.config.PumpConfig;
import thanhttn1.pollutantpump.reforged.core.pollution.PollutantSuction;

public enum PumpServerDataProvider implements IServerDataProvider<BlockAccessor> {
    INSTANCE;

    static final ResourceLocation UID =
            ResourceLocation.fromNamespaceAndPath(PollutantPumpApi.MOD_ID, "pump_status");

    static final int MAX_DISPLAYED_BRANCH_HEADS = 5;

    static final String KEY_STATE = "OperationState";
    static final String KEY_TOWER_TOP = "TowerTop";
    static final String KEY_HORIZONTAL_RANGE = "HorizontalRange";
    static final String KEY_VERTICAL_RANGE = "VerticalRange";
    static final String KEY_ENERGY_PER_OPERATION = "EnergyPerOperation";
    static final String KEY_BRANCH_COUNT = "BranchCount";
    static final String KEY_BRANCH_TRUNCATED = "BranchTruncated";
    static final String KEY_MAX_BRANCH_COST = "MaxBranchCost";
    static final String KEY_BRANCH_HEADS = "BranchHeads";
    static final String KEY_DESTINATIONS = "Destinations";
    static final String KEY_DEST_KIND = "Kind";
    static final String KEY_DEST_READY = "Ready";
    static final String KEY_DEST_FILL = "Fill";
    static final String KEY_OPEN_AIR_ALLOWED = "OpenAirAllowed";

    @Override
    public boolean shouldRequestData(BlockAccessor accessor) {
        return accessor.getLevel().getCapability(PumpCapabilities.PUMP_STATUS, accessor.getPosition()) != null;
    }

    @Override
    public void appendServerData(CompoundTag data, BlockAccessor accessor) {
        IPumpStatus status = accessor.getLevel().getCapability(PumpCapabilities.PUMP_STATUS, accessor.getPosition());
        if (status == null) {
            return;
        }
        data.putString(KEY_STATE, status.getOperationState().name());
        status.getTowerTop().map(BlockPos::asLong).ifPresent(packed -> data.putLong(KEY_TOWER_TOP, packed));
        data.putInt(KEY_HORIZONTAL_RANGE, status.getHorizontalRadius());
        data.putInt(KEY_VERTICAL_RANGE, status.getVerticalRange());
        data.putInt(KEY_ENERGY_PER_OPERATION, status.getEnergyPerOperation());
        data.putInt(KEY_BRANCH_COUNT, status.getBranchHeadCount());
        data.putBoolean(KEY_BRANCH_TRUNCATED, status.isBranchNetworkTruncated());
        data.putInt(KEY_MAX_BRANCH_COST, status.getMaxBranchEnergyCost());

        List<BlockPos> heads = status.getBranchHeads();
        if (!heads.isEmpty()) {
            int count = Math.min(heads.size(), MAX_DISPLAYED_BRANCH_HEADS);
            long[] packed = new long[count];
            for (int i = 0; i < count; i++) {
                packed[i] = heads.get(i).asLong();
            }
            data.putLongArray(KEY_BRANCH_HEADS, packed);
        }

        data.putBoolean(KEY_OPEN_AIR_ALLOWED, PumpConfig.RELEASE_INTO_OPEN_AIR.getAsBoolean());
        if (accessor.getLevel() instanceof ServerLevel serverLevel) {
            List<PollutantSuction.DestinationSummary> destinations =
                    PollutantSuction.summarizeDestinations(serverLevel, accessor.getPosition());
            ListTag destList = new ListTag();
            for (PollutantSuction.DestinationSummary summary : destinations) {
                CompoundTag entry = new CompoundTag();
                entry.putString(KEY_DEST_KIND, summary.kind().name());
                entry.putBoolean(KEY_DEST_READY, summary.ready());
                entry.putInt(KEY_DEST_FILL, summary.fillPercent());
                destList.add(entry);
            }
            data.put(KEY_DESTINATIONS, destList);
        }
    }

    @Override
    public ResourceLocation getUid() {
        return UID;
    }
}
