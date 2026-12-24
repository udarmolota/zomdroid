package com.zomdroid.game;

import java.util.regex.Pattern;

/**
 * Phones on which Build 42 may start but is expected to run out of memory: the player is told before
 * the install and may go on without our support. The full table is in the README.
 */
public final class Build42Requirements {
    /** A phone sold with 8 GB reports 6.9-7.6 GB, one with 6 GB about 5.5 (field reports). */
    private static final long MIN_MEM_KB = 6_500L * 1024;
    /** Mali-G57 (Helio G99, Dimensity 700 and 6000 series, Unisoc T7xx) and the smaller ones before it. */
    private static final Pattern WEAK_GPU = Pattern.compile("(?i)\\bmali-g(31|51|52|57)(?![0-9])");

    private Build42Requirements() {}

    /** An unknown memory size or GPU counts as good enough. */
    public static boolean isBelow(long totalMemKb, String glRenderer) {
        return totalMemKb > 0 && totalMemKb < MIN_MEM_KB
                || glRenderer != null && WEAK_GPU.matcher(glRenderer).find();
    }
}
