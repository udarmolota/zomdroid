package com.zomdroid.game;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class Build42RequirementsTest {
    private static boolean below(double gb, String gpu) {
        return Build42Requirements.isBelow((long) (gb * 1024 * 1024), gpu);
    }

    @Test
    public void weakGpuIsBelowWhateverTheMemory() {
        assertTrue(below(7.5, "Mali-G57 MC2"));
        assertTrue(below(11.0, "Mali-G57"));
        assertTrue(below(7.5, "Mali-G52 MC2"));
    }

    @Test
    public void sixGigabytesAreBelow() {
        assertTrue(below(5.5, "Adreno (TM) 740"));
        assertTrue(below(3.6, "Mali-G610 MC4"));
    }

    @Test
    public void eightGigabytesWithABetterGpuPass() {
        assertFalse(below(6.9, "Adreno (TM) 740"));   // Galaxy S23
        assertFalse(below(7.3, "Mali-G610 MC4"));
        assertFalse(below(7.3, "Mali-G615 MC2"));
        assertFalse(below(11.0, "Mali-G720-Immortalis MC12"));
    }

    @Test
    public void unknownPasses() {
        assertFalse(below(0, null));
        assertFalse(below(7.5, null));
    }
}
