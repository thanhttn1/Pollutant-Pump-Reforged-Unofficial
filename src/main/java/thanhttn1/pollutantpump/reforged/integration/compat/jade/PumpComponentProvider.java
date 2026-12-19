/*
 * Pollutant Pump Reforged Unofficial
 * Copyright (C) 2026 thanhtnt2
 * SPDX-License-Identifier: GPL-3.0-only
 */
package thanhttn1.pollutantpump.reforged.integration.compat.jade;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import snownee.jade.api.BlockAccessor;
import snownee.jade.api.IBlockComponentProvider;
import snownee.jade.api.ITooltip;
import snownee.jade.api.config.IPluginConfig;
import thanhttn1.pollutantpump.reforged.api.PollutantPumpApi;
import thanhttn1.pollutantpump.reforged.api.capability.IPumpStatus.OperationState;
import thanhttn1.pollutantpump.reforged.api.event.PumpPollutantSuckedEvent.Destination;

import static thanhttn1.pollutantpump.reforged.integration.compat.jade.PumpServerDataProvider.*;

public enum PumpComponentProvider implements IBlockComponentProvider {
    INSTANCE;

    private static final String LANG_PREFIX = PollutantPumpApi.MOD_ID + ".jade.";

    @Override
    public void appendTooltip(ITooltip tooltip, BlockAccessor accessor, IPluginConfig config) {
        CompoundTag data = accessor.getServerData();
        if (!data.contains(KEY_STATE, Tag.TAG_STRING)) {
            return;
        }

        OperationState state = parseState(data.getString(KEY_STATE));
        tooltip.add(stateComponent(state));

        if (data.contains(KEY_TOWER_TOP, Tag.TAG_LONG)) {
            BlockPos top = BlockPos.of(data.getLong(KEY_TOWER_TOP));
            tooltip.add(Component.translatable(LANG_PREFIX + "tower_top", top.toShortString()));
        }

        tooltip.add(Component.translatable(LANG_PREFIX + "range",
                data.getInt(KEY_HORIZONTAL_RANGE), data.getInt(KEY_VERTICAL_RANGE)));
        tooltip.add(Component.translatable(LANG_PREFIX + "cost", data.getInt(KEY_ENERGY_PER_OPERATION)));

        int branchCount = data.getInt(KEY_BRANCH_COUNT);
        if (branchCount > 0) {
            tooltip.add(Component.translatable(LANG_PREFIX + "branches",
                    branchCount, data.getInt(KEY_MAX_BRANCH_COST)).withStyle(ChatFormatting.AQUA));
        }
        if (data.getBoolean(KEY_BRANCH_TRUNCATED)) {
            tooltip.add(Component.translatable(LANG_PREFIX + "branch_truncated").withStyle(ChatFormatting.GOLD));
        }

        ListTag destinations = data.getList(KEY_DESTINATIONS, Tag.TAG_COMPOUND);
        if (state == OperationState.WORKING && data.getBoolean(KEY_OPEN_AIR_ALLOWED) && !hasReadySink(destinations)) {
            tooltip.add(Component.translatable(LANG_PREFIX + "open_air_warning").withStyle(ChatFormatting.YELLOW));
        }

        if (accessor.showDetails()) {
            appendBranchHeadDetails(tooltip, data, branchCount);
            appendDestinationDetails(tooltip, destinations);
        }
    }

    private static void appendBranchHeadDetails(ITooltip tooltip, CompoundTag data, int totalCount) {
        if (!data.contains(KEY_BRANCH_HEADS, Tag.TAG_LONG_ARRAY)) {
            return;
        }
        long[] heads = data.getLongArray(KEY_BRANCH_HEADS);
        for (long packed : heads) {
            BlockPos pos = BlockPos.of(packed);
            tooltip.add(Component.translatable(LANG_PREFIX + "branch_head", pos.toShortString())
                    .withStyle(ChatFormatting.GRAY));
        }
        if (totalCount > heads.length) {
            tooltip.add(Component.translatable(LANG_PREFIX + "branch_more", totalCount - heads.length)
                    .withStyle(ChatFormatting.DARK_GRAY));
        }
    }

    private static void appendDestinationDetails(ITooltip tooltip, ListTag destinations) {
        for (int i = 0; i < destinations.size(); i++) {
            CompoundTag entry = destinations.getCompound(i);
            Destination kind = parseDestination(entry.getString(KEY_DEST_KIND));
            if (kind == null) {
                continue;
            }
            boolean ready = entry.getBoolean(KEY_DEST_READY);
            int fill = entry.getInt(KEY_DEST_FILL);
            tooltip.add(destinationLine(kind, ready, fill));
        }
    }

    private static Component destinationLine(Destination kind, boolean ready, int fill) {
        return switch (kind) {
            case FILTER_FRAME -> {
                if (!ready) {
                    yield Component.translatable(LANG_PREFIX + "dest.filter_inactive").withStyle(ChatFormatting.RED);
                }
                ChatFormatting color = fill >= 80 ? ChatFormatting.GOLD : ChatFormatting.GREEN;
                yield fill >= 0
                        ? Component.translatable(LANG_PREFIX + "dest.filter_fill", fill).withStyle(color)
                        : Component.translatable(LANG_PREFIX + "dest.filter_ready").withStyle(ChatFormatting.GREEN);
            }
            case CHEMICAL_HANDLER -> ready
                    ? Component.translatable(LANG_PREFIX + "dest.chemical_ready").withStyle(ChatFormatting.AQUA)
                    : Component.translatable(LANG_PREFIX + "dest.chemical_full").withStyle(ChatFormatting.RED);
            case CUSTOM -> ready
                    ? Component.translatable(LANG_PREFIX + "dest.custom_ready").withStyle(ChatFormatting.GREEN)
                    : Component.translatable(LANG_PREFIX + "dest.custom_full").withStyle(ChatFormatting.RED);
            case OPEN_AIR -> Component.translatable(LANG_PREFIX + "dest.open_air").withStyle(ChatFormatting.YELLOW);
        };
    }

    private static boolean hasReadySink(ListTag destinations) {
        for (int i = 0; i < destinations.size(); i++) {
            CompoundTag entry = destinations.getCompound(i);
            Destination kind = parseDestination(entry.getString(KEY_DEST_KIND));
            if (kind != null && kind != Destination.OPEN_AIR && entry.getBoolean(KEY_DEST_READY)) {
                return true;
            }
        }
        return false;
    }

    private static Component stateComponent(OperationState state) {
        return switch (state) {
            case WORKING -> Component.translatable(LANG_PREFIX + "state.working").withStyle(ChatFormatting.GREEN);
            case IDLE_NO_POWER -> Component.translatable(LANG_PREFIX + "state.idle").withStyle(ChatFormatting.GOLD);
            case NO_TOWER -> Component.translatable(LANG_PREFIX + "state.no_tower").withStyle(ChatFormatting.RED);
            case OUTPUT_BLOCKED ->
                    Component.translatable(LANG_PREFIX + "state.output_blocked").withStyle(ChatFormatting.RED);
            case PAUSED_REDSTONE ->
                    Component.translatable(LANG_PREFIX + "state.paused_redstone").withStyle(ChatFormatting.YELLOW);
        };
    }

    private static OperationState parseState(String raw) {
        try {
            return OperationState.valueOf(raw);
        } catch (IllegalArgumentException ignored) {
            return OperationState.NO_TOWER;
        }
    }

    private static Destination parseDestination(String raw) {
        try {
            return Destination.valueOf(raw);
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }

    @Override
    public ResourceLocation getUid() {
        return PumpServerDataProvider.UID;
    }
}
