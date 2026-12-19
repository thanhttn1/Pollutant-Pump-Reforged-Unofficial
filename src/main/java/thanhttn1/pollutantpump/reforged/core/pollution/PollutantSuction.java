/*
 * Pollutant Pump Reforged Unofficial
 * Copyright (C) 2026 thanhtnt2
 *
 * Derived from "Pollutant Pump" by bright_spark (https://github.com/thebrightspark/PollutantPump), GPLv3.
 * Modified: ported from Kotlin/Forge 1.16.5 to Java 21/NeoForge 1.21.1 (2026-10-19).
 * Modified: filter frame checks and scan bounds (2026-12-05, 1.1.2).
 * Modified: sink pipeline, partial filtering, moving GasEntity capture, atomic event lifecycle (2026-12-19, 2.0.0).
 *
 * SPDX-License-Identifier: GPL-3.0-only
 */
package thanhttn1.pollutantpump.reforged.core.pollution;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.WeakHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BooleanSupplier;

import org.jetbrains.annotations.Nullable;

import com.endertech.minecraft.mods.adpother.blocks.AbstractGas;
import com.endertech.minecraft.mods.adpother.blocks.FilterFrame;
import com.endertech.minecraft.mods.adpother.blocks.Pollutant;
import com.endertech.minecraft.mods.adpother.entities.GasEntity;
import com.endertech.minecraft.mods.adpother.pollution.IStorage;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.common.NeoForge;
import thanhttn1.pollutantpump.reforged.PollutantPumpReforgedUnofficial;
import thanhttn1.pollutantpump.reforged.api.capability.IPollutantDestination;
import thanhttn1.pollutantpump.reforged.api.capability.PumpCapabilities;
import thanhttn1.pollutantpump.reforged.api.event.PumpPollutantSuckedEvent;
import thanhttn1.pollutantpump.reforged.api.event.PumpPollutantSuckedEvent.Destination;
import thanhttn1.pollutantpump.reforged.core.config.PumpConfig;
import thanhttn1.pollutantpump.reforged.core.util.ShuffledBoxScan;

public final class PollutantSuction {

    private static final int MAX_FAILED_CANDIDATES = 8;
    private static final long OPEN_AIR_RELEASE_COOLDOWN_TICKS = 100L;
    private static final int OPEN_AIR_CACHE_PRUNE_THRESHOLD = 64;
    private static final int OPEN_AIR_CACHE_MAX_SIZE = 512;

    private static final Direction[] HORIZONTAL_SIDES = {
            Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST
    };

    private static final CopyOnWriteArrayList<ExternalDestinationResolver> EXTERNAL_RESOLVERS =
            new CopyOnWriteArrayList<>();

    private static final Map<ServerLevel, Map<Long, Long>> RECENT_OPEN_AIR_RELEASES = new WeakHashMap<>();

    private PollutantSuction() {
    }

    public record ExternalDestination(IPollutantDestination destination, Destination kind) {
    }

    @FunctionalInterface
    public interface ExternalDestinationResolver {
        @Nullable
        ExternalDestination resolve(ServerLevel level, BlockPos destPos, Direction faceOnDest);
    }

    public record DestinationSummary(Destination kind, BlockPos pos, boolean ready, int fillPercent) {
    }

    public enum DestinationAvailability {
        READY_SINK,
        OPEN_AIR_ONLY,
        BLOCKED
    }

    public static void registerDestinationResolver(ExternalDestinationResolver resolver) {
        EXTERNAL_RESOLVERS.addIfAbsent(Objects.requireNonNull(resolver, "resolver"));
    }

    public static int preload() {
        Class<?>[] hotClasses = {
                Pollutant.class, AbstractGas.class, FilterFrame.class, FilterFrame.BlockTile.class,
                IStorage.Content.class, GasEntity.class, ScanVolume.class, Destinations.class,
                ChosenDestination.class, DestinationSummary.class, ExternalDestination.class,
                PumpPollutantSuckedEvent.Pre.class, PumpPollutantSuckedEvent.Post.class
        };
        return hotClasses.length;
    }

