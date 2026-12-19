/*
 * Pollutant Pump Reforged Unofficial
 * Copyright (C) 2026 thanhtnt2
 * SPDX-License-Identifier: GPL-3.0-only
 */
package thanhttn1.pollutantpump.reforged.integration.compat.jade;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import snownee.jade.api.BlockAccessor;
import snownee.jade.api.IBlockComponentProvider;
import snownee.jade.api.ITooltip;
import snownee.jade.api.config.IPluginConfig;
import thanhttn1.pollutantpump.reforged.api.PollutantPumpApi;
import thanhttn1.pollutantpump.reforged.core.tower.BranchNetwork.PipeRole;

import static thanhttn1.pollutantpump.reforged.integration.compat.jade.PipeServerDataProvider.*;

public enum PipeComponentProvider implements IBlockComponentProvider {
    INSTANCE;

    private static final String LANG_PREFIX = PollutantPumpApi.MOD_ID + ".jade.pipe.";

    @Override
    public void appendTooltip(ITooltip tooltip, BlockAccessor accessor, IPluginConfig config) {
        CompoundTag data = accessor.getServerData();
        if (!data.contains(KEY_ROLE, Tag.TAG_STRING)) {
            return;
        }

        PipeRole role = parseRole(data.getString(KEY_ROLE));
        tooltip.add(roleComponent(role));

        int energyCost = data.getInt(KEY_ENERGY_COST);
        if (energyCost > 0 && (role == PipeRole.BRANCH_HEAD || accessor.showDetails())) {
            tooltip.add(Component.translatable(LANG_PREFIX + "cost", energyCost));
        }

        if (accessor.showDetails()) {
            if (data.contains(KEY_PUMP_POS, Tag.TAG_LONG)) {
                BlockPos pumpPos = BlockPos.of(data.getLong(KEY_PUMP_POS));
                tooltip.add(Component.translatable(LANG_PREFIX + "pump", pumpPos.toShortString())
                        .withStyle(ChatFormatting.GRAY));
            }
            int branchPipes = data.getInt(KEY_BRANCH_PIPES);
            if (branchPipes > 0) {
                tooltip.add(Component.translatable(LANG_PREFIX + "branch_distance", branchPipes)
                        .withStyle(ChatFormatting.GRAY));
            }
        }
    }

    private static Component roleComponent(PipeRole role) {
        return switch (role) {
            case TOWER_TOP -> Component.translatable(LANG_PREFIX + "role.tower_top").withStyle(ChatFormatting.GREEN);
            case BRANCH_HEAD -> Component.translatable(LANG_PREFIX + "role.branch_head").withStyle(ChatFormatting.AQUA);
            case TOWER_CONDUIT ->
                    Component.translatable(LANG_PREFIX + "role.tower_conduit").withStyle(ChatFormatting.GRAY);
            case BRANCH_CONDUIT ->
                    Component.translatable(LANG_PREFIX + "role.branch_conduit").withStyle(ChatFormatting.GRAY);
            case UNCONNECTED ->
                    Component.translatable(LANG_PREFIX + "role.unconnected").withStyle(ChatFormatting.DARK_GRAY);
        };
    }

    private static PipeRole parseRole(String raw) {
        try {
            return PipeRole.valueOf(raw);
        } catch (IllegalArgumentException ignored) {
            return PipeRole.UNCONNECTED;
        }
    }

    @Override
    public ResourceLocation getUid() {
        return PipeServerDataProvider.UID;
    }
}
