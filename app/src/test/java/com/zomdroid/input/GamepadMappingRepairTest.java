package com.zomdroid.input;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class GamepadMappingRepairTest {
    private static final int LT_AXIS = (1 << 24) | 4, RT_AXIS = (1 << 24) | 5;
    private static final int L2_BUTTON = (2 << 24) | 104, R2_BUTTON = (2 << 24) | 105;

    private static int[] mapping(int lt, int rt) {
        return new int[]{96, 97, 99, 100, 102, 103, 109, 108, 110, 106, 107, 0, 0, 0, 0, lt, rt};
    }

    /** What the mapper saved for a GameSir X5 Lite (report 27122026_1444). */
    @Test
    public void oneLeftTriggerPressSavedTwice() {
        int[] m = mapping(LT_AXIS, L2_BUTTON);
        assertTrue(GamepadManager.repairDoubledLeftTrigger(m));
        assertArrayEquals(mapping(LT_AXIS, RT_AXIS), m);
        assertFalse(GamepadManager.repairDoubledLeftTrigger(m));
    }

    /** The same player's workaround, two different buttons crosswise, and other working mappings. */
    @Test
    public void workingMappingsAreLeftAlone() {
        int[][] good = {{R2_BUTTON, L2_BUTTON}, {L2_BUTTON, R2_BUTTON}, {LT_AXIS, RT_AXIS},
                {LT_AXIS, R2_BUTTON}, {0, 0}};
        for (int[] g : good) {
            int[] m = mapping(g[0], g[1]);
            assertFalse(GamepadManager.repairDoubledLeftTrigger(m));
            assertArrayEquals(mapping(g[0], g[1]), m);
        }
        assertFalse(GamepadManager.repairDoubledLeftTrigger(new int[11]));
    }
}
