package dev.intrapersonal.seedmath.crack;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.OptionalLong;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ForkJoinPool;
import java.util.concurrent.ForkJoinWorkerThread;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.IntStream;

public final class SeedSolver {
    public static final int LIFT = 20;
    public static final double HASH_BUDGET_BITS = 30;
    public static final double SEARCH_BUDGET = 1.2e12;

    private static final long LOW_MASK = (1L << LIFT) - 1;
    private static final int SLICES = 64;
    private static final int MAX_CANDIDATES = 1 << 17;
    private static final ForkJoinPool POOL = new ForkJoinPool(
        Math.max(1, Runtime.getRuntime().availableProcessors() / 2),
        pool -> {
            ForkJoinWorkerThread thread = ForkJoinPool.defaultForkJoinWorkerThreadFactory.newThread(pool);
            thread.setName("seedmath-solver-" + thread.getPoolIndex());
            thread.setDaemon(true);
            thread.setPriority(Thread.MIN_PRIORITY);
            return thread;
        },
        null,
        false
    );

    private final List<Clue> clues;
    private volatile Clue[] checks = new Clue[0];
    private final long hashedSeed;
    private final AtomicBoolean cancelled;
    private final AtomicLong work = new AtomicLong();
    private volatile long totalWork = 1;
    private volatile String stage = "waiting";
    private volatile int lastCandidateCount = -1;
    private volatile boolean overflowed;

    public SeedSolver(List<Clue> clues, long hashedSeed, AtomicBoolean cancelled) {
        this.clues = List.copyOf(new LinkedHashSet<>(clues));
        this.hashedSeed = hashedSeed;
        this.cancelled = cancelled;
    }

    public static double totalBits(List<Clue> clues) {
        return new LinkedHashSet<>(clues).stream().mapToDouble(Clue::bits).sum();
    }

    public static boolean enoughInfo(List<Clue> clues) {
        return totalBits(clues) >= 64 - HASH_BUDGET_BITS;
    }

    public double progress() {
        return Math.min(1.0, (double) work.get() / totalWork);
    }

    public boolean overflowed() {
        return overflowed;
    }

    public int candidateCount() {
        return lastCandidateCount;
    }

    public String stage() {
        return stage;
    }

    public long[] survivingLows() {
        return POOL.submit(() -> IntStream.range(0, 1 << LIFT).parallel()
            .filter(low -> clues.stream().allMatch(c -> c.matchesLow(low, LIFT)))
            .mapToLong(low -> low)
            .toArray()).join();
    }

    public double estimatedWork(long[] lows) {
        return lows.length * perLowCount(pickPivot());
    }

    public OptionalLong solve() {
        stage = "narrowing";
        long[] lows = survivingLows();
        if (lows.length == 0 || cancelled.get()) {
            return OptionalLong.empty();
        }

        Clue pivot = pickPivot();
        checks = clues.stream()
            .filter(clue -> clue != pivot)
            .sorted(Comparator.comparingDouble(Clue::bits).reversed())
            .toArray(Clue[]::new);
        totalWork = (long) (lows.length * perLowCount(pivot));
        work.set(0);
        stage = "searching";

        ConcurrentLinkedQueue<Long> structureSeeds = new ConcurrentLinkedQueue<>();
        AtomicBoolean overflow = new AtomicBoolean();
        run(() -> IntStream.range(0, lows.length * SLICES).parallel().forEach(job -> {
            if (cancelled.get() || overflow.get()) {
                return;
            }
            long low = lows[job / SLICES];
            int slice = job % SLICES;
            if (pivot instanceof SpreadClue spread) {
                searchFromSpread(spread, low, slice, structureSeeds);
            } else {
                searchFromTreasure((TreasureClue) pivot, low, slice, structureSeeds);
            }
            if (structureSeeds.size() > MAX_CANDIDATES) {
                overflow.set(true);
            }
        }));
        if (cancelled.get()) {
            return OptionalLong.empty();
        }

        stage = "checking hash";
        List<Long> candidates = new ArrayList<>(structureSeeds);
        lastCandidateCount = candidates.size();
        if (overflow.get()) {
            overflowed = true;
            stage = "need more structures";
            return OptionalLong.empty();
        }
        totalWork = (long) candidates.size() << 16;
        work.set(0);
        ConcurrentLinkedQueue<Long> found = new ConcurrentLinkedQueue<>();
        run(() -> candidates.parallelStream().forEach(structureSeed -> {
            if (found.isEmpty() && !cancelled.get()) {
                matchUpperBits(structureSeed, found);
            }
        }));
        Long seed = found.peek();
        return seed == null ? OptionalLong.empty() : OptionalLong.of(seed);
    }

