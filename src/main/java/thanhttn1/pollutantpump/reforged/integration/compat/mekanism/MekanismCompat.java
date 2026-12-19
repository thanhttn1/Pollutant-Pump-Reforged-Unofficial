/*
 * Pollutant Pump Reforged Unofficial
 * Copyright (C) 2026 thanhtnt2
 * SPDX-License-Identifier: GPL-3.0-only
 */
package thanhttn1.pollutantpump.reforged.integration.compat.mekanism;

import org.jetbrains.annotations.Nullable;

import mekanism.api.Action;
import mekanism.api.IConfigurable;
import mekanism.api.chemical.ChemicalStack;
import mekanism.api.chemical.IChemicalHandler;
import mekanism.common.capabilities.Capabilities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import thanhttn1.pollutantpump.reforged.api.capability.IPollutantDestination;
import thanhttn1.pollutantpump.reforged.api.event.PumpPollutantSuckedEvent;
import thanhttn1.pollutantpump.reforged.core.block.PipeBlock;
import thanhttn1.pollutantpump.reforged.core.block.PumpBlock;
import thanhttn1.pollutantpump.reforged.core.config.PumpConfig;
import thanhttn1.pollutantpump.reforged.core.pollution.PollutantSuction;
import thanhttn1.pollutantpump.reforged.core.registry.ModBlocks;
import thanhttn1.pollutantpump.reforged.core.registry.ModCapabilities;

public final class MekanismCompat {

    private MekanismCompat() {
    }

    public static void register(IEventBus modBus) {
        PollutantSuction.registerDestinationResolver(MekanismCompat::resolveChemicalDestination);
        ModCapabilities.addRegistrar(MekanismCompat::registerConfigurable);
    }

    private static boolean isCompatEnabled() {
        return !PumpConfig.SPEC.isLoaded() || PumpConfig.MEKANISM_COMPAT_ENABLED.getAsBoolean();
    }

    @Nullable
    private static PollutantSuction.ExternalDestination resolveChemicalDestination(
            ServerLevel level, BlockPos destPos, Direction faceOnDest) {
        if (!isCompatEnabled()) {
            return null;
        }
        IChemicalHandler handler = level.getCapability(Capabilities.CHEMICAL.block(), destPos, faceOnDest);
        if (handler == null) {
            return null;
        }
        return new PollutantSuction.ExternalDestination(
                new ChemicalHandlerDestination(handler),
                PumpPollutantSuckedEvent.Destination.CHEMICAL_HANDLER);
    }

    private static void registerConfigurable(RegisterCapabilitiesEvent event) {
        event.registerBlock(Capabilities.CONFIGURABLE,
                (level, pos, state, blockEntity, side) -> isCompatEnabled()
                        ? new PipeConfigurable(level, pos, state, side)
                        : null,
                ModBlocks.PIPE.get());
        event.registerBlock(Capabilities.CONFIGURABLE,
                (level, pos, state, blockEntity, side) -> isCompatEnabled()
                        ? new PumpConfigurable(level, pos, state)
                        : null,
                ModBlocks.PUMP.get());
    }

    private record ChemicalHandlerDestination(IChemicalHandler handler) implements IPollutantDestination {

        @Override
        public boolean acceptsPollutant(ResourceLocation pollutantId) {
            PollutantChemicalMap.Mapping mapping = PollutantChemicalMap.resolve(pollutantId);
            if (mapping == null) {
                return false;
            }
            return handler.insertChemical(
                    new ChemicalStack(mapping.chemical(), mapping.mbPerUnit()), Action.SIMULATE).isEmpty();
        }

        @Override
        public int receivePollutant(ResourceLocation pollutantId, int amount, boolean simulate) {
            if (amount <= 0) {
                return 0;
            }
            PollutantChemicalMap.Mapping mapping = PollutantChemicalMap.resolve(pollutantId);
            if (mapping == null) {
                return 0;
            }
            long totalMb = (long) amount * mapping.mbPerUnit();
            ChemicalStack simRemainder = handler.insertChemical(
                    new ChemicalStack(mapping.chemical(), totalMb), Action.SIMULATE);
            long simAccepted = totalMb - simRemainder.getAmount();
            int wholeUnits = (int) Math.min(amount, simAccepted / mapping.mbPerUnit());
            if (wholeUnits <= 0 || simulate) {
                return wholeUnits;
            }
            // insert only an exact whole-unit multiple so partial mB isn't wasted
            long exactMb = (long) wholeUnits * mapping.mbPerUnit();
            ChemicalStack execRemainder = handler.insertChemical(
                    new ChemicalStack(mapping.chemical(), exactMb), Action.EXECUTE);
            long execAccepted = exactMb - execRemainder.getAmount();
            return (int) Math.min(wholeUnits, execAccepted / mapping.mbPerUnit());
        }

        @Override
        public boolean isReady() {
            for (PollutantChemicalMap.Mapping mapping : PollutantChemicalMap.snapshot().values()) {
                ChemicalStack probe = new ChemicalStack(mapping.chemical(), mapping.mbPerUnit());
                if (handler.insertChemical(probe, Action.SIMULATE).isEmpty()) {
                    return true;
                }
            }
            return false;
        }
    }

    private record PipeConfigurable(Level level, BlockPos pos, BlockState state, @Nullable Direction side)
            implements IConfigurable {

        @Override
        public InteractionResult onRightClick(Player player) {
            if (side == null || side.getAxis().isVertical()) {
                return InteractionResult.PASS;
            }
            return PipeBlock.toggleArm(level, pos, state, side, player)
                    ? InteractionResult.sidedSuccess(level.isClientSide)
                    : InteractionResult.PASS;
        }

        @Override
        public InteractionResult onSneakRightClick(Player player) {
            return PipeBlock.dismantlePipe(level, pos, state, player)
                    ? InteractionResult.sidedSuccess(level.isClientSide)
                    : InteractionResult.PASS;
        }
    }

    private record PumpConfigurable(Level level, BlockPos pos, BlockState state) implements IConfigurable {

        @Override
        public InteractionResult onRightClick(Player player) {
            return PumpBlock.rotatePump(level, pos, state, player)
                    ? InteractionResult.sidedSuccess(level.isClientSide)
                    : InteractionResult.PASS;
        }

        @Override
        public InteractionResult onSneakRightClick(Player player) {
            return PumpBlock.dismantlePump(level, pos, state, player)
                    ? InteractionResult.sidedSuccess(level.isClientSide)
                    : InteractionResult.PASS;
        }
    }
}
