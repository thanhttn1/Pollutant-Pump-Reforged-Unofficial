/*
 * Pollutant Pump Reforged Unofficial - public API
 * Copyright (C) 2026 thanhtnt2
 * SPDX-License-Identifier: GPL-3.0-only
 */
package thanhttn1.pollutantpump.reforged.api.tag;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import thanhttn1.pollutantpump.reforged.api.PollutantPumpApi;

public final class PumpTags {

    public static final TagKey<Block> PUMP_PIPES = TagKey.create(
            Registries.BLOCK,
            ResourceLocation.fromNamespaceAndPath(PollutantPumpApi.MOD_ID, "pump_pipes"));

    public static final TagKey<Item> WRENCHES = TagKey.create(
            Registries.ITEM,
            ResourceLocation.fromNamespaceAndPath("c", "tools/wrench"));

    private PumpTags() {
    }
}
