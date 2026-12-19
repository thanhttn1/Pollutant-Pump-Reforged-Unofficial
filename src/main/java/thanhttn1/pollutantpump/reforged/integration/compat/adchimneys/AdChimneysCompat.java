/*
 * Pollutant Pump Reforged Unofficial
 * Copyright (C) 2026 thanhtnt2
 * SPDX-License-Identifier: GPL-3.0-only
 */
package thanhttn1.pollutantpump.reforged.integration.compat.adchimneys;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.BlockEvent;
import thanhttn1.pollutantpump.reforged.api.tag.PumpTags;
import thanhttn1.pollutantpump.reforged.core.block.PipeBlock;
import thanhttn1.pollutantpump.reforged.core.tower.BranchNetwork;
import thanhttn1.pollutantpump.reforged.core.tower.PipeTower;

public final class AdChimneysCompat {

    private AdChimneysCompat() {
    }

    public static void register(IEventBus modBus) {
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, false,
                BlockEvent.EntityPlaceEvent.class, AdChimneysCompat::onBlockPlaced);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, false,
                BlockEvent.BreakEvent.class, AdChimneysCompat::onBlockBroken);
    }

    private static void onBlockPlaced(BlockEvent.EntityPlaceEvent event) {
        if (event.getLevel() instanceof Level level && !level.isClientSide) {
            notifyIfExternalPipe(level, event.getPos(), event.getPlacedBlock());
        }
    }

    private static void onBlockBroken(BlockEvent.BreakEvent event) {
        if (event.getLevel() instanceof Level level && !level.isClientSide) {
            notifyIfExternalPipe(level, event.getPos(), event.getState());
        }
    }

    private static void notifyIfExternalPipe(Level level, BlockPos pos, BlockState state) {
        if (!state.is(PumpTags.PUMP_PIPES) || state.getBlock() instanceof PipeBlock) {
            return;
        }
        PipeTower.notifyPumpBelow(level, pos);
        BranchNetwork.notifyPumpsAround(level, pos);
    }
}
