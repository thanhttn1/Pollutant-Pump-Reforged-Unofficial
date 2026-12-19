/*
 * Pollutant Pump Reforged Unofficial
 * Copyright (C) 2026 thanhtnt2
 *
 * Added in 1.1.0 (2026-11-02): round robin over the tower top and the branch heads.
 * Modified: scan-until-hit scheduling with per-slot branch anti-starvation reservation (2026-12-19, 2.0.0).
 *
 * SPDX-License-Identifier: GPL-3.0-only
 */
package thanhttn1.pollutantpump.reforged.core.tower;

import java.util.function.IntUnaryOperator;

public final class HeadRotation {

    private int next;
    private int reservedSlot = -1;
    private int cheaperOpsSinceSkip;

    public enum Outcome {
        SUCCEEDED,
        ALL_EMPTY,
        RESERVED_FOR_BRANCH
    }

    @FunctionalInterface
    public interface SlotAttempt {
        boolean trySlot(int slot, int cost);
    }

    public Outcome runAttempt(
            int slots,
            int storedEnergy,
            int capacity,
            int antiStarvationLimit,
            IntUnaryOperator costOfSlot,
            SlotAttempt attempt) {
        if (slots <= 0) {
            clearReservation();
            return Outcome.ALL_EMPTY;
        }
        if (slots == 1) {
            clearReservation();
            int cost = costOfSlot.applyAsInt(0);
            if (storedEnergy < cost) {
                return Outcome.ALL_EMPTY;
            }
            return attempt.trySlot(0, cost) ? Outcome.SUCCEEDED : Outcome.ALL_EMPTY;
        }

        if (reservedSlot <= 0 || reservedSlot >= slots || costOfSlot.applyAsInt(reservedSlot) > capacity) {
            clearReservation();
        }

        int alreadyCheckedSlot = -1;
        if (antiStarvationLimit > 0 && reservedSlot > 0 && cheaperOpsSinceSkip >= antiStarvationLimit) {
            int target = reservedSlot;
            int reservedCost = costOfSlot.applyAsInt(target);
            if (storedEnergy < reservedCost) {
                return Outcome.RESERVED_FOR_BRANCH;
            }
            clearReservation();
            next = (target + 1) % slots;
            if (attempt.trySlot(target, reservedCost)) {
                return Outcome.SUCCEEDED;
            }
            // reserved branch was clean, fall through to check other slots in the same tick
            alreadyCheckedSlot = target;
        }

        int start = Math.floorMod(next, slots);
        boolean checkedAny = alreadyCheckedSlot >= 0;
        int firstSkippedBranch = -1;

        for (int step = 0; step < slots; step++) {
            int slot = (start + step) % slots;
            if (slot == alreadyCheckedSlot) {
                continue;
            }
            int cost = costOfSlot.applyAsInt(slot);
            if (storedEnergy < cost) {
                if (slot > 0 && cost <= capacity && firstSkippedBranch < 0) {
                    firstSkippedBranch = slot;
                }
                continue;
            }
            checkedAny = true;
            next = (slot + 1) % slots;
            if (attempt.trySlot(slot, cost)) {
                if (slot == reservedSlot) {
                    clearReservation();
                } else if (reservedSlot > 0) {
                    cheaperOpsSinceSkip++;
                } else if (firstSkippedBranch > 0) {
                    reservedSlot = firstSkippedBranch;
                    cheaperOpsSinceSkip = 1;
                }
                return Outcome.SUCCEEDED;
            }
        }
        return checkedAny ? Outcome.ALL_EMPTY : Outcome.RESERVED_FOR_BRANCH;
    }

    public void reset() {
        clearReservation();
    }

    public int getTrunkOpsSinceBranch() {
        return cheaperOpsSinceSkip;
    }

    public int getReservedSlot() {
        return reservedSlot;
    }

    private void clearReservation() {
        reservedSlot = -1;
        cheaperOpsSinceSkip = 0;
    }
}
