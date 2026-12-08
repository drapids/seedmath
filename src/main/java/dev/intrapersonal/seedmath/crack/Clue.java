package dev.intrapersonal.seedmath.crack;

public sealed interface Clue permits SpreadClue, TreasureClue {

    boolean matches(long structureSeed);

    boolean matchesLow(long low, int bits);

    double bits();

    int chunkX();

    int chunkZ();

    String label();
}