    private void matchUpperBits(long structureSeed, ConcurrentLinkedQueue<Long> found) {
        SeedHash hasher = new SeedHash();
        for (long upper = 0; upper < 1 << 16; upper++) {
            long seed = upper << 48 | structureSeed;
            if (hasher.hash(seed) == hashedSeed) {
                found.add(seed);
                break;
            }
        }
        work.addAndGet(1 << 16);
    }

    private static void run(Runnable task) {
        POOL.submit(task).join();
    }

    private Clue pickPivot() {
        Clue best = null;
        double bestCount = Double.MAX_VALUE;
        for (Clue clue : clues) {
            double count = perLowCount(clue);
            if (count < bestCount) {
                best = clue;
                bestCount = count;
            }
        }
        return best;
    }

    private static double perLowCount(Clue clue) {
        if (clue instanceof SpreadClue spread) {
            return (double) (1L << 31) / spread.range() / strideFor(spread.range());
        }
        return 3.0 * TreasureClue.LIMIT * (1 << (24 - LIFT));
    }

    private void searchFromSpread(SpreadClue pivot, long low, int slice, ConcurrentLinkedQueue<Long> out) {
        int n = pivot.range();
        int offsetX = pivot.offsetX();
        int offsetZ = pivot.offsetZ();
        long offset = pivot.saltedSeed(0);
        long known = Lcg.step(Lcg.scramble(pivot.saltedSeed(low))) & LOW_MASK;
        long knownSample = known >>> 17;
        long stateLow = known & 0x1FFFF;
        int stride = strideFor(n);

        int start = -1;
        for (int q = 0; q < stride; q++) {
            if (((offsetX + (long) n * q) & 7) == knownSample) {
                start = q;
                break;
            }
        }
        if (start < 0) {
            return;
        }

        long lastQ = ((1L << 31) - n) / n;
        long steps = lastQ < start ? 0 : (lastQ - start) / stride + 1;
        long from = steps * slice / SLICES;
        long to = steps * (slice + 1) / SLICES;

        long delta = ((long) n * stride) << 17;
        long first = ((offsetX + (long) n * (start + stride * from)) << 17 | stateLow) & Lcg.MASK;
        long second = Lcg.step(first);
        long secondDelta = (delta * Lcg.MULT) & Lcg.MASK;

        int twos = Integer.numberOfTrailingZeros(n);
        int twosMask = (1 << twos) - 1;
        int odd = n >>> twos;
        int inverse = inverseOf(odd);
        long limit = 0xFFFFFFFFL / odd;

        for (long j = from; j < to; j++) {
            int diff = (int) (second >>> 17) - offsetZ;
            if (diff >= 0 && (diff & twosMask) == 0 && Integer.toUnsignedLong((diff >>> twos) * inverse) <= limit) {
                long seed = ((Lcg.back(first) ^ Lcg.MULT) - offset) & Lcg.MASK;
                if (pivot.passesRarity(seed) && matchesAll(seed)) {
                    out.add(seed);
                }
            }
            first = (first + delta) & Lcg.MASK;
            second = (second + secondDelta) & Lcg.MASK;
        }
        work.addAndGet(to - from);
    }

    private void searchFromTreasure(TreasureClue pivot, long low, int slice, ConcurrentLinkedQueue<Long> out) {
        long offset = pivot.saltedSeed(0);
        long stateLow = Lcg.step(Lcg.scramble(pivot.saltedSeed(low))) & LOW_MASK;
        long count = (long) TreasureClue.LIMIT << (24 - LIFT);
        long from = count * slice / SLICES;
        long to = count * (slice + 1) / SLICES;

        long previous = Lcg.back(from << LIFT | stateLow);
        long delta = (Lcg.MULT_INV << LIFT) & Lcg.MASK;
        for (long i = from; i < to; i++) {
            long seed = ((previous ^ Lcg.MULT) - offset) & Lcg.MASK;
            if (matchesAll(seed)) {
                out.add(seed);
            }
            previous = (previous + delta) & Lcg.MASK;
        }
        work.addAndGet(to - from);
    }

    private static int inverseOf(int odd) {
        int inverse = odd;
        for (int i = 0; i < 5; i++) {
            inverse *= 2 - odd * inverse;
        }
        return inverse;
    }

    private static int strideFor(int n) {
        return 8 >> Math.min(3, Integer.numberOfTrailingZeros(n));
    }

    private boolean matchesAll(long seed) {
        for (Clue clue : checks) {
            if (!clue.matches(seed)) {
                return false;
            }
        }
        return true;
    }
}
