/*
 * Pollutant Pump Reforged Unofficial
 * Copyright (C) 2026 thanhtnt2
 * SPDX-License-Identifier: GPL-3.0-only
 */
package thanhttn1.pollutantpump.reforged.integration.compat.jei;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.endertech.minecraft.mods.adpother.AdPother;
import com.endertech.minecraft.mods.adpother.blocks.AbstractGas;
import com.endertech.minecraft.mods.adpother.blocks.Pollutant;
import com.endertech.minecraft.mods.adpother.config.FilterMaterialList;
import com.endertech.minecraft.mods.adpother.init.Materials;

import mezz.jei.api.IModPlugin;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.registration.IIngredientAliasRegistration;
import mezz.jei.api.registration.IRecipeCatalystRegistration;
import mezz.jei.api.registration.IRecipeCategoryRegistration;
import mezz.jei.api.registration.IRecipeRegistration;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import thanhttn1.pollutantpump.reforged.PollutantPumpReforgedUnofficial;
import thanhttn1.pollutantpump.reforged.api.PollutantPumpApi;
import thanhttn1.pollutantpump.reforged.core.config.PumpConfig;
import thanhttn1.pollutantpump.reforged.core.registry.ModItems;
import thanhttn1.pollutantpump.reforged.integration.compat.CompatModule;

@JeiPlugin
public class JeiCompatPlugin implements IModPlugin {

    private static final ResourceLocation PLUGIN_UID =
            ResourceLocation.fromNamespaceAndPath(PollutantPumpApi.MOD_ID, "jei_plugin");

    private static final List<String> SEARCH_ALIASES =
            List.of("pollution", "scrubber", "chimney", "smoke", "filter", "adpother");

    private record FilterGroupKey(int capacity, Item byproduct) {
    }

    @Override
    public ResourceLocation getPluginUid() {
        return PLUGIN_UID;
    }

    @Override
    public void registerCategories(IRecipeCategoryRegistration registration) {
        registration.addRecipeCategories(new PollutantPumpingCategory(registration.getJeiHelpers().getGuiHelper()));
    }

    @Override
    public void registerRecipeCatalysts(IRecipeCatalystRegistration registration) {
        registration.addRecipeCatalyst(ModItems.PUMP.get(), PollutantPumpingCategory.RECIPE_TYPE);
        registration.addRecipeCatalyst(ModItems.PIPE.get(), PollutantPumpingCategory.RECIPE_TYPE);
    }

    @Override
    public void registerIngredientAliases(IIngredientAliasRegistration registration) {
        registration.addAliases(ModItems.PUMP.get(), SEARCH_ALIASES);
        registration.addAliases(ModItems.PIPE.get(), SEARCH_ALIASES);
    }

    @Override
    public void registerRecipes(IRecipeRegistration registration) {
        registration.addIngredientInfo(ModItems.PUMP.get(),
                Component.translatable("jei." + PollutantPumpApi.MOD_ID + ".pump.info"));
        registration.addIngredientInfo(ModItems.PIPE.get(),
                Component.translatable("jei." + PollutantPumpApi.MOD_ID + ".pipe.info"));

        List<PollutantPumpingRecipe> recipes = buildPumpingRecipes();
        if (!recipes.isEmpty()) {
            registration.addRecipes(PollutantPumpingCategory.RECIPE_TYPE, recipes);
        }
    }

    private static List<PollutantPumpingRecipe> buildPumpingRecipes() {
        if (!PollutantPumpReforgedUnofficial.arePotrBindingsHealthy()) {
            return List.of();
        }
        AdPother potr = AdPother.getInstance();
        if (potr == null || potr.pollutants == null) {
            return List.of();
        }

        List<ItemStack> filterFrames = collectFilterFrames();
        boolean mekanismActive = CompatModule.MEKANISM.isLoaded()
                && (!PumpConfig.SPEC.isLoaded() || PumpConfig.MEKANISM_COMPAT_ENABLED.getAsBoolean());
        Map<ResourceLocation, PollutantPumpingRecipe.ChemicalEntry> mappedChemicals =
                mekanismActive ? JeiMekanismBridge.getMappedChemicals() : Map.of();

        List<PollutantPumpingRecipe> recipes = new ArrayList<>();
        potr.pollutants.streamAll().forEach(pollutant -> {
            if (!(pollutant instanceof AbstractGas gas)) {
                return;
            }
            Item gasItem = gas.asItem();
            if (gasItem == Items.AIR) {
                return;
            }
            ResourceLocation pollutantId = BuiltInRegistries.BLOCK.getKey(gas);
            ItemStack gasStack = new ItemStack(gasItem);

            addFilterRecipes(recipes, pollutantId, gasStack, gas, filterFrames);

            PollutantPumpingRecipe.ChemicalEntry chem = mappedChemicals.get(pollutantId);
            if (chem != null) {
                recipes.add(PollutantPumpingRecipe.mekanismChemical(
                        pollutantId, gasStack, chem.chemicalId(), chem.mbPerUnit()));
            }
        });
        return recipes;
    }

    private static void addFilterRecipes(List<PollutantPumpingRecipe> out, ResourceLocation pollutantId,
                                         ItemStack gasStack, Pollutant<?> pollutant, List<ItemStack> filterFrames) {
        FilterMaterialList materialList = pollutant.getFilterMaterials();
        if (materialList == null || filterFrames.isEmpty()) {
            return;
        }
        Map<FilterGroupKey, List<ItemStack>> grouped = new LinkedHashMap<>();
        for (Item item : materialList.getMaterials()) {
            if (item == Items.AIR) {
                continue;
            }
            ItemStack materialStack = new ItemStack(item);
            int capacity = materialList.getCapacityFor(materialStack);
            ItemStack byproduct = materialList.getByproductFor(materialStack, 1);
            FilterGroupKey key = new FilterGroupKey(capacity, byproduct.isEmpty() ? Items.AIR : byproduct.getItem());
            grouped.computeIfAbsent(key, ignored -> new ArrayList<>()).add(materialStack);
        }
        for (Map.Entry<FilterGroupKey, List<ItemStack>> entry : grouped.entrySet()) {
            FilterGroupKey key = entry.getKey();
            ItemStack byproduct = key.byproduct() == Items.AIR ? ItemStack.EMPTY : new ItemStack(key.byproduct());
            out.add(PollutantPumpingRecipe.filterFrame(
                    pollutantId, gasStack, filterFrames, entry.getValue(), byproduct, key.capacity()));
        }
    }

    private static List<ItemStack> collectFilterFrames() {
        List<ItemStack> frames = new ArrayList<>();
        for (Materials material : Materials.values()) {
            if (material.filterFrameItem != null && material.filterFrameItem.isBound()) {
                frames.add(new ItemStack(material.filterFrameItem.get()));
            }
        }
        return frames;
    }
}
