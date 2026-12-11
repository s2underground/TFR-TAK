package com.atakmap.android.tfr.plugin.core;

/**
 * Java 8 Math and Double helpers that Android only has from 7 (API 24).
 * The Android build backports them on its own (1.2's APK carries
 * ExternalSyntheticBackport classes for them), but the core keeps to plain
 * Java 7 library calls so it never depends on that; see CoreBoundaryTest.
 * Results are the same as Math.floorDiv, Math.floorMod and Double.hashCode.
 */
public final class Num {

    private Num() {
    }

    /** Largest whole number not above x / y (rounds toward minus infinity). */
    public static long floorDiv(long x, long y) {
        long q = x / y;
        // Truncation rounded up when the signs differ and there is a remainder.
        return (x % y != 0 && (x ^ y) < 0) ? q - 1 : q;
    }

    /** x - floorDiv(x, y) * y: has the sign of y. */
    public static long floorMod(long x, long y) {
        return x - floorDiv(x, y) * y;
    }

    /** x - floorDiv(x, y) * y: has the sign of y. */
    public static int floorMod(int x, int y) {
        int m = x % y;
        return (m == 0 || (m ^ y) >= 0) ? m : m + y;
    }

    /** As Double.hashCode(d). */
    public static int hash(double d) {
        long bits = Double.doubleToLongBits(d);
        return (int) (bits ^ (bits >>> 32));
    }
}
