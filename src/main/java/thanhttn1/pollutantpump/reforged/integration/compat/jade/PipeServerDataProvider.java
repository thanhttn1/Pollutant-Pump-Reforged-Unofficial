/*
 * Pollutant Pump Reforged Unofficial
 * Copyright (C) 2026 thanhtnt2
 * SPDX-License-Identifier: GPL-3.0-only
 */
package thanhttn1.pollutantpump.reforged.integration.compat.jade;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import snownee.jade.api.BlockAccessor;
import snownee.jade.api.IServerDataProvider;
import thanhttn1.pollutantpump.reforged.api.PollutantPumpApi;
import thanhttn1.pollutantpump.reforged.core.tower.BranchNetwork;

public enum PipeServerDataProvider implements IServerDataProvider<BlockAccessor> {
    INSTANCE;

    static final ResourceLocation UID =
            ResourceLocation.fromNamespaceAndPath(PollutantPumpApi.MOD_ID, "pipe_status");

    static final String KEY_ROLE = "PipeRole";
    static final String KEY_PUMP_POS = "PumpPos";
    static final String KEY_BRANCH_PIPES = "BranchPipes";
    static final String KEY_ENERGY_COST = "EnergyCost";

    @Override
    public void appendServerData(CompoundTag data, BlockAccessor accessor) {
        BranchNetwork.PipeNetworkInfo info =
                BranchNetwork.inspectPipe(accessor.getLevel(), accessor.getPosition());
        data.putString(KEY_ROLE, info.role().name());
        if (info.pumpPos() != null) {
            data.putLong(KEY_PUMP_POS, info.pumpPos().asLong());
        }
        data.putInt(KEY_BRANCH_PIPES, info.branchPipeCount());
        data.putInt(KEY_ENERGY_COST, info.energyCost());
    }

    @Override
    public ResourceLocation getUid() {
        return UID;
    }
}
