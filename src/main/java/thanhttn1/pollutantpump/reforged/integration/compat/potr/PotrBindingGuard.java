/*
 * Pollutant Pump Reforged Unofficial
 * Copyright (C) 2026 thanhtnt2
 *
 * Added in 1.1.0 (2026-11-02): startup check of the Pollution of the Realms members this mod calls.
 * Modified: exact signatures instead of name and parameter count (2026-12-05, 1.1.2).
 * Modified: hierarchy checks, non-static checks, partial spend & GasEntity signatures (2026-12-19, 2.0.0).
 *
 * SPDX-License-Identifier: GPL-3.0-only
 */
package thanhttn1.pollutantpump.reforged.integration.compat.potr;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

import org.slf4j.Logger;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.fml.ModList;

public final class PotrBindingGuard {

    private static final String POTR_MOD_ID = "adpother";
    private static final String BLOCKS = "com.endertech.minecraft.mods.adpother.blocks.";
    private static final String ENTITIES = "com.endertech.minecraft.mods.adpother.entities.";
    private static final String POLLUTION = "com.endertech.minecraft.mods.adpother.pollution.";

    private PotrBindingGuard() {
    }

    public static boolean verify(Logger logger, boolean strict) {
        String version = ModList.get().getModContainerById(POTR_MOD_ID)
                .map(container -> container.getModInfo().getVersion().toString()).orElse("unknown");
        List<String> problems = new ArrayList<>();
        ClassLoader loader = PotrBindingGuard.class.getClassLoader();

        Class<?> pollutant = load(loader, BLOCKS + "Pollutant", problems);
        Class<?> gas = load(loader, BLOCKS + "AbstractGas", problems);
        Class<?> filterFrame = load(loader, BLOCKS + "FilterFrame", problems);
        Class<?> blockTile = load(loader, BLOCKS + "FilterFrame$BlockTile", problems);
        Class<?> content = load(loader, POLLUTION + "IStorage$Content", problems);
        Class<?> gasEntity = load(loader, ENTITIES + "GasEntity", problems);

        if (pollutant != null && gas != null) {
            requireAssignable(pollutant, gas, problems);
        }
        if (gas != null) {
            requireAssignable(Block.class, gas, problems);
            requireInstanceMethod(gas, "getCarriedPollutionAmount", int.class, problems, BlockState.class);
        }
        if (pollutant != null) {
            requireInstanceMethod(pollutant, "spend", int.class, problems,
                    LevelAccessor.class, BlockPos.class, int.class);
            requireInstanceMethod(pollutant, "pump", int.class, problems,
                    LevelAccessor.class, BlockPos.class, int.class);
        }
        if (filterFrame != null) {
            requireAssignable(Block.class, filterFrame, problems);
            requireInstanceMethod(filterFrame, "isActive", boolean.class, problems, BlockGetter.class, BlockPos.class);
        }
        if (blockTile != null) {
            requireAssignable(BlockEntity.class, blockTile, problems);
            requireInstanceMethod(blockTile, "isActive", boolean.class, problems);
        }
        if (content != null) {
            requireInstanceMethod(content, "getCapacity", int.class, problems);
            requireInstanceMethod(content, "getHighestFullness", int.class, problems);
        }
        if (pollutant != null && filterFrame != null && blockTile != null && content != null) {
            requireInstanceMethod(filterFrame, "fill", int.class, problems, blockTile, pollutant, int.class);
            requireInstanceMethod(filterFrame, "getContent", content, problems, blockTile);
            requireInstanceMethod(content, "getFreeSpaceFor", int.class, problems, pollutant);
        }
        if (gasEntity != null) {
            requireAssignable(Entity.class, gasEntity, problems);
            requireInstanceMethod(gasEntity, "getPollutant", Optional.class, problems);
            requireInstanceMethod(gasEntity, "getPollutionAmount", int.class, problems);
            requireInstanceMethod(gasEntity, "spend", boolean.class, problems);
        }

        if (problems.isEmpty()) {
            logger.debug("Pollution of the Realms {} has everything this mod calls", version);
            return true;
        }
        String message = "Pollution of the Realms " + version + " doesn't match this build of Pollutant Pump: "
                + String.join("; ", problems) + ". Use a Pollutant Pump build made for that version"
                + " (or set strictDependencyCheck=false in the config to disable suction safely).";
        if (strict) {
            throw new IllegalStateException(message);
        }
        logger.error(message);
        return false;
    }

    private static Class<?> load(ClassLoader loader, String name, List<String> problems) {
        try {
            // initialize=false avoids triggering clinit during verification
            return Class.forName(name, false, loader);
        } catch (ClassNotFoundException | LinkageError e) {
            problems.add("class " + name + " is missing");
            return null;
        }
    }

    private static void requireAssignable(Class<?> expectedSuper, Class<?> sub, List<String> problems) {
        if (!expectedSuper.isAssignableFrom(sub)) {
            problems.add(sub.getSimpleName() + " does not extend " + expectedSuper.getSimpleName());
        }
    }

    private static void requireInstanceMethod(Class<?> owner, String name, Class<?> returnType, List<String> problems,
                                              Class<?>... parameterTypes) {
        String signature = returnType.getSimpleName() + " " + owner.getSimpleName() + "." + name + "("
                + Arrays.stream(parameterTypes).map(Class::getSimpleName).collect(Collectors.joining(", ")) + ")";
        try {
            Method method = owner.getMethod(name, parameterTypes);
            if (Modifier.isStatic(method.getModifiers())) {
                problems.add(signature + " is static now");
            } else if (method.getReturnType() != returnType) {
                problems.add(signature + " returns " + method.getReturnType().getSimpleName() + " now");
            }
        } catch (NoSuchMethodException | LinkageError e) {
            problems.add(signature + " is missing");
        }
    }
}
