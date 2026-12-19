/*
 * Pollutant Pump Reforged Unofficial
 * Copyright (C) 2026 thanhtnt2
 *
 * Derived from "Pollutant Pump" by bright_spark (https://github.com/thebrightspark/PollutantPump), GPLv3.
 * Modified: ported from Kotlin/Forge 1.16.5 to Java 21/NeoForge 1.21.1 (2026-10-19).
 * Modified: branch pipe and dependency check options (2026-11-02, 1.1.0).
 * Modified: v2.0.0 options and client-synced branch setting (2026-12-19, 2.0.0).
 *
 * SPDX-License-Identifier: GPL-3.0-only
 */
package thanhttn1.pollutantpump.reforged.core.config;

import java.util.List;

import net.minecraft.resources.ResourceLocation;
import net.neoforged.fml.util.thread.EffectiveSide;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.server.ServerLifecycleHooks;
import thanhttn1.pollutantpump.reforged.core.network.ClientSyncedConfig;
import thanhttn1.pollutantpump.reforged.core.tower.BranchGraph;

public final class PumpConfig {

    private static final ModConfigSpec.Builder BUILDER = new ModConfigSpec.Builder();

    public static final ModConfigSpec.IntValue PUMP_RADIUS = BUILDER
            .comment("Horizontal radius (X/Z) around each suction head from which pollution is sucked")
            .defineInRange("pumpRadius", 5, 1, 16);

    public static final ModConfigSpec.IntValue PUMP_HEIGHT_RANGE = BUILDER
            .comment("Vertical range (Y) above and below each suction head from which pollution is sucked")
            .defineInRange("pumpHeightRange", 1, 0, 8);

    public static final ModConfigSpec.IntValue WORK_INTERVAL_TICKS = BUILDER
            .comment("Ticks between two suction attempts (20 ticks = 1 second)")
            .defineInRange("workIntervalTicks", 60, 1, 24_000);

    public static final ModConfigSpec.IntValue MAX_IDLE_INTERVAL_TICKS = BUILDER
            .comment("Maximum ticks between attempts after repeated empty scans; set equal to workIntervalTicks to disable backoff")
            .defineInRange("maxIdleIntervalTicks", 240, 1, 72_000);

    public static final ModConfigSpec.IntValue ENERGY_PER_OPERATION = BUILDER
            .comment("Forge Energy consumed each time the pump sucks one cloud of pollution")
            .defineInRange("energyPerOperation", 40, 0, Integer.MAX_VALUE);

    public static final ModConfigSpec.IntValue ENERGY_CAPACITY = BUILDER
            .comment("Maximum Forge Energy the pump can store")
            .defineInRange("energyCapacity", 1_000, 1, Integer.MAX_VALUE);

    public static final ModConfigSpec.BooleanValue KEEP_ENERGY_WHEN_BROKEN = BUILDER
            .comment("If true, the dropped pump item stores its energy and restores it when placed")
            .define("keepEnergyWhenBroken", false);

    public static final ModConfigSpec.BooleanValue RELEASE_INTO_OPEN_AIR = BUILDER
            .comment("If true, pollution with no accepting destination is released into an empty block beside the pump")
            .define("releaseIntoOpenAir", true);

    public static final ModConfigSpec.BooleanValue BRANCH_PIPES_ENABLED = BUILDER
            .comment("If true, pipes linked sideways form branch arms whose open ends also suck pollution at a higher energy cost")
            .define("branchPipesEnabled", true);

    public static final ModConfigSpec.IntValue MAX_BRANCH_PIPES = BUILDER
            .comment("Maximum branch pipes (excluding the vertical tower) scanned per pump")
            .defineInRange("maxBranchPipes", 64, 1, 512);

    public static final ModConfigSpec.IntValue BRANCH_ENERGY_PERCENT = BUILDER
            .comment("Energy cost at the nearest branch head, as a percentage of energyPerOperation (200 = 2x)")
            .defineInRange("branchEnergyPercent", 200, 100, 10_000);

    public static final ModConfigSpec.IntValue BRANCH_ENERGY_PERCENT_PER_PIPE = BUILDER
            .comment("Additional percentage of energyPerOperation per extra branch pipe away from the tower")
            .defineInRange("branchEnergyPercentPerPipe", 10, 0, 1_000);

