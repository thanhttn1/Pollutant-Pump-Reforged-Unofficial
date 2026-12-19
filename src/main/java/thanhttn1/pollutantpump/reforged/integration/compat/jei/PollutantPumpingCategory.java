/*
 * Pollutant Pump Reforged Unofficial
 * Copyright (C) 2026 thanhtnt2
 * SPDX-License-Identifier: GPL-3.0-only
 */
package thanhttn1.pollutantpump.reforged.integration.compat.jei;

import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.IRecipeSlotBuilder;
import mezz.jei.api.gui.placement.HorizontalAlignment;
import mezz.jei.api.gui.widgets.IRecipeExtrasBuilder;
import mezz.jei.api.helpers.IGuiHelper;
import mezz.jei.api.recipe.IFocusGroup;
import mezz.jei.api.recipe.RecipeIngredientRole;
import mezz.jei.api.recipe.RecipeType;
import mezz.jei.api.recipe.category.AbstractRecipeCategory;
import net.minecraft.network.chat.Component;
import thanhttn1.pollutantpump.reforged.api.PollutantPumpApi;
import thanhttn1.pollutantpump.reforged.core.registry.ModItems;
import thanhttn1.pollutantpump.reforged.integration.compat.CompatModule;
import thanhttn1.pollutantpump.reforged.integration.compat.jei.PollutantPumpingRecipe.Route;

public final class PollutantPumpingCategory extends AbstractRecipeCategory<PollutantPumpingRecipe> {

    public static final RecipeType<PollutantPumpingRecipe> RECIPE_TYPE = RecipeType.create(
            PollutantPumpApi.MOD_ID, "pollutant_pumping", PollutantPumpingRecipe.class);

    private static final int WIDTH = 152;
    private static final int HEIGHT = 44;
    private static final int LABEL_COLOR = 0xFF808080;

    public PollutantPumpingCategory(IGuiHelper guiHelper) {
        super(RECIPE_TYPE,
                Component.translatable("jei." + PollutantPumpApi.MOD_ID + ".category.pollutant_pumping"),
                guiHelper.createDrawableItemLike(ModItems.PUMP.get()),
                WIDTH, HEIGHT);
    }

    @Override
    public void setRecipe(IRecipeLayoutBuilder builder, PollutantPumpingRecipe recipe, IFocusGroup focuses) {
        if (recipe.route() == Route.FILTER_FRAME) {
            builder.addInputSlot(4, 6)
                    .setStandardSlotBackground()
                    .addItemStack(recipe.pollutantStack());
            builder.addInputSlot(38, 6)
                    .setStandardSlotBackground()
                    .addItemStacks(recipe.filterMaterials());
            builder.addSlot(RecipeIngredientRole.CATALYST, 60, 6)
                    .setStandardSlotBackground()
                    .addItemStacks(recipe.filterFrames());
            IRecipeSlotBuilder output = builder.addOutputSlot(120, 6)
                    .setOutputSlotBackground();
            if (!recipe.byproduct().isEmpty()) {
                output.addItemStack(recipe.byproduct());
            }
            return;
        }

        builder.addInputSlot(18, 6)
                .setStandardSlotBackground()
                .addItemStack(recipe.pollutantStack());
        builder.addSlot(RecipeIngredientRole.CATALYST, 48, 6)
                .setStandardSlotBackground()
                .addItemLike(ModItems.PUMP.get());
        IRecipeSlotBuilder output = builder.addOutputSlot(114, 6)
                .setOutputSlotBackground();
        if (CompatModule.MEKANISM.isLoaded() && recipe.chemicalId() != null) {
            JeiMekanismBridge.addChemicalOutputSlot(output, recipe.chemicalId(), recipe.chemicalMbPerUnit());
        }
    }

    @Override
    public void createRecipeExtras(IRecipeExtrasBuilder builder, PollutantPumpingRecipe recipe, IFocusGroup focuses) {
        if (recipe.route() == Route.FILTER_FRAME) {
            builder.addRecipePlusSignWidget().setPosition(23, 8);
            builder.addRecipeArrowWidget().setPosition(86, 7);
            Component label = recipe.filterCapacity() > 0
                    ? Component.translatable("jei." + PollutantPumpApi.MOD_ID + ".category.filter_capacity",
                            recipe.filterCapacity())
                    : Component.translatable("jei." + PollutantPumpApi.MOD_ID + ".category.filter_route");
            builder.addText(label, WIDTH, 10)
                    .setPosition(0, 31)
                    .setColor(LABEL_COLOR)
                    .setTextAlignment(HorizontalAlignment.CENTER);
            return;
        }

        builder.addRecipeArrowWidget().setPosition(76, 7);
        Component label = Component.translatable("jei." + PollutantPumpApi.MOD_ID + ".category.mekanism_rate",
                recipe.chemicalMbPerUnit());
        builder.addText(label, WIDTH, 10)
                .setPosition(0, 31)
                .setColor(LABEL_COLOR)
                .setTextAlignment(HorizontalAlignment.CENTER);
    }
}
