/*
 * Pollutant Pump Reforged Unofficial
 * Copyright (C) 2026 thanhtnt2
 * SPDX-License-Identifier: GPL-3.0-only
 */
package thanhttn1.pollutantpump.reforged.integration.compat;

import org.slf4j.Logger;

import net.neoforged.fml.ModList;

public enum CompatModule {
    JADE("jade"),
    JEI("jei"),
    ADVANCED_CHIMNEYS("adchimneys"),
    MEKANISM("mekanism");

    private final String modId;

    CompatModule(String modId) {
        this.modId = modId;
    }

    public String getModId() {
        return modId;
    }

    public boolean isLoaded() {
        return ModList.get().isLoaded(modId);
    }

    public static void logActiveModules(Logger logger) {
        for (CompatModule module : values()) {
            if (module.isLoaded()) {
                logger.info("Compat module active: {}", module.modId);
            }
        }
    }
}
