/*
 * Pollutant Pump Reforged Unofficial - public API
 * Copyright (C) 2026 thanhtnt2
 * SPDX-License-Identifier: GPL-3.0-only
 */
package thanhttn1.pollutantpump.reforged.api.event;

import java.util.Objects;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.bus.api.Event;
import net.neoforged.bus.api.ICancellableEvent;

public abstract class PumpPollutantSuckedEvent extends Event {

    public enum Destination {
        FILTER_FRAME,
        CHEMICAL_HANDLER,
        CUSTOM,
        OPEN_AIR
    }

    private final ServerLevel level;
    private final BlockPos pumpPos;
    private final BlockPos suctionHeadPos;
    private final boolean branchSuction;
    private final BlockPos sourcePos;
    private final BlockPos destinationPos;
    private final ResourceLocation pollutantId;
    private final Destination destination;
    private final int carriedAmount;
    private int amount;

    protected PumpPollutantSuckedEvent(
            ServerLevel level,
            BlockPos pumpPos,
            BlockPos suctionHeadPos,
            boolean branchSuction,
            BlockPos sourcePos,
            BlockPos destinationPos,
            ResourceLocation pollutantId,
            Destination destination,
            int carriedAmount,
            int amount) {
        this.level = Objects.requireNonNull(level, "level");
        this.pumpPos = Objects.requireNonNull(pumpPos, "pumpPos").immutable();
        this.suctionHeadPos = Objects.requireNonNull(suctionHeadPos, "suctionHeadPos").immutable();
        this.branchSuction = branchSuction;
        this.sourcePos = Objects.requireNonNull(sourcePos, "sourcePos").immutable();
        this.destinationPos = Objects.requireNonNull(destinationPos, "destinationPos").immutable();
        this.pollutantId = Objects.requireNonNull(pollutantId, "pollutantId");
        this.destination = Objects.requireNonNull(destination, "destination");
        this.carriedAmount = Math.max(0, carriedAmount);
        this.amount = Math.clamp(amount, 0, this.carriedAmount);
    }

    public ServerLevel getLevel() {
        return level;
    }

    public BlockPos getPumpPos() {
        return pumpPos;
    }

    public BlockPos getSuctionHeadPos() {
        return suctionHeadPos;
    }

    public boolean isBranchSuction() {
        return branchSuction;
    }

    public BlockPos getSourcePos() {
        return sourcePos;
    }

    public BlockPos getDestinationPos() {
        return destinationPos;
    }

    public ResourceLocation getPollutantId() {
        return pollutantId;
    }

    public Destination getDestination() {
        return destination;
    }

    public int getAmount() {
        return amount;
    }

    public int getCarriedAmount() {
        return carriedAmount;
    }

    protected final void applyAmount(int newAmount) {
        this.amount = Math.clamp(newAmount, 0, carriedAmount);
    }

    public static class Pre extends PumpPollutantSuckedEvent implements ICancellableEvent {

        public Pre(
                ServerLevel level,
                BlockPos pumpPos,
                BlockPos suctionHeadPos,
                boolean branchSuction,
                BlockPos sourcePos,
                BlockPos destinationPos,
                ResourceLocation pollutantId,
                Destination destination,
                int carriedAmount) {
            super(level, pumpPos, suctionHeadPos, branchSuction, sourcePos, destinationPos,
                    pollutantId, destination, carriedAmount, carriedAmount);
        }

        public void setAmount(int amount) {
            applyAmount(amount);
        }
    }

    public static class Post extends PumpPollutantSuckedEvent {

        public Post(
                ServerLevel level,
                BlockPos pumpPos,
                BlockPos suctionHeadPos,
                boolean branchSuction,
                BlockPos sourcePos,
                BlockPos destinationPos,
                ResourceLocation pollutantId,
                Destination destination,
                int carriedAmount,
                int amount) {
            super(level, pumpPos, suctionHeadPos, branchSuction, sourcePos, destinationPos,
                    pollutantId, destination, carriedAmount, amount);
        }
    }
}
