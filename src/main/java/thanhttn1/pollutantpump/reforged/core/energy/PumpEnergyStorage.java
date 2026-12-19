/*
 * Pollutant Pump Reforged Unofficial
 * Copyright (C) 2026 thanhtnt2
 *
 * Derived from "Pollutant Pump" by bright_spark (https://github.com/thebrightspark/PollutantPump), GPLv3.
 * Modified: ported from Kotlin/Forge 1.16.5 to Java 21/NeoForge 1.21.1 (2026-10-19).
 * Modified: stored energy is clamped to a lowered capacity (2026-11-02, 1.1.0).
 * Modified: raw buffer clamped on config shrink and guarded before config load (2026-12-19, 2.0.0).
 *
 * SPDX-License-Identifier: GPL-3.0-only
 */
package thanhttn1.pollutantpump.reforged.core.energy;

import net.neoforged.neoforge.energy.IEnergyStorage;
import thanhttn1.pollutantpump.reforged.core.config.PumpConfig;

public final class PumpEnergyStorage implements IEnergyStorage {

    private final Runnable changeListener;
    private int storedEnergy;

    public PumpEnergyStorage(Runnable changeListener) {
        this.changeListener = changeListener;
    }

    private int clampStored() {
        int capacity = getMaxEnergyStored();
        // clamp raw field on config shrink so excess FE never acts as a ghost battery
        if (storedEnergy > capacity) {
            storedEnergy = capacity;
        }
        return storedEnergy;
    }

    @Override
    public int receiveEnergy(int toReceive, boolean simulate) {
        if (toReceive <= 0) {
            return 0;
        }
        int capacity = getMaxEnergyStored();
        int current = clampStored();
        int accepted = Math.min(toReceive, capacity - current);
        if (accepted <= 0) {
            return 0;
        }
        if (!simulate) {
            storedEnergy = current + accepted;
            changeListener.run();
        }
        return accepted;
    }

    @Override
    public int extractEnergy(int toExtract, boolean simulate) {
        return 0;
    }

    @Override
    public int getEnergyStored() {
        return clampStored();
    }

    @Override
    public int getMaxEnergyStored() {
        return PumpConfig.SPEC.isLoaded()
                ? PumpConfig.ENERGY_CAPACITY.getAsInt()
                : PumpConfig.ENERGY_CAPACITY.getDefault();
    }

    @Override
    public boolean canExtract() {
        return false;
    }

    @Override
    public boolean canReceive() {
        return true;
    }

    public boolean canConsume(int amount) {
        if (amount <= 0) {
            return true;
        }
        return clampStored() >= amount;
    }

    public boolean consume(int amount) {
        if (amount <= 0) {
            return true;
        }
        int available = clampStored();
        if (amount > available) {
            return false;
        }
        storedEnergy = available - amount;
        changeListener.run();
        return true;
    }

    public void setStored(int energy) {
        int clamped = Math.max(energy, 0);
        // keep full value if NBT loads before config spec is ready; clampStored() enforces capacity afterward
        this.storedEnergy = PumpConfig.SPEC.isLoaded()
                ? Math.min(clamped, PumpConfig.ENERGY_CAPACITY.getAsInt())
                : clamped;
    }
}
