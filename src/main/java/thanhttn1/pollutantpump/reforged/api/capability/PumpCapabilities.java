/*
 * Pollutant Pump Reforged Unofficial - public API
 * Copyright (C) 2026 thanhtnt2
 * SPDX-License-Identifier: GPL-3.0-only
 */
package thanhttn1.pollutantpump.reforged.api.capability;

import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.capabilities.BlockCapability;
import thanhttn1.pollutantpump.reforged.api.PollutantPumpApi;

public final class PumpCapabilities {

    public static final BlockCapability<IPumpStatus, Void> PUMP_STATUS = BlockCapability.createVoid(
            ResourceLocation.fromNamespaceAndPath(PollutantPumpApi.MOD_ID, "pump_status"),
            IPumpStatus.class);

    public static final BlockCapability<IPollutantDestination, Direction> POLLUTANT_DESTINATION = BlockCapability.createSided(
            ResourceLocation.fromNamespaceAndPath(PollutantPumpApi.MOD_ID, "pollutant_destination"),
            IPollutantDestination.class);

    private PumpCapabilities() {
    }
}
