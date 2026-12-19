/*
 * Pollutant Pump Reforged Unofficial
 * Copyright (C) 2026 thanhtnt2
 *
 * Derived from "Pollutant Pump" by bright_spark (https://github.com/thebrightspark/PollutantPump), GPLv3.
 * Modified: ported from Kotlin/Forge 1.16.5 to Java 21/NeoForge 1.21.1 (2026-10-19).
 * Modified: runs the Pollution of the Realms binding check (2026-11-02, 1.1.0).
 * Modified: preloads only after a successful check (2026-12-05, 1.1.2).
 * Modified: runtime binding health flag, network sync, isolated compat hooks (2026-12-19, 2.0.0).
 *
 * SPDX-License-Identifier: GPL-3.0-only
 */
package thanhttn1.pollutantpump.reforged;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;

import org.slf4j.Logger;

import com.mojang.logging.LogUtils;

import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import thanhttn1.pollutantpump.reforged.api.PollutantPumpApi;
import thanhttn1.pollutantpump.reforged.core.config.PumpConfig;
import thanhttn1.pollutantpump.reforged.core.network.PumpNetwork;
import thanhttn1.pollutantpump.reforged.core.pollution.PollutantSuction;
import thanhttn1.pollutantpump.reforged.core.registry.ModRegistries;
import thanhttn1.pollutantpump.reforged.integration.compat.CompatModule;
import thanhttn1.pollutantpump.reforged.integration.compat.potr.PotrBindingGuard;

@Mod(PollutantPumpReforgedUnofficial.MODID)
public final class PollutantPumpReforgedUnofficial {

    public static final String MODID = PollutantPumpApi.MOD_ID;
    public static final Logger LOGGER = LogUtils.getLogger();

    private static final String MEKANISM_COMPAT_BOOTSTRAP =
            "thanhttn1.pollutantpump.reforged.integration.compat.mekanism.MekanismCompat";
    private static final String ADCHIMNEYS_COMPAT_BOOTSTRAP =
            "thanhttn1.pollutantpump.reforged.integration.compat.adchimneys.AdChimneysCompat";

    private static volatile boolean potrBindingsHealthy = true;

    public PollutantPumpReforgedUnofficial(IEventBus modEventBus, ModContainer modContainer) {
        ModRegistries.register(modEventBus);
        PumpNetwork.register(modEventBus);
        modEventBus.addListener(this::onCommonSetup);
        modContainer.registerConfig(ModConfig.Type.COMMON, PumpConfig.SPEC);
        registerOptionalCompat("mekanism", MEKANISM_COMPAT_BOOTSTRAP, modEventBus);
        registerOptionalCompat("adchimneys", ADCHIMNEYS_COMPAT_BOOTSTRAP, modEventBus);
    }

    public static boolean arePotrBindingsHealthy() {
        return potrBindingsHealthy;
    }

    private void onCommonSetup(FMLCommonSetupEvent event) {
        CompatModule.logActiveModules(LOGGER);
        event.enqueueWork(() -> {
            boolean compatible;
            try {
                compatible = PotrBindingGuard.verify(LOGGER, strictDependencyCheck());
            } catch (RuntimeException e) {
                potrBindingsHealthy = false;
                throw e;
            }
            potrBindingsHealthy = compatible;
            if (compatible) {
                LOGGER.debug("Preloaded {} pump classes", PollutantSuction.preload());
            } else {
                LOGGER.error("Pollutant suction disabled because Pollution of the Realms bindings do not match");
            }
        });
    }

    private static boolean strictDependencyCheck() {
        return !PumpConfig.SPEC.isLoaded() || PumpConfig.STRICT_DEPENDENCY_CHECK.getAsBoolean();
    }

    // reflection keeps optional mod classes off the classloader when those mods aren't installed
    private static void registerOptionalCompat(String modId, String bootstrapClass, IEventBus modEventBus) {
        if (!ModList.get().isLoaded(modId)) {
            return;
        }
        try {
            Class<?> clazz = Class.forName(bootstrapClass);
            Method register = clazz.getMethod("register", IEventBus.class);
            register.invoke(null, modEventBus);
        } catch (InvocationTargetException e) {
            LOGGER.error("Failed to initialize {} compat bootstrapper {}", modId, bootstrapClass,
                    e.getCause() != null ? e.getCause() : e);
        } catch (ReflectiveOperationException | LinkageError e) {
            LOGGER.error("Failed to load {} compat bootstrapper {}", modId, bootstrapClass, e);
        }
    }
}
