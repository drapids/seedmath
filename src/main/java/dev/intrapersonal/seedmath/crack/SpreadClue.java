package dev.intrapersonal.seedmath.crack;

public record SpreadClue(String label, int salt, int spacing, int separation, int rarity, int chunkX, int chunkZ) implements Clue {

    public SpreadClue(String label, int salt, int spacing, int separation, int chunkX, int chunkZ) {
        this(label, salt, spacing, separation, 1, chunkX, chunkZ);
    }

    public static SpreadClue desertPyramid(int chunkX, int chunkZ) {
        return new SpreadClue("desert pyramid", 14357617, 32, 8, chunkX, chunkZ);
    }

    public static SpreadClue jungleTemple(int chunkX, int chunkZ) {
        return new SpreadClue("jungle temple", 14357619, 32, 8, chunkX, chunkZ);
    }

    public static SpreadClue swampHut(int chunkX, int chunkZ) {
        return new SpreadClue("swamp hut", 14357620, 32, 8, chunkX, chunkZ);
    }

    public static SpreadClue shipwreck(int chunkX, int chunkZ) {
        return new SpreadClue("shipwreck", 165745295, 24, 4, chunkX, chunkZ);
    }

    public static SpreadClue ruinedPortal(int chunkX, int chunkZ) {
        return new SpreadClue("ruined portal", 34222645, 40, 15, chunkX, chunkZ);
    }

    public static SpreadClue village(int chunkX, int chunkZ) {
        return new SpreadClue("village", 10387312, 34, 8, chunkX, chunkZ);
    }

    public static SpreadClue outpost(int chunkX, int chunkZ) {
        return new SpreadClue("outpost", 165745296, 32, 8, 5, chunkX, chunkZ);
    }

    public int range() {
        return spacing - separation;
    }

    public int regionX() {
        return Math.floorDiv(chunkX, spacing);
    }

    public int regionZ() {
        return Math.floorDiv(chunkZ, spacing);
    }

    public int offsetX() {
        return chunkX - regionX() * spacing;
    }

    public int offsetZ() {
        return chunkZ - regionZ() * spacing;
    }

    public long saltedSeed(long structureSeed) {
        return Lcg.regionSeed(structureSeed, regionX(), regionZ(), salt);
    }

    public boolean isPossible() {
        return offsetX() < range() && offsetZ() < range();
    }

    @Override
    public boolean matches(long structureSeed) {
        return isPlacedAt(structureSeed) && passesRarity(structureSeed);
    }

    public boolean passesRarity(long structureSeed) {
        if (rarity == 1) {
            return true;
        }
        long state = Lcg.step(Lcg.scramble((long) ((chunkX >> 4) ^ (chunkZ >> 4) << 4) ^ structureSeed));
        int sample;
        int value;
        do {
            state = Lcg.step(state);
            sample = (int) (state >>> 17);
            value = sample % rarity;
        } while (sample - value + (rarity - 1) < 0);
        return value == 0;
    }

    private boolean isPlacedAt(long structureSeed) {
        int n = range();
        long first = Lcg.step(Lcg.scramble(saltedSeed(structureSeed)));
        int sample = (int) (first >>> 17);
        if (sample - sample % n + n - 1 < 0) {
            return slowMatches(structureSeed);
        }
        if (sample % n != offsetX()) {
            return false;
        }
        sample = (int) (Lcg.step(first) >>> 17);
        if (sample - sample % n + n - 1 < 0) {
            return slowMatches(structureSeed);
        }
        return sample % n == offsetZ();
    }

    private boolean slowMatches(long structureSeed) {
        long[] state = {Lcg.scramble(saltedSeed(structureSeed))};
        return Lcg.nextInt(state, range()) == offsetX() && Lcg.nextInt(state, range()) == offsetZ();
    }

    public int liftBits() {
        int n = range();
        if ((n & -n) == n) {
            return 0;
        }
        return Integer.numberOfTrailingZeros(n);
    }

    @Override
    public boolean matchesLow(long low, int bits) {
        int k = liftBits();
        if (k == 0 || 17 + k > bits) {
            return true;
        }
        long lowMask = (1L << bits) - 1;
        long checkMask = (1L << k) - 1;
        long state = Lcg.scramble(saltedSeed(low)) & lowMask;
        state = Lcg.step(state) & lowMask;
        if (((state >>> 17) & checkMask) != (offsetX() & checkMask)) {
            return false;
        }
        state = Lcg.step(state) & lowMask;
        return ((state >>> 17) & checkMask) == (offsetZ() & checkMask);
    }

    @Override
    public double bits() {
        return (2 * Math.log(range()) + Math.log(rarity)) / Math.log(2);
    }
}