    public static DestinationAvailability checkDestinations(ServerLevel level, BlockPos pumpPos) {
        if (!PollutantPumpReforgedUnofficial.arePotrBindingsHealthy()) {
            return DestinationAvailability.BLOCKED;
        }
        return resolveDestinations(level, pumpPos).availability();
    }

    public static Destinations resolveDestinations(ServerLevel level, BlockPos pumpPos) {
        if (!PollutantPumpReforgedUnofficial.arePotrBindingsHealthy()) {
            return Destinations.EMPTY;
        }
        boolean releaseAllowed = PumpConfig.RELEASE_INTO_OPEN_AIR.getAsBoolean();
        List<FilterSlot> filters = null;
        List<SinkSlot> custom = null;
        List<SinkSlot> external = null;
        List<BlockPos> openAir = null;

        for (Direction side : HORIZONTAL_SIDES) {
            BlockPos sidePos = pumpPos.relative(side);
            if (!level.isLoaded(sidePos)) {
                continue;
            }
            BlockState sideState = level.getBlockState(sidePos);
            Direction faceOnDest = side.getOpposite();

            if (sideState.getBlock() instanceof FilterFrame filterFrame) {
                if (filterFrame.isActive(level, sidePos)
                        && level.getBlockEntity(sidePos) instanceof FilterFrame.BlockTile tile) {
                    if (filters == null) {
                        filters = new ArrayList<>(4);
                    }
                    filters.add(new FilterSlot(sidePos.immutable(), filterFrame, tile, filterFrame.getContent(tile)));
                }
                continue;
            }

            IPollutantDestination customDest = level.getCapability(
                    PumpCapabilities.POLLUTANT_DESTINATION, sidePos, faceOnDest);
            if (customDest != null) {
                if (customDest.isReady()) {
                    if (custom == null) {
                        custom = new ArrayList<>(4);
                    }
                    custom.add(new SinkSlot(sidePos.immutable(), faceOnDest, customDest, Destination.CUSTOM, null));
                }
                continue;
            }

            SinkSlot externalSlot = resolveExternalSink(level, sidePos, faceOnDest);
            if (externalSlot != null) {
                if (external == null) {
                    external = new ArrayList<>(4);
                }
                external.add(externalSlot);
                continue;
            }

            if (releaseAllowed && sideState.isAir()) {
                if (openAir == null) {
                    openAir = new ArrayList<>(4);
                }
                openAir.add(sidePos.immutable());
            }
        }

        if (filters == null && custom == null && external == null && openAir == null) {
            return Destinations.EMPTY;
        }
        return new Destinations(
                filters == null ? List.of() : filters,
                custom == null ? List.of() : custom,
                external == null ? List.of() : external,
                openAir == null ? List.of() : openAir);
    }

    @Nullable
    private static SinkSlot resolveExternalSink(ServerLevel level, BlockPos sidePos, Direction faceOnDest) {
        for (ExternalDestinationResolver resolver : EXTERNAL_RESOLVERS) {
            ExternalDestination resolved = resolver.resolve(level, sidePos, faceOnDest);
            if (resolved != null && resolved.destination() != null && resolved.destination().isReady()) {
                return new SinkSlot(
                        sidePos.immutable(), faceOnDest, resolved.destination(), resolved.kind(), resolver);
            }
        }
        return null;
    }

