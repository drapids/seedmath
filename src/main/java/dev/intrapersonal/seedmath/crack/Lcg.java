package dev.intrapersonal.seedmath.crack;

public final class Lcg {
    public static final long MULT = 0x5DEECE66DL;
    public static final long ADD = 0xBL;
    public static final long MASK = (1L << 48) - 1;
    public static final long MULT_INV = 0xDFE05BCB1365L;

    private Lcg() {
    }

    public static long scramble(long seed) {
        return (seed ^ MULT) & MASK;
    }

    public static long step(long state) {
        return (state * MULT + ADD) & MASK;
    }

    public static long back(long state) {
        return ((state - ADD) * MULT_INV) & MASK;
    }

    public static long regionSeed(long structureSeed, int x, int z, int salt) {
        return x * 341873128712L + z * 132897987541L + structureSeed + salt;
    }

    public static int nextInt(long[] state, int bound) {
        if ((bound & -bound) == bound) {
            state[0] = step(state[0]);
            return (int) ((bound * (state[0] >>> 17)) >> 31);
        }
        int sample;
        int value;
        do {
            state[0] = step(state[0]);
            sample = (int) (state[0] >>> 17);
            value = sample % bound;
        } while (sample - value + (bound - 1) < 0);
        return value;
    }
}
