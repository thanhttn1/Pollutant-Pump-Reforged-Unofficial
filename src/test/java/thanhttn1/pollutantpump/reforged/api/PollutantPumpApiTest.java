/*
 * Pollutant Pump Reforged Unofficial
 * Copyright (C) 2026 thanhtnt2
 * SPDX-License-Identifier: GPL-3.0-only
 */
package thanhttn1.pollutantpump.reforged.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Test;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import thanhttn1.pollutantpump.reforged.api.capability.IPollutantDestination;
import thanhttn1.pollutantpump.reforged.api.capability.IPumpStatus;
import thanhttn1.pollutantpump.reforged.api.event.PumpPollutantSuckedEvent;
import thanhttn1.pollutantpump.reforged.core.config.PumpConfig;

class PollutantPumpApiTest {

    private static PumpPollutantSuckedEvent.Pre allocatePreEvent(int carriedAmount) throws Exception {
        Class<?> unsafeClass = Class.forName("sun.misc.Unsafe");
        Field theUnsafe = unsafeClass.getDeclaredField("theUnsafe");
        theUnsafe.setAccessible(true);
        Object unsafe = theUnsafe.get(null);
        Method allocate = unsafeClass.getMethod("allocateInstance", Class.class);
        PumpPollutantSuckedEvent.Pre event = (PumpPollutantSuckedEvent.Pre) allocate.invoke(
                unsafe, PumpPollutantSuckedEvent.Pre.class);
        Field carriedField = PumpPollutantSuckedEvent.class.getDeclaredField("carriedAmount");
        carriedField.setAccessible(true);
        carriedField.setInt(event, carriedAmount);
        Field amountField = PumpPollutantSuckedEvent.class.getDeclaredField("amount");
        amountField.setAccessible(true);
        amountField.setInt(event, carriedAmount);
        return event;
    }

    @Test
    void preEventClampsSetAmountStrictlyToZeroThroughCarriedAmount() throws Exception {
        PumpPollutantSuckedEvent.Pre event = allocatePreEvent(3);

        assertEquals(3, event.getCarriedAmount());
        assertEquals(3, event.getAmount());

        event.setAmount(100);
        assertEquals(3, event.getAmount());

        event.setAmount(Integer.MAX_VALUE);
        assertEquals(3, event.getAmount());

        event.setAmount(-5);
        assertEquals(0, event.getAmount());

        event.setAmount(Integer.MIN_VALUE);
        assertEquals(0, event.getAmount());

        event.setAmount(2);
        assertEquals(2, event.getAmount());

        event.setAmount(0);
        assertEquals(0, event.getAmount());

        event.setCanceled(true);
        assertTrue(event.isCanceled());
        event.setCanceled(false);
        assertFalse(event.isCanceled());
    }

    @Test
    void eventConstructorRejectsNullArguments() {
        ResourceLocation carbon = ResourceLocation.fromNamespaceAndPath("adpother", "carbon");
        assertThrows(NullPointerException.class, () -> new PumpPollutantSuckedEvent.Pre(
                null, BlockPos.ZERO, BlockPos.ZERO, false, BlockPos.ZERO, BlockPos.ZERO,
                carbon, PumpPollutantSuckedEvent.Destination.OPEN_AIR, 1));
    }

    @Test
    void pumpStatusDefaultMethodsMatchOperationStateAndTowerTop() {
        for (IPumpStatus.OperationState state : IPumpStatus.OperationState.values()) {
            IPumpStatus withTower = stubStatus(state, Optional.of(new BlockPos(0, 68, 0)));
            assertEquals(state == IPumpStatus.OperationState.WORKING, withTower.isWorking());
            assertTrue(withTower.isTowerConnected());

            IPumpStatus withoutTower = stubStatus(state, Optional.empty());
            assertFalse(withoutTower.isTowerConnected());
        }

        IPollutantDestination defaultReady = new IPollutantDestination() {
            @Override
            public boolean acceptsPollutant(ResourceLocation pollutantId) {
                return true;
            }

            @Override
            public int receivePollutant(ResourceLocation pollutantId, int amount, boolean simulate) {
                return amount;
            }
        };
        assertTrue(defaultReady.isReady());
    }

    @Test
    void mekanismMappingValidatorAcceptsValidEntriesAndRejectsMalformedOnes() {
        assertTrue(PumpConfig.isValidMekanismMapping("adpother:sulfur=mekanism:sulfur_dioxide=25"));
        assertTrue(PumpConfig.isValidMekanismMapping(" adpother:carbon = mekanism:carbon = 5 "));
        assertTrue(PumpConfig.isValidMekanismMapping("mymod:gas_1=other:chem.a/b=1"));

        assertFalse(PumpConfig.isValidMekanismMapping(null));
        assertFalse(PumpConfig.isValidMekanismMapping(123));
        assertFalse(PumpConfig.isValidMekanismMapping(""));
        assertFalse(PumpConfig.isValidMekanismMapping("adpother:sulfur=mekanism:sulfur_dioxide"));
        assertFalse(PumpConfig.isValidMekanismMapping("adpother:sulfur=mekanism:sulfur_dioxide=25=extra"));
        assertFalse(PumpConfig.isValidMekanismMapping("sulfur=mekanism:sulfur_dioxide=25"));
        assertFalse(PumpConfig.isValidMekanismMapping("adpother:sulfur=sulfur_dioxide=25"));
        assertFalse(PumpConfig.isValidMekanismMapping(":sulfur=mekanism:sulfur_dioxide=25"));
        assertFalse(PumpConfig.isValidMekanismMapping("adpother:sulfur=mekanism:sulfur_dioxide=0"));
        assertFalse(PumpConfig.isValidMekanismMapping("adpother:sulfur=mekanism:sulfur_dioxide=-10"));
        assertFalse(PumpConfig.isValidMekanismMapping("adpother:sulfur=mekanism:sulfur_dioxide=abc"));
        assertFalse(PumpConfig.isValidMekanismMapping("adpother:UPPER=mekanism:sulfur_dioxide=25"));
    }

    private static IPumpStatus stubStatus(IPumpStatus.OperationState state, Optional<BlockPos> top) {
        return new IPumpStatus() {
            @Override public OperationState getOperationState() { return state; }
            @Override public Optional<BlockPos> getTowerTop() { return top; }
            @Override public int getStoredEnergy() { return 0; }
            @Override public int getEnergyCapacity() { return 1000; }
            @Override public int getEnergyPerOperation() { return 40; }
            @Override public int getHorizontalRadius() { return 5; }
            @Override public int getVerticalRange() { return 1; }
            @Override public int getBranchHeadCount() { return 0; }
            @Override public List<BlockPos> getBranchHeads() { return List.of(); }
            @Override public int getMaxBranchEnergyCost() { return 0; }
            @Override public boolean isBranchNetworkTruncated() { return false; }
        };
    }
}
