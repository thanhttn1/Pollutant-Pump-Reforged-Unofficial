/*
 * Pollutant Pump Reforged Unofficial
 * Copyright (C) 2026 thanhtnt2
 * SPDX-License-Identifier: GPL-3.0-only
 */
package thanhttn1.pollutantpump.reforged.integration.compat.jei;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

import mekanism.api.IMekanismAccess;
import mekanism.api.MekanismAPI;
import mekanism.api.chemical.Chemical;
import mekanism.api.chemical.ChemicalStack;
import mekanism.api.integration.jei.IMekanismJEIHelper;
import mezz.jei.api.gui.builder.IRecipeSlotBuilder;
import mezz.jei.api.ingredients.IIngredientType;
import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceLocation;
import thanhttn1.pollutantpump.reforged.integration.compat.mekanism.PollutantChemicalMap;

final class JeiMekanismBridge {

    private JeiMekanismBridge() {
    }

    static Map<ResourceLocation, PollutantPumpingRecipe.ChemicalEntry> getMappedChemicals() {
        Map<ResourceLocation, PollutantPumpingRecipe.ChemicalEntry> result = new LinkedHashMap<>();
        for (Map.Entry<ResourceLocation, PollutantChemicalMap.Mapping> entry :
                PollutantChemicalMap.snapshot().entrySet()) {
            PollutantChemicalMap.Mapping mapping = entry.getValue();
            result.put(entry.getKey(),
                    new PollutantPumpingRecipe.ChemicalEntry(mapping.chemicalId(), mapping.mbPerUnit()));
        }
        return result;
    }

    static boolean addChemicalOutputSlot(IRecipeSlotBuilder slot, ResourceLocation chemicalId, int mbPerUnit) {
        if (mbPerUnit <= 0) {
            return false;
        }
        Optional<Holder.Reference<Chemical>> holder = MekanismAPI.CHEMICAL_REGISTRY.getHolder(chemicalId);
        if (holder.isEmpty() || holder.get().is(MekanismAPI.EMPTY_CHEMICAL_KEY)) {
            return false;
        }
        try {
            IMekanismJEIHelper helper = IMekanismAccess.INSTANCE.jeiHelper();
            if (helper == null || helper.getChemicalStackHelper() == null) {
                return false;
            }
            IIngredientType<ChemicalStack> type = helper.getChemicalStackHelper().getIngredientType();
            slot.addIngredient(type, new ChemicalStack(holder.get(), mbPerUnit));
            return true;
        } catch (RuntimeException | LinkageError ignored) {
            // Mekanism's JEI plugin can be inactive when another recipe viewer takes over
            return false;
        }
    }
}
