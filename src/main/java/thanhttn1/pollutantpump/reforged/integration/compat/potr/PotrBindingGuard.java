/*
 * Pollutant Pump Reforged Unofficial
 * Copyright (C) 2026 thanhtnt2
 *
 * Added in 1.1.0 (2026-11-02): startup check of the Pollution of the Realms members this mod calls.
 * Modified: exact signatures instead of name and parameter count (2026-12-05, 1.1.2).
 *
 * SPDX-License-Identifier: GPL-3.0-only
 */
package thanhttn1.pollutantpump.reforged.integration.compat.potr;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

import org.slf4j.Logger;

import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.fml.ModList;

/**
 * Pollution of the Realms (mod id {@code adpother}) has no public API and our version range is open ended. If it
 * renames or changes a method we call, the JVM throws a NoSuchMethodError in the middle of a pump tick. This looks
 * the members up while the game is still loading, with their exact parameter and return types (that is what the JVM
 * links against), so a mismatch is reported once, early and readably.
 *
 * <p>Only reflection by name is used and no class gets initialised, so the check can't fail with a linkage error of
 * its own.
 */
public final class PotrBindingGuard {

    private static final String POTR_MOD_ID = "adpother";
    private static final String BLOCKS = "com.endertech.minecraft.mods.adpother.blocks.";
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

        if (gas != null) {
            requireMethod(gas, "getCarriedPollutionAmount", int.class, problems, BlockState.class);
        }
        if (pollutant != null && filterFrame != null && blockTile != null && content != null) {
            requireMethod(filterFrame, "fill", int.class, problems, blockTile, pollutant, int.class);
            requireMethod(filterFrame, "getContent", content, problems, blockTile);
            requireMethod(content, "getFreeSpaceFor", int.class, problems, pollutant);
            requireMethod(blockTile, "isActive", boolean.class, problems);
        }

        if (problems.isEmpty()) {
            logger.debug("Pollution of the Realms {} has everything this mod calls", version);
            return true;
        }
        String message = "Pollution of the Realms " + version + " doesn't match this build of Pollutant Pump: "
                + String.join("; ", problems) + ". Use a Pollutant Pump build made for that version"
                + " (or set strictDependencyCheck=false in the config and accept that pumps may crash).";
        if (strict) {
            throw new IllegalStateException(message);
        }
        logger.error(message);
        return false;
    }

    private static Class<?> load(ClassLoader loader, String name, List<String> problems) {
        try {
            return Class.forName(name, false, loader);
        } catch (ClassNotFoundException | LinkageError e) {
            problems.add("class " + name + " is missing");
            return null;
        }
    }

    private static void requireMethod(Class<?> owner, String name, Class<?> returnType, List<String> problems,
                                      Class<?>... parameterTypes) {
        String signature = returnType.getSimpleName() + " " + owner.getSimpleName() + "." + name + "("
                + Arrays.stream(parameterTypes).map(Class::getSimpleName).collect(Collectors.joining(", ")) + ")";
        try {
            Method method = owner.getMethod(name, parameterTypes);
            if (method.getReturnType() != returnType) {
                problems.add(signature + " returns " + method.getReturnType().getSimpleName() + " now");
            }
        } catch (NoSuchMethodException | LinkageError e) {
            problems.add(signature + " is missing");
        }
    }
}