    public static List<DestinationSummary> summarizeDestinations(ServerLevel level, BlockPos pumpPos) {
        boolean potrHealthy = PollutantPumpReforgedUnofficial.arePotrBindingsHealthy();
        List<DestinationSummary> summaries = new ArrayList<>(4);

        for (Direction side : HORIZONTAL_SIDES) {
            BlockPos sidePos = pumpPos.relative(side);
            if (!level.isLoaded(sidePos)) {
                continue;
            }
            Direction faceOnDest = side.getOpposite();

            if (potrHealthy && level.getBlockState(sidePos).getBlock() instanceof FilterFrame filterFrame
                    && level.getBlockEntity(sidePos) instanceof FilterFrame.BlockTile tile) {
                boolean ready = filterFrame.isActive(level, sidePos);
                IStorage.Content content = filterFrame.getContent(tile);
                int capacity = content.getCapacity();
                int fillPercent = capacity > 0
                        ? Math.clamp((int) Math.round(content.getHighestFullness() * 100.0 / capacity), 0, 100)
                        : 0;
                summaries.add(new DestinationSummary(Destination.FILTER_FRAME, sidePos.immutable(), ready, fillPercent));
                continue;
            }

            IPollutantDestination customDest = level.getCapability(
                    PumpCapabilities.POLLUTANT_DESTINATION, sidePos, faceOnDest);
            if (customDest != null) {
                summaries.add(new DestinationSummary(Destination.CUSTOM, sidePos.immutable(), customDest.isReady(), -1));
                continue;
            }

            for (ExternalDestinationResolver resolver : EXTERNAL_RESOLVERS) {
                ExternalDestination resolved = resolver.resolve(level, sidePos, faceOnDest);
                if (resolved != null && resolved.destination() != null) {
                    summaries.add(new DestinationSummary(
                            resolved.kind(), sidePos.immutable(), resolved.destination().isReady(), -1));
                    break;
                }
            }
        }
        return summaries;
    }

    public static boolean suckOnePollutant(
            ServerLevel level,
            BlockPos pumpPos,
            BlockPos suctionHeadPos,
            boolean branchSuction,
            BooleanSupplier consumeEnergy) {
        if (!PollutantPumpReforgedUnofficial.arePotrBindingsHealthy()) {
            return false;
        }
        Destinations destinations = resolveDestinations(level, pumpPos);
        return suckOnePollutant(level, pumpPos, suctionHeadPos, branchSuction, destinations, consumeEnergy);
    }

    public static boolean suckOnePollutant(
            ServerLevel level,
            BlockPos pumpPos,
            BlockPos suctionHeadPos,
            boolean branchSuction,
            Destinations destinations,
            BooleanSupplier consumeEnergy) {
        if (!PollutantPumpReforgedUnofficial.arePotrBindingsHealthy()
                || destinations.availability() == DestinationAvailability.BLOCKED) {
            return false;
        }

        int radius = PumpConfig.PUMP_RADIUS.getAsInt();
        int heightRange = PumpConfig.PUMP_HEIGHT_RANGE.getAsInt();
        ScanVolume volume = ScanVolume.resolve(level, suctionHeadPos, radius, heightRange);

        if (volume.anySectionMayContain(destinations::acceptsBlockState)) {
            BlockAttempt attempt = new BlockAttempt(
                    level, pumpPos, suctionHeadPos, branchSuction, volume, destinations, consumeEnergy);
            ShuffledBoxScan.anyMatch(level.getRandom(), suctionHeadPos, radius, volume.minY(), volume.maxY(),
                    attempt::visit);
            if (attempt.succeeded) {
                return true;
            }
        }

        if (PumpConfig.SUCK_MOVING_GAS_ENTITIES.getAsBoolean() && volume.minY() <= volume.maxY()) {
            return trySuckGasEntity(level, pumpPos, suctionHeadPos, branchSuction, radius, volume,
                    destinations, consumeEnergy);
        }
        return false;
    }

    private static boolean trySuckGasEntity(
            ServerLevel level,
            BlockPos pumpPos,
            BlockPos suctionHeadPos,
            boolean branchSuction,
            int radius,
            ScanVolume volume,
            Destinations destinations,
            BooleanSupplier consumeEnergy) {
        AABB scanBox = new AABB(
                suctionHeadPos.getX() - radius, volume.minY(), suctionHeadPos.getZ() - radius,
                suctionHeadPos.getX() + radius + 1.0, volume.maxY() + 1.0, suctionHeadPos.getZ() + radius + 1.0);
        List<GasEntity> entities = level.getEntitiesOfClass(GasEntity.class, scanBox,
                e -> e.isAlive() && e.getPollutionAmount() > 0);
        if (entities.isEmpty()) {
            return false;
        }

        int size = entities.size();
        int start = level.getRandom().nextInt(size);
        int failed = 0;
        for (int step = 0; step < size && failed < MAX_FAILED_CANDIDATES; step++) {
            GasEntity entity = entities.get((start + step) % size);
            Pollutant<?> pollutant = entity.getPollutant().orElse(null);
            if (!(pollutant instanceof AbstractGas gas)) {
                continue;
            }
            int carried = entity.getPollutionAmount();
            if (carried <= 0) {
                continue;
            }
            BlockPos sourcePos = entity.blockPosition().immutable();
            ResourceLocation pollutantId = BuiltInRegistries.BLOCK.getKey(gas);
            ChosenDestination chosen = pickDestination(level, pumpPos, sourcePos, gas, pollutantId, carried, destinations);
            if (chosen == null) {
                failed++;
                continue;
            }
            if (executeEntityTransfer(level, pumpPos, suctionHeadPos, branchSuction,
                    entity, sourcePos, gas, pollutantId, carried, chosen, consumeEnergy)) {
                return true;
            }
            failed++;
        }
        return false;
    }

