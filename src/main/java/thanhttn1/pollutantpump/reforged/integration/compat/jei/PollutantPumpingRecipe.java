/*
 * Pollutant Pump Reforged Unofficial
 * Copyright (C) 2026 thanhtnt2
 * SPDX-License-Identifier: GPL-3.0-only
 */
package thanhttn1.pollutantpump.reforged.integration.compat.jei;

import java.util.List;

import org.jetbrains.annotations.Nullable;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

public record PollutantPumpingRecipe(
        Route route,
        ResourceLocation pollutantId,
        ItemStack pollutantStack,
        List<ItemStack> filterFrames,
        List<ItemStack> filterMaterials,
        ItemStack byproduct,
        int filterCapacity,
        @Nullable ResourceLocation chemicalId,
        int chemicalMbPerUnit) {

    public enum Route {
        FILTER_FRAME,
        MEKANISM_CHEMICAL
    }

    public record ChemicalEntry(ResourceLocation chemicalId, int mbPerUnit) {
    }

    public static PollutantPumpingRecipe filterFrame(
            ResourceLocation pollutantId,
            ItemStack pollutantStack,
            List<ItemStack> filterFrames,
            List<ItemStack> filterMaterials,
            ItemStack byproduct,
            int filterCapacity) {
        return new PollutantPumpingRecipe(Route.FILTER_FRAME, pollutantId, pollutantStack,
                List.copyOf(filterFrames), List.copyOf(filterMaterials), byproduct, filterCapacity, null, 0);
    }

    public static PollutantPumpingRecipe mekanismChemical(
            ResourceLocation pollutantId,
            ItemStack pollutantStack,
            ResourceLocation chemicalId,
            int mbPerUnit) {
        return new PollutantPumpingRecipe(Route.MEKANISM_CHEMICAL, pollutantId, pollutantStack,
                List.of(), List.of(), ItemStack.EMPTY, 0, chemicalId, mbPerUnit);
    }
}
