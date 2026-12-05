/*
 * Pollutant Pump Reforged Unofficial
 * Copyright (C) 2026 thanhtnt2
 *
 * Added in 1.1.0 (2026-11-02): round robin over the tower top and the branch heads.
 *
 * SPDX-License-Identifier: GPL-3.0-only
 */
package thanhttn1.pollutantpump.reforged.core.tower;

/**
 * Picks the suction mouth for the next operation (slot 0 = tower top, slot 1.. = branch heads) and says when the
 * pump may back off: after as many empty attempts in a row as there are slots, so one dead branch doesn't slow the
 * rest. With a single slot it behaves like the pump did before branches existed.
 */
public final class HeadRotation {

    private int next;
    private int failedInRow;

    /** @return the slot for the next operation, in {@code [0, slots)} */
    public int pick(int slots) {
        if (slots <= 1) {
            return 0;
        }
        int slot = Math.floorMod(next, slots);
        next = slot + 1;
        return slot;
    }

    public void onSuccess() {
        failedInRow = 0;
    }

    /** @return true after {@code slots} failed attempts in a row, meaning the idle wait should grow */
    public boolean onFailure(int slots) {
        if (++failedInRow >= Math.max(slots, 1)) {
            failedInRow = 0;
            return true;
        }
        return false;
    }

    public void reset() {
        failedInRow = 0;
    }
}