    private static boolean executeEntityTransfer(
            ServerLevel level,
            BlockPos pumpPos,
            BlockPos suctionHeadPos,
            boolean branchSuction,
            GasEntity entity,
            BlockPos sourcePos,
            AbstractGas gas,
            ResourceLocation pollutantId,
            int carried,
            ChosenDestination chosen,
            BooleanSupplier consumeEnergy) {
        PumpPollutantSuckedEvent.Pre pre = NeoForge.EVENT_BUS.post(new PumpPollutantSuckedEvent.Pre(
                level, pumpPos, suctionHeadPos, branchSuction, sourcePos, chosen.destPos(),
                pollutantId, chosen.kind(), carried));
        if (pre.isCanceled()) {
            return false;
        }

        if (!entity.isAlive() || entity.getPollutant().orElse(null) != gas) {
            return false;
        }
        int liveCarried = entity.getPollutionAmount();
        if (liveCarried <= 0) {
            return false;
        }

        int requested = pre.getAmount();
        if (requested == 0) {
            if (!consumeEnergy.getAsBoolean()) {
                return false;
            }
            spendGasEntity(entity, liveCarried);
            NeoForge.EVENT_BUS.post(new PumpPollutantSuckedEvent.Post(
                    level, pumpPos, suctionHeadPos, branchSuction, sourcePos, chosen.destPos(),
                    pollutantId, chosen.kind(), carried, 0));
            return true;
        }

        int clampedRequest = Math.min(requested, liveCarried);
        int stored = commitToDestination(level, gas, null, pollutantId, clampedRequest, chosen, consumeEnergy);
        if (stored < 0) {
            return false;
        }
        if (stored > 0) {
            spendGasEntity(entity, stored);
        }
        NeoForge.EVENT_BUS.post(new PumpPollutantSuckedEvent.Post(
                level, pumpPos, suctionHeadPos, branchSuction, sourcePos, chosen.destPos(),
                pollutantId, chosen.kind(), carried, stored));
        return true;
    }

    private static void spendGasEntity(GasEntity entity, int units) {
        for (int i = 0; i < units; i++) {
            if (!entity.spend()) {
                break;
            }
        }
    }

    private static final class BlockAttempt {
        private final ServerLevel level;
        private final BlockPos pumpPos;
        private final BlockPos suctionHeadPos;
        private final boolean branchSuction;
        private final ScanVolume volume;
        private final Destinations destinations;
        private final BooleanSupplier consumeEnergy;
        private int failedCandidates;
        private boolean succeeded;

        private BlockAttempt(
                ServerLevel level,
                BlockPos pumpPos,
                BlockPos suctionHeadPos,
                boolean branchSuction,
                ScanVolume volume,
                Destinations destinations,
                BooleanSupplier consumeEnergy) {
            this.level = level;
            this.pumpPos = pumpPos;
            this.suctionHeadPos = suctionHeadPos;
            this.branchSuction = branchSuction;
            this.volume = volume;
            this.destinations = destinations;
            this.consumeEnergy = consumeEnergy;
        }

