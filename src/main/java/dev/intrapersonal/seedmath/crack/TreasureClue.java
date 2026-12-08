package dev.intrapersonal.seedmath.crack;

public record TreasureClue(int chunkX, int chunkZ) implements Clue {

    public static final int SALT = 10387320;
    public static final int LIMIT = 167773;

    public long saltedSeed(long structureSeed) {
        return Lcg.regionSeed(structureSeed, chunkX, chunkZ, SALT);
    }

    @Override
    public boolean matches(long structureSeed) {
        long state = Lcg.step(Lcg.scramble(saltedSeed(structureSeed)));
        return (state >>> 24) < LIMIT;
    }

    @Override
    public boolean matchesLow(long low, int bits) {
        return true;
    }

    @Override
    public double bits() {
        return 24 - Math.log(LIMIT) / Math.log(2);
    }

    @Override
    public String label() {
        return "buried treasure";
    }
}
