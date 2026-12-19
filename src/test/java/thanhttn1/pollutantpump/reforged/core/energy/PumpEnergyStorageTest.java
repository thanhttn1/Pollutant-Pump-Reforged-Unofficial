/*
 * Pollutant Pump Reforged Unofficial
 * Copyright (C) 2026 thanhtnt2
 * SPDX-License-Identifier: GPL-3.0-only
 */
package thanhttn1.pollutantpump.reforged.core.energy;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Constructor;
import java.nio.file.Path;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import com.electronwill.nightconfig.core.CommentedConfig;

import net.neoforged.fml.config.IConfigSpec;
import net.neoforged.fml.config.ModConfig;
import thanhttn1.pollutantpump.reforged.core.config.PumpConfig;

class PumpEnergyStorageTest {

    private static IConfigSpec.ILoadedConfig wrapLoadedConfig(CommentedConfig config) throws Exception {
        Class<?> loadedClass = Class.forName("net.neoforged.fml.config.LoadedConfig");
        Constructor<?> ctor = loadedClass.getDeclaredConstructor(CommentedConfig.class, Path.class, ModConfig.class);
        ctor.setAccessible(true);
        return (IConfigSpec.ILoadedConfig) ctor.newInstance(config, null, null);
    }

    private static CommentedConfig loadConfigWithCapacity(int capacity) throws Exception {
        CommentedConfig cfg = CommentedConfig.inMemory();
        PumpConfig.SPEC.correct(cfg);
        cfg.set("energyCapacity", capacity);
        PumpConfig.SPEC.acceptConfig(wrapLoadedConfig(cfg));
        return cfg;
    }

    @AfterEach
    void unloadConfig() {
        PumpConfig.SPEC.acceptConfig(null);
    }

    @Test
    void preConfigSetStoredRetainsFullValueUntilSpecLoads() throws Exception {
        PumpConfig.SPEC.acceptConfig(null);
        assertFalse(PumpConfig.SPEC.isLoaded());

        int[] changes = {0};
        PumpEnergyStorage storage = new PumpEnergyStorage(() -> changes[0]++);
        storage.setStored(5_000);
        assertEquals(0, changes[0]);
        assertEquals(PumpConfig.ENERGY_CAPACITY.getDefault(), storage.getMaxEnergyStored());

        loadConfigWithCapacity(10_000);
        assertEquals(5_000, storage.getEnergyStored());

        storage.setStored(-100);
        assertEquals(0, storage.getEnergyStored());
    }

    @Test
    void capacityShrinkClampsRawBufferWithZeroGhostEnergy() throws Exception {
        CommentedConfig cfg = loadConfigWithCapacity(1_000);
        int[] changes = {0};
        PumpEnergyStorage storage = new PumpEnergyStorage(() -> changes[0]++);

        assertEquals(1_000, storage.receiveEnergy(1_500, false));
        assertEquals(1_000, storage.getEnergyStored());
        assertEquals(1, changes[0]);

        cfg.set("energyCapacity", 100);
        PumpConfig.SPEC.afterReload();

        assertEquals(100, storage.getMaxEnergyStored());
        assertEquals(100, storage.getEnergyStored());
        assertEquals(0, storage.receiveEnergy(50, false));
        assertTrue(storage.canConsume(40));
        assertTrue(storage.consume(40));
        assertEquals(60, storage.getEnergyStored());
        assertTrue(storage.consume(40));
        assertEquals(20, storage.getEnergyStored());
        assertFalse(storage.canConsume(40));
        assertFalse(storage.consume(40));
        assertEquals(20, storage.getEnergyStored());

        cfg.set("energyCapacity", 1_000);
        PumpConfig.SPEC.afterReload();
        assertEquals(20, storage.getEnergyStored());
    }

    @Test
    void receiveAndConsumeRespectSimulationAndZeroBounds() throws Exception {
        loadConfigWithCapacity(500);
        int[] changes = {0};
        PumpEnergyStorage storage = new PumpEnergyStorage(() -> changes[0]++);

        assertFalse(storage.canExtract());
        assertTrue(storage.canReceive());
        assertEquals(0, storage.extractEnergy(100, false));
        assertEquals(0, storage.receiveEnergy(-10, false));
        assertEquals(0, storage.receiveEnergy(0, false));
        assertEquals(200, storage.receiveEnergy(200, true));
        assertEquals(0, storage.getEnergyStored());
        assertEquals(0, changes[0]);

        assertEquals(200, storage.receiveEnergy(200, false));
        assertEquals(1, changes[0]);
        assertTrue(storage.canConsume(0));
        assertTrue(storage.consume(0));
        assertEquals(1, changes[0]);
    }
}