        private boolean visit(BlockPos.MutableBlockPos cursor) {
            BlockState state = volume.stateAt(cursor);
            if (state == null || !(state.getBlock() instanceof AbstractGas gas)) {
                return false;
            }
            int carried = gas.getCarriedPollutionAmount(state);
            if (carried <= 0) {
                return false;
            }

            BlockPos sourcePos = cursor.immutable();
            ResourceLocation pollutantId = BuiltInRegistries.BLOCK.getKey(gas);
            ChosenDestination chosen = pickDestination(level, pumpPos, sourcePos, gas, pollutantId, carried, destinations);
            if (chosen == null) {
                failedCandidates++;
                return failedCandidates >= MAX_FAILED_CANDIDATES;
            }

            succeeded = executeBlockTransfer(
                    level, pumpPos, suctionHeadPos, branchSuction,
                    sourcePos, gas, pollutantId, carried, chosen, consumeEnergy);
            if (!succeeded) {
                failedCandidates++;
            }
            return succeeded || failedCandidates >= MAX_FAILED_CANDIDATES;
        }
    }

    private static boolean executeBlockTransfer(
            ServerLevel level,
            BlockPos pumpPos,
            BlockPos suctionHeadPos,
            boolean branchSuction,
            BlockPos sourcePos,
            AbstractGas gas,
            ResourceLocation pollutantId,
            int carried,
            ChosenDestination chosen,
            BooleanSupplier consumeEnergy) {
        PumpPollutantSuckedEvent.Pre pre = NeoForge.EVENT_BUS.post(new PumpPollutantSuckedEvent.Pre(
                level, pumpPos, suctionHeadPos, branchSuction, sourcePos, chosen.destPos(),
                pollutantId, chosen.kind(), carried));
        if (pre.isCanceled()) {
            return false;
        }

        // re-validate source after Pre in case a listener mutated the block
        if (!level.isLoaded(sourcePos)) {
            return false;
        }
        BlockState liveSourceState = level.getBlockState(sourcePos);
        if (liveSourceState.getBlock() != gas) {
            return false;
        }
        int liveCarried = gas.getCarriedPollutionAmount(liveSourceState);
        if (liveCarried <= 0) {
            return false;
        }

        int requested = pre.getAmount();
        if (requested == 0) {
            if (!consumeEnergy.getAsBoolean()) {
                return false;
            }
            gas.spend(level, sourcePos, liveCarried);
            NeoForge.EVENT_BUS.post(new PumpPollutantSuckedEvent.Post(
                    level, pumpPos, suctionHeadPos, branchSuction, sourcePos, chosen.destPos(),
                    pollutantId, chosen.kind(), carried, 0));
            return true;
        }

        int clampedRequest = Math.min(requested, liveCarried);
        BlockState fullStateToMove = clampedRequest == liveCarried ? liveSourceState : null;
        int stored = commitToDestination(level, gas, fullStateToMove, pollutantId, clampedRequest, chosen, consumeEnergy);
        if (stored < 0) {
            return false;
        }
        if (stored > 0) {
            gas.spend(level, sourcePos, stored);
        }
        NeoForge.EVENT_BUS.post(new PumpPollutantSuckedEvent.Post(
                level, pumpPos, suctionHeadPos, branchSuction, sourcePos, chosen.destPos(),
                pollutantId, chosen.kind(), carried, stored));
        return true;
    }

