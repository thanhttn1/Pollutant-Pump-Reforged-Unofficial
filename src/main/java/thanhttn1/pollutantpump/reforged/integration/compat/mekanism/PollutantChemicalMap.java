/*
 * Pollutant Pump Reforged Unofficial
 * Copyright (C) 2026 thanhtnt2
 * SPDX-License-Identifier: GPL-3.0-only
 */
package thanhttn1.pollutantpump.reforged.integration.compat.mekanism;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.jetbrains.annotations.Nullable;

import mekanism.api.MekanismAPI;
import mekanism.api.chemical.Chemical;
import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceLocation;
import thanhttn1.pollutantpump.reforged.core.config.PumpConfig;

public final class PollutantChemicalMap {

    public record Mapping(ResourceLocation chemicalId, Holder<Chemical> chemical, int mbPerUnit) {
    }

    private record CacheKey(int sulfurMb, int carbonMb, List<String> customEntries) {
    }

    private static final ResourceLocation ADPOTHER_SULFUR =
            ResourceLocation.fromNamespaceAndPath("adpother", "sulfur");
    private static final ResourceLocation ADPOTHER_CARBON =
            ResourceLocation.fromNamespaceAndPath("adpother", "carbon");
    private static final ResourceLocation MEK_SULFUR_DIOXIDE =
            ResourceLocation.fromNamespaceAndPath("mekanism", "sulfur_dioxide");
    private static final ResourceLocation MEK_CARBON =
            ResourceLocation.fromNamespaceAndPath("mekanism", "carbon");

    private static volatile CacheKey cachedKey;
    private static volatile Map<ResourceLocation, Mapping> cachedMappings = Map.of();

    private PollutantChemicalMap() {
    }

    @Nullable
    public static Mapping resolve(ResourceLocation pollutantId) {
        return snapshot().get(pollutantId);
    }

    public static Map<ResourceLocation, Mapping> snapshot() {
        int sulfurMb = PumpConfig.SPEC.isLoaded()
                ? PumpConfig.MEKANISM_SULFUR_MB_PER_UNIT.getAsInt()
                : PumpConfig.MEKANISM_SULFUR_MB_PER_UNIT.getDefault();
        int carbonMb = PumpConfig.SPEC.isLoaded()
                ? PumpConfig.MEKANISM_CARBON_MB_PER_UNIT.getAsInt()
                : PumpConfig.MEKANISM_CARBON_MB_PER_UNIT.getDefault();
        List<String> rawCustom = PumpConfig.SPEC.isLoaded()
                ? List.copyOf(PumpConfig.MEKANISM_CUSTOM_MAPPINGS.get())
                : List.of();

        CacheKey key = new CacheKey(sulfurMb, carbonMb, rawCustom);
        if (key.equals(cachedKey)) {
            return cachedMappings;
        }

        Map<ResourceLocation, Mapping> built = new LinkedHashMap<>();
        putIfPresent(built, ADPOTHER_SULFUR, MEK_SULFUR_DIOXIDE, sulfurMb);
        putIfPresent(built, ADPOTHER_CARBON, MEK_CARBON, carbonMb);

        for (String entry : rawCustom) {
            String[] parts = entry.split("=", -1);
            if (parts.length != 3) {
                continue;
            }
            ResourceLocation pollutantId = ResourceLocation.tryParse(parts[0].trim());
            ResourceLocation chemicalId = ResourceLocation.tryParse(parts[1].trim());
            if (pollutantId == null || chemicalId == null) {
                continue;
            }
            int mb;
            try {
                mb = Integer.parseInt(parts[2].trim());
            } catch (NumberFormatException ignored) {
                continue;
            }
            if (mb <= 0) {
                continue;
            }
            putIfPresent(built, pollutantId, chemicalId, mb);
        }

        Map<ResourceLocation, Mapping> frozen = Collections.unmodifiableMap(built);
        cachedMappings = frozen;
        cachedKey = key;
        return frozen;
    }

    private static void putIfPresent(Map<ResourceLocation, Mapping> target,
                                     ResourceLocation pollutantId, ResourceLocation chemicalId, int mbPerUnit) {
        Optional<Holder.Reference<Chemical>> holder = MekanismAPI.CHEMICAL_REGISTRY.getHolder(chemicalId);
        if (holder.isPresent() && !holder.get().is(MekanismAPI.EMPTY_CHEMICAL_KEY)) {
            target.put(pollutantId, new Mapping(chemicalId, holder.get(), mbPerUnit));
        }
    }
}