    public static final ModConfigSpec.BooleanValue STRICT_DEPENDENCY_CHECK = BUILDER
            .comment("If true, startup fails cleanly if Pollution of the Realms changes a required method; if false, logs an error and disables suction")
            .define("strictDependencyCheck", true);

    public static final ModConfigSpec.BooleanValue SUCK_MOVING_GAS_ENTITIES = BUILDER
            .comment("If true, pumps also capture moving AdPother gas entities when no stationary gas block is found")
            .define("suckMovingGasEntities", true);

    public static final ModConfigSpec.BooleanValue REDSTONE_CONTROL_ENABLED = BUILDER
            .comment("If true, a redstone signal pauses the pump")
            .define("redstoneControlEnabled", true);

    public static final ModConfigSpec.IntValue BRANCH_ANTI_STARVATION_LIMIT = BUILDER
            .comment("Max consecutive trunk suctions before reserving energy for an unaffordable branch head (0 disables reservation)")
            .defineInRange("branchAntiStarvationLimit", 4, 0, 64);

    public static final ModConfigSpec.BooleanValue MEKANISM_COMPAT_ENABLED = BUILDER
            .comment("If true and Mekanism is installed, pumps can output captured pollutants into adjacent Mekanism chemical handlers")
            .define("mekanismCompatEnabled", true);

    public static final ModConfigSpec.IntValue MEKANISM_SULFUR_MB_PER_UNIT = BUILDER
            .comment("Millibuckets of Mekanism sulfur dioxide produced per unit of AdPother sulfur")
            .defineInRange("mekanismSulfurMbPerUnit", 25, 1, 1_000);

    public static final ModConfigSpec.IntValue MEKANISM_CARBON_MB_PER_UNIT = BUILDER
            .comment("Millibuckets of Mekanism carbon produced per unit of AdPother carbon")
            .defineInRange("mekanismCarbonMbPerUnit", 5, 1, 1_000);

    public static final ModConfigSpec.ConfigValue<List<? extends String>> MEKANISM_CUSTOM_MAPPINGS = BUILDER
            .comment("Custom pollutant-to-Mekanism chemical mappings in 'pollutant_id=chemical_id=mb' format, e.g. 'adpother:sulfur=mekanism:sulfur_dioxide=25'")
            .defineListAllowEmpty(
                    "mekanismCustomMappings",
                    List.<String>of(),
                    () -> "adpother:sulfur=mekanism:sulfur_dioxide=25",
                    PumpConfig::isValidMekanismMapping);

    public static final ModConfigSpec SPEC = BUILDER.build();

    private PumpConfig() {
    }

    public static int effectiveEnergyPerOperation() {
        return Math.min(ENERGY_PER_OPERATION.getAsInt(), ENERGY_CAPACITY.getAsInt());
    }

    public static int branchEnergyPerOperation(int pipeCount) {
        return BranchGraph.branchCost(effectiveEnergyPerOperation(), ENERGY_CAPACITY.getAsInt(),
                BRANCH_ENERGY_PERCENT.getAsInt(), BRANCH_ENERGY_PERCENT_PER_PIPE.getAsInt(), pipeCount);
    }

    public static boolean isBranchPipesEnabledEffective() {
        return isBranchPipesEnabledEffective(EffectiveSide.get().isClient());
    }

    public static boolean isBranchPipesEnabledEffective(boolean clientSide) {
        // only trust synced state on a remote client; singleplayer/server always read local config directly
        if (clientSide && ServerLifecycleHooks.getCurrentServer() == null) {
            Boolean synced = ClientSyncedConfig.branchPipesEnabled();
            if (synced != null) {
                return synced;
            }
        }
        return SPEC.isLoaded() ? BRANCH_PIPES_ENABLED.getAsBoolean() : BRANCH_PIPES_ENABLED.getDefault();
    }

    public static boolean isValidMekanismMapping(Object raw) {
        if (!(raw instanceof String entry)) {
            return false;
        }
        String[] parts = entry.split("=", -1);
        if (parts.length != 3) {
            return false;
        }
        String pollutant = parts[0].trim();
        String chemical = parts[1].trim();
        String mbText = parts[2].trim();
        if (pollutant.indexOf(':') <= 0 || chemical.indexOf(':') <= 0) {
            return false;
        }
        if (ResourceLocation.tryParse(pollutant) == null || ResourceLocation.tryParse(chemical) == null) {
            return false;
        }
        try {
            return Integer.parseInt(mbText) > 0;
        } catch (NumberFormatException e) {
            return false;
        }
    }
}
