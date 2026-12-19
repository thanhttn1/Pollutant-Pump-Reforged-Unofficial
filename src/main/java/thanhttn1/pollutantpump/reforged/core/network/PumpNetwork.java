/*
 * Pollutant Pump Reforged Unofficial
 * Copyright (C) 2026 thanhtnt2
 * SPDX-License-Identifier: GPL-3.0-only
 */
package thanhttn1.pollutantpump.reforged.core.network;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.event.config.ModConfigEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;
import net.neoforged.neoforge.server.ServerLifecycleHooks;
import thanhttn1.pollutantpump.reforged.core.config.PumpConfig;

public final class PumpNetwork {

    public static final String PROTOCOL_VERSION = "1";

    private PumpNetwork() {
    }

    public static void register(IEventBus modEventBus) {
        modEventBus.addListener(PumpNetwork::onRegisterPayloadHandlers);
        modEventBus.addListener(PumpNetwork::onConfigReloading);
        NeoForge.EVENT_BUS.addListener(PumpNetwork::onPlayerLoggedIn);
    }

    private static void onRegisterPayloadHandlers(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar(PROTOCOL_VERSION).optional();
        registrar.playToClient(
                SyncPumpConfigPayload.TYPE,
                SyncPumpConfigPayload.STREAM_CODEC,
                PumpNetwork::handleSyncConfig);
    }

    private static void handleSyncConfig(SyncPumpConfigPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> ClientSyncedConfig.apply(payload.branchPipesEnabled()));
    }

    private static void onPlayerLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !PumpConfig.SPEC.isLoaded()) {
            return;
        }
        sendIfSupported(player, currentPayload());
    }

    private static void onConfigReloading(ModConfigEvent.Reloading event) {
        if (event.getConfig().getSpec() != PumpConfig.SPEC) {
            return;
        }
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        if (server == null || !server.isRunning()) {
            return;
        }
        // file watcher fires off-thread, hop back onto the server thread before touching player list
        server.execute(() -> {
            if (!PumpConfig.SPEC.isLoaded()) {
                return;
            }
            SyncPumpConfigPayload payload = currentPayload();
            for (ServerPlayer player : server.getPlayerList().getPlayers()) {
                sendIfSupported(player, payload);
            }
        });
    }

    private static SyncPumpConfigPayload currentPayload() {
        return new SyncPumpConfigPayload(PumpConfig.BRANCH_PIPES_ENABLED.getAsBoolean());
    }

    private static void sendIfSupported(ServerPlayer player, SyncPumpConfigPayload payload) {
        if (player.connection != null && player.connection.hasChannel(SyncPumpConfigPayload.TYPE)) {
            PacketDistributor.sendToPlayer(player, payload);
        }
    }
}
