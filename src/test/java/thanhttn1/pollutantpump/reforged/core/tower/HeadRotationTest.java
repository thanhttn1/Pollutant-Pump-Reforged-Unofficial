/*
 * Pollutant Pump Reforged Unofficial
 * Copyright (C) 2026 thanhtnt2
 * SPDX-License-Identifier: GPL-3.0-only
 */
package thanhttn1.pollutantpump.reforged.core.tower;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class HeadRotationTest {

    @Test
    void skipsCleanBranchesWithoutThrottlingPollutedTrunk() {
        HeadRotation rotation = new HeadRotation();
        int slots = 11;
        int trunkHits = 0;

        for (int op = 0; op < 100; op++) {
            int[] hitSlot = {-1};
            HeadRotation.Outcome outcome = rotation.runAttempt(
                    slots,
                    1000,
                    1000,
                    4,
                    slot -> slot == 0 ? 40 : 100,
                    (slot, cost) -> {
                        if (slot == 0) {
                            hitSlot[0] = 0;
                            return true;
                        }
                        return false;
                    });
            assertEquals(HeadRotation.Outcome.SUCCEEDED, outcome);
            assertEquals(0, hitSlot[0]);
            trunkHits++;
        }
        assertEquals(100, trunkHits);
    }

    @Test
    void antiStarvationReservationGuaranteesBranchSuctionUnderTricklePower() {
        HeadRotation rotation = new HeadRotation();
        int trunkCost = 40;
        int branchCost = 116;
        int capacity = 1000;
        int antiStarvation = 4;

        double acc = 0.0;
        int energy = 40;
        int trunkOps = 0;
        int branchOps = 0;
        int nextOpTick = 0;

        for (int t = 0; t < 10_000; t++) {
            acc += 0.33;
            int add = (int) acc;
            if (add > 0) {
                energy = Math.min(capacity, energy + add);
                acc -= add;
            }
            if (energy < trunkCost || t < nextOpTick) {
                continue;
            }
            final int[] spent = {0};
            final int[] chosen = {-1};
            HeadRotation.Outcome outcome = rotation.runAttempt(
                    2,
                    energy,
                    capacity,
                    antiStarvation,
                    slot -> slot == 0 ? trunkCost : branchCost,
                    (slot, cost) -> {
                        spent[0] = cost;
                        chosen[0] = slot;
                        return true;
                    });
            if (outcome == HeadRotation.Outcome.SUCCEEDED) {
                energy -= spent[0];
                if (chosen[0] == 0) {
                    trunkOps++;
                } else {
                    branchOps++;
                }
            }
            nextOpTick = t + 60;
        }

        assertTrue(trunkOps > 0);
        assertTrue(branchOps > 0, "Branch starved under 0.33 FE/t trickle: trunk=" + trunkOps + " branch=" + branchOps);
        assertTrue(trunkOps <= (branchOps + 1) * (antiStarvation + 1));
    }

    @Test
    void returnsAllEmptyOnlyWhenAllCheckedHeadsFail() {
        HeadRotation rotation = new HeadRotation();
        int[] attempts = {0};
        HeadRotation.Outcome empty = rotation.runAttempt(
                3, 1000, 1000, 4,
                slot -> slot == 0 ? 40 : 100,
                (slot, cost) -> {
                    attempts[0]++;
                    return false;
                });
        assertEquals(HeadRotation.Outcome.ALL_EMPTY, empty);
        assertEquals(3, attempts[0]);

        HeadRotation.Outcome hit = rotation.runAttempt(
                3, 1000, 1000, 4,
                slot -> slot == 0 ? 40 : 100,
                (slot, cost) -> slot == 2);
        assertEquals(HeadRotation.Outcome.SUCCEEDED, hit);
        assertEquals(0, rotation.getTrunkOpsSinceBranch());
    }

    @Test
    void multiLengthBranchFairnessPreventsLongBranchStarvationBehindShortBranch() {
        HeadRotation rotation = new HeadRotation();
        int[] costs = {40, 80, 156};
        int capacity = 1000;
        int antiStarvation = 4;

        double acc = 0.0;
        int energy = 40;
        int[] hits = new int[3];
        int nextOpTick = 0;

        for (int t = 0; t < 10_000; t++) {
            acc += 0.66;
            int add = (int) acc;
            if (add > 0) {
                energy = Math.min(capacity, energy + add);
                acc -= add;
            }
            if (energy < costs[0] || t < nextOpTick) {
                continue;
            }
            final int[] spent = {0};
            final int[] chosen = {-1};
            HeadRotation.Outcome outcome = rotation.runAttempt(
                    3,
                    energy,
                    capacity,
                    antiStarvation,
                    slot -> costs[slot],
                    (slot, cost) -> {
                        spent[0] = cost;
                        chosen[0] = slot;
                        return true;
                    });
            if (outcome == HeadRotation.Outcome.SUCCEEDED) {
                energy -= spent[0];
                hits[chosen[0]]++;
            }
            nextOpTick = t + 60;
        }

        assertTrue(hits[0] > 0, "trunk had 0 ops");
        assertTrue(hits[1] > 0, "short branch had 0 ops");
        assertTrue(hits[2] > 0, "long branch (156 FE) starved behind short branch (80 FE): hits=["
                + hits[0] + ", " + hits[1] + ", " + hits[2] + "]");
    }
}
