/*
 * Pollutant Pump Reforged Unofficial
 * Copyright (C) 2026 thanhtnt2
 * SPDX-License-Identifier: GPL-3.0-only
 */
package thanhttn1.pollutantpump.reforged.core.registry;

import java.util.List;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import thanhttn1.pollutantpump.reforged.api.capability.PumpCapabilities;

public final class ModCapabilities {

    private static final List<Consumer<RegisterCapabilitiesEvent>> EXTRA_REGISTRARS = new CopyOnWriteArrayList<>();

    private ModCapabilities() {
    }

    public static void addRegistrar(Consumer<RegisterCapabilitiesEvent> registrar) {
        EXTRA_REGISTRARS.add(Objects.requireNonNull(registrar, "registrar"));
    }

    public static void onRegisterCapabilities(RegisterCapabilitiesEvent event) {
        event.registerBlockEntity(Capabilities.EnergyStorage.BLOCK, ModBlockEntities.PUMP.get(),
                (pump, side) -> pump.getEnergyStorage());
        event.registerBlockEntity(PumpCapabilities.PUMP_STATUS, ModBlockEntities.PUMP.get(),
                (pump, ignoredContext) -> pump);
        for (Consumer<RegisterCapabilitiesEvent> registrar : EXTRA_REGISTRARS) {
            registrar.accept(event);
        }
    }
}
