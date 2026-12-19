/*
 * Pollutant Pump Reforged Unofficial - public API
 * Copyright (C) 2026 thanhtnt2
 * SPDX-License-Identifier: GPL-3.0-only
 */
package thanhttn1.pollutantpump.reforged.api.capability;

import net.minecraft.resources.ResourceLocation;

public interface IPollutantDestination {

    boolean acceptsPollutant(ResourceLocation pollutantId);

    int receivePollutant(ResourceLocation pollutantId, int amount, boolean simulate);

    default boolean isReady() {
        return true;
    }
}