    // returns -1 when aborted before spending FE, otherwise actual stored units >= 0
    private static int commitToDestination(
            ServerLevel level,
            AbstractGas gas,
            @Nullable BlockState exactFullBlockState,
            ResourceLocation pollutantId,
            int requested,
            ChosenDestination chosen,
            BooleanSupplier consumeEnergy) {
        BlockPos destPos = chosen.destPos();
        if (!level.isLoaded(destPos)) {
            return -1;
        }

        if (chosen.kind() == Destination.FILTER_FRAME) {
            FilterSlot filterSlot = chosen.filterSlot();
            if (filterSlot == null
                    || level.getBlockState(destPos).getBlock() != filterSlot.block()
                    || !filterSlot.block().isActive(level, destPos)
                    || !(level.getBlockEntity(destPos) instanceof FilterFrame.BlockTile liveTile)
                    || liveTile.isRemoved()) {
                return -1;
            }
            int liveFree = filterSlot.block().getContent(liveTile).getFreeSpaceFor(gas);
            int toTransfer = Math.min(requested, liveFree);
            if (toTransfer <= 0 || !consumeEnergy.getAsBoolean()) {
                return -1;
            }
            return Math.max(0, filterSlot.block().fill(liveTile, gas, toTransfer));
        }

        if (chosen.kind() == Destination.OPEN_AIR) {
            if (!level.isEmptyBlock(destPos) || !consumeEnergy.getAsBoolean()) {
                return -1;
            }
            int pumped;
            if (exactFullBlockState != null) {
                // flag 3 so gas neighbors wake up and disperse
                level.setBlock(destPos, exactFullBlockState, Block.UPDATE_ALL);
                pumped = requested;
            } else {
                pumped = gas.pump(level, destPos, requested);
            }
            if (pumped > 0) {
                recordOpenAirRelease(level, destPos, level.getGameTime());
            }
            return pumped;
        }

        SinkSlot sinkSlot = chosen.sinkSlot();
        if (sinkSlot == null) {
            return -1;
        }
        IPollutantDestination liveDest = revalidateSink(level, sinkSlot);
        if (liveDest == null || !liveDest.isReady() || !liveDest.acceptsPollutant(pollutantId)) {
            return -1;
        }
        int simAccepted = Math.min(requested, Math.max(0, liveDest.receivePollutant(pollutantId, requested, true)));
        if (simAccepted <= 0 || !consumeEnergy.getAsBoolean()) {
            return -1;
        }
        return Math.min(simAccepted, Math.max(0, liveDest.receivePollutant(pollutantId, simAccepted, false)));
    }

    @Nullable
    private static IPollutantDestination revalidateSink(ServerLevel level, SinkSlot sinkSlot) {
        if (sinkSlot.resolver() == null) {
            return level.getCapability(PumpCapabilities.POLLUTANT_DESTINATION, sinkSlot.pos(), sinkSlot.faceOnDest());
        }
        ExternalDestination resolved = sinkSlot.resolver().resolve(level, sinkSlot.pos(), sinkSlot.faceOnDest());
        return resolved == null ? null : resolved.destination();
    }

    @Nullable
    private static ChosenDestination pickDestination(
            ServerLevel level,
            BlockPos pumpPos,
            BlockPos sourcePos,
            AbstractGas gas,
            ResourceLocation pollutantId,
            int carried,
            Destinations destinations) {
        RandomSource random = level.getRandom();

        if (!destinations.filters.isEmpty()) {
            int count = destinations.filters.size();
            int start = random.nextInt(count);
            for (int step = 0; step < count; step++) {
                FilterSlot slot = destinations.filters.get((start + step) % count);
                if (slot.content().getFreeSpaceFor(gas) > 0) {
                    return new ChosenDestination(Destination.FILTER_FRAME, slot.pos(), slot, null);
                }
            }
        }

        ChosenDestination custom = pickSink(destinations.custom, pollutantId, carried, random);
        if (custom != null) {
            return custom;
        }

        ChosenDestination external = pickSink(destinations.external, pollutantId, carried, random);
        if (external != null) {
            return external;
        }

        if (!destinations.openAir.isEmpty()
                && !isNearPumpForOpenAir(pumpPos, sourcePos)
                && !isRecentlyReleased(level, sourcePos, level.getGameTime())) {
            int count = destinations.openAir.size();
            int start = random.nextInt(count);
            for (int step = 0; step < count; step++) {
                BlockPos airPos = destinations.openAir.get((start + step) % count);
                if (level.isLoaded(airPos) && level.isEmptyBlock(airPos)) {
                    return new ChosenDestination(Destination.OPEN_AIR, airPos, null, null);
                }
            }
        }
        return null;
    }

    @Nullable
    private static ChosenDestination pickSink(
            List<SinkSlot> slots, ResourceLocation pollutantId, int carried, RandomSource random) {
        if (slots.isEmpty()) {
            return null;
        }
        int count = slots.size();
        int start = random.nextInt(count);
        for (int step = 0; step < count; step++) {
            SinkSlot slot = slots.get((start + step) % count);
            if (slot.dest().isReady()
                    && slot.dest().acceptsPollutant(pollutantId)
                    && slot.dest().receivePollutant(pollutantId, carried, true) > 0) {
                return new ChosenDestination(slot.kind(), slot.pos(), null, slot);
            }
        }
        return null;
    }

