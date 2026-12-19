/*
 * Pollutant Pump Reforged Unofficial
 * Copyright (C) 2026 thanhtnt2
 * SPDX-License-Identifier: GPL-3.0-only
 */
package thanhttn1.pollutantpump.reforged.integration.compat.jade;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import snownee.jade.api.IWailaClientRegistration;
import snownee.jade.api.IWailaCommonRegistration;
import snownee.jade.api.IWailaPlugin;
import snownee.jade.api.WailaPlugin;
import thanhttn1.pollutantpump.reforged.core.block.PipeBlock;

@WailaPlugin
public class JadeCompatPlugin implements IWailaPlugin {

    @Override
    public void register(IWailaCommonRegistration registration) {
        // register on BlockEntity/Block so third-party pumps exposing IPumpStatus work too
        registration.registerBlockDataProvider(PumpServerDataProvider.INSTANCE, BlockEntity.class);
        registration.registerBlockDataProvider(PipeServerDataProvider.INSTANCE, PipeBlock.class);
    }

    @Override
    public void registerClient(IWailaClientRegistration registration) {
        registration.registerBlockComponent(PumpComponentProvider.INSTANCE, Block.class);
        registration.registerBlockComponent(PipeComponentProvider.INSTANCE, PipeBlock.class);
    }
}
