/*
 * Pollutant Pump Reforged Unofficial
 * Copyright (C) 2026 thanhtnt2
 * SPDX-License-Identifier: GPL-3.0-only
 */
package thanhttn1.pollutantpump.reforged.core.network;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import thanhttn1.pollutantpump.reforged.api.PollutantPumpApi;

public record SyncPumpConfigPayload(boolean branchPipesEnabled) implements CustomPacketPayload {

    public static final Type<SyncPumpConfigPayload> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(PollutantPumpApi.MOD_ID, "sync_pump_config"));

    public static final StreamCodec<ByteBuf, SyncPumpConfigPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.BOOL,
            SyncPumpConfigPayload::branchPipesEnabled,
            SyncPumpConfigPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