    private static boolean isNearPumpForOpenAir(BlockPos pumpPos, BlockPos sourcePos) {
        int dx = Math.abs(sourcePos.getX() - pumpPos.getX());
        int dy = sourcePos.getY() - pumpPos.getY();
        int dz = Math.abs(sourcePos.getZ() - pumpPos.getZ());
        return dx <= 1 && dz <= 1 && dy >= -1 && dy <= 1;
    }

    private static void recordOpenAirRelease(ServerLevel level, BlockPos pos, long gameTime) {
        Map<Long, Long> map = RECENT_OPEN_AIR_RELEASES.computeIfAbsent(level, ignored -> new HashMap<>());
        if (map.size() >= OPEN_AIR_CACHE_PRUNE_THRESHOLD) {
            Iterator<Map.Entry<Long, Long>> it = map.entrySet().iterator();
            while (it.hasNext()) {
                if (it.next().getValue() <= gameTime) {
                    it.remove();
                }
            }
            if (map.size() >= OPEN_AIR_CACHE_MAX_SIZE) {
                map.clear();
            }
        }
        map.put(pos.asLong(), gameTime + OPEN_AIR_RELEASE_COOLDOWN_TICKS);
    }

    private static boolean isRecentlyReleased(ServerLevel level, BlockPos pos, long gameTime) {
        Map<Long, Long> map = RECENT_OPEN_AIR_RELEASES.get(level);
        if (map == null || map.isEmpty()) {
            return false;
        }
        Long expiry = map.get(pos.asLong());
        if (expiry == null) {
            return false;
        }
        if (expiry <= gameTime) {
            map.remove(pos.asLong());
            return false;
        }
        return true;
    }

    private record FilterSlot(BlockPos pos, FilterFrame block, FilterFrame.BlockTile tile, IStorage.Content content) {
    }

    private record SinkSlot(
            BlockPos pos,
            Direction faceOnDest,
            IPollutantDestination dest,
            Destination kind,
            @Nullable ExternalDestinationResolver resolver) {
    }

    private record ChosenDestination(
            Destination kind,
            BlockPos destPos,
            @Nullable FilterSlot filterSlot,
            @Nullable SinkSlot sinkSlot) {
    }

    public static final class Destinations {
        static final Destinations EMPTY = new Destinations(List.of(), List.of(), List.of(), List.of());

        private final List<FilterSlot> filters;
        private final List<SinkSlot> custom;
        private final List<SinkSlot> external;
        private final List<BlockPos> openAir;

        private Destinations(
                List<FilterSlot> filters,
                List<SinkSlot> custom,
                List<SinkSlot> external,
                List<BlockPos> openAir) {
            this.filters = filters;
            this.custom = custom;
            this.external = external;
            this.openAir = openAir;
        }

        public DestinationAvailability availability() {
            if (!filters.isEmpty() || !custom.isEmpty() || !external.isEmpty()) {
                return DestinationAvailability.READY_SINK;
            }
            if (!openAir.isEmpty()) {
                return DestinationAvailability.OPEN_AIR_ONLY;
            }
            return DestinationAvailability.BLOCKED;
        }

        boolean acceptsBlockState(BlockState state) {
            if (!(state.getBlock() instanceof AbstractGas gas)) {
                return false;
            }
            if (!openAir.isEmpty()) {
                return true;
            }
            for (FilterSlot filter : filters) {
                if (filter.content().getFreeSpaceFor(gas) > 0) {
                    return true;
                }
            }
            if (!custom.isEmpty() || !external.isEmpty()) {
                ResourceLocation id = BuiltInRegistries.BLOCK.getKey(gas);
                for (SinkSlot slot : custom) {
                    if (slot.dest().acceptsPollutant(id) && slot.dest().receivePollutant(id, 1, true) > 0) {
                        return true;
                    }
                }
                for (SinkSlot slot : external) {
                    if (slot.dest().acceptsPollutant(id) && slot.dest().receivePollutant(id, 1, true) > 0) {
                        return true;
                    }
                }
            }
            return false;
        }
    }
}
