/*
 * Pollutant Pump Reforged Unofficial
 * Copyright (C) 2026 thanhtnt2
 * SPDX-License-Identifier: GPL-3.0-only
 */
package thanhttn1.pollutantpump.reforged.core.network;

import org.jetbrains.annotations.Nullable;

public final class ClientSyncedConfig {

    @Nullable
    private static volatile Boolean branchPipesEnabled;

    private ClientSyncedConfig() {
    }

    @Nullable
    public static Boolean branchPipesEnabled() {
        return branchPipesEnabled;
    }

    public static void apply(boolean branchPipesEnabled) {
        ClientSyncedConfig.branchPipesEnabled = branchPipesEnabled;
    }

    public static void reset() {
        branchPipesEnabled = null;
    }
}
