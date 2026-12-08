package dev.intrapersonal.seedmath;

import dev.intrapersonal.seedmath.crack.Clue;
import dev.intrapersonal.seedmath.crack.SeedSolver;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.OptionalLong;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.LongConsumer;

public final class CrackSession {
    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "seedmath-cracker");
        thread.setDaemon(true);
        thread.setPriority(Thread.MIN_PRIORITY);
        return thread;
    });

    private enum Waiting {
        MORE,
        FASTER_ONE,
        ANOTHER
    }

    private final long hashedSeed;
    private final LongConsumer onFound;
    private final Set<Clue> clues = new LinkedHashSet<>();

    private volatile Long seed;
    private volatile SeedSolver solver;
    private volatile Waiting waiting = Waiting.MORE;
    private volatile int chunksChecked;
    private AtomicBoolean cancel = new AtomicBoolean();

    public CrackSession(long hashedSeed, LongConsumer onFound) {
        this.hashedSeed = hashedSeed;
        this.onFound = onFound;
    }

    public static void runInBackground(Runnable task) {
        WORKER.execute(task);
    }

    public long hashedSeed() {
        return hashedSeed;
    }

    public OptionalLong seed() {
        Long known = seed;
        return known == null ? OptionalLong.empty() : OptionalLong.of(known);
    }

    public void markFound(long found) {
        seed = found;
        stop();
    }

    public void addClues(List<Clue> found) {
        if (seed != null || !clues.addAll(found)) {
            return;
        }
        SeedMath.LOGGER.info("found {}", found);
        if (SeedSolver.enoughInfo(new ArrayList<>(clues))) {
            restart();
        }
    }

    public void chunksChecked(int count) {
        chunksChecked = count;
    }

    public void stop() {
        cancel.set(true);
    }

    private void restart() {
        cancel.set(true);
        AtomicBoolean myCancel = new AtomicBoolean();
        cancel = myCancel;
        List<Clue> snapshot = List.copyOf(clues);
        solver = new SeedSolver(snapshot, hashedSeed, myCancel);
        waiting = null;
        WORKER.execute(() -> {
            try {
                crack(snapshot, myCancel);
            } catch (RuntimeException e) {
                SeedMath.LOGGER.error("cracking failed", e);
                waiting = Waiting.ANOTHER;
            }
        });
    }

    private void crack(List<Clue> snapshot, AtomicBoolean myCancel) {
        if (myCancel.get()) {
            return;
        }
        SeedSolver full = solver;
        Attempt attempt = attempt(full);
        if (attempt == Attempt.FOUND || myCancel.get()) {
            return;
        }
        if (attempt == Attempt.TOO_SLOW) {
            waiting = Waiting.FASTER_ONE;
            return;
        }
        if (attempt == Attempt.CHECKED_ALL && snapshot.size() >= 4) {
            for (Clue suspect : snapshot) {
                List<Clue> without = new ArrayList<>(snapshot);
                without.remove(suspect);
                if (!SeedSolver.enoughInfo(without)) {
                    continue;
                }
                SeedSolver retry = new SeedSolver(without, hashedSeed, myCancel);
                solver = retry;
                if (attempt(retry) == Attempt.FOUND || myCancel.get()) {
                    return;
                }
            }
        }
        waiting = Waiting.ANOTHER;
    }

    private enum Attempt {
        FOUND,
        TOO_SLOW,
        TOO_MANY,
        CHECKED_ALL
    }

    private Attempt attempt(SeedSolver attemptSolver) {
        long[] lows = attemptSolver.survivingLows();
        if (lows.length == 0) {
            return Attempt.CHECKED_ALL;
        }
        if (attemptSolver.estimatedWork(lows) > SeedSolver.SEARCH_BUDGET) {
            return Attempt.TOO_SLOW;
        }
        OptionalLong result = attemptSolver.solve();
        if (result.isPresent()) {
            seed = result.getAsLong();
            onFound.accept(result.getAsLong());
            return Attempt.FOUND;
        }
        return attemptSolver.candidateCount() < 0 || attemptSolver.overflowed() ? Attempt.TOO_MANY : Attempt.CHECKED_ALL;
    }

    public enum Phase {
        SEARCHING,
        CRACKING,
        NEED_FASTER,
        NEED_ANOTHER,
        FOUND
    }

    public Phase phase() {
        if (seed != null) {
            return Phase.FOUND;
        }
        Waiting why = waiting;
        if (why == null && solver != null) {
            return Phase.CRACKING;
        }
        if (why == Waiting.FASTER_ONE) {
            return Phase.NEED_FASTER;
        }
        return why == Waiting.ANOTHER ? Phase.NEED_ANOTHER : Phase.SEARCHING;
    }

    public double bits() {
        return Math.min(SeedSolver.totalBits(List.copyOf(clues)), neededBits());
    }

    public static double neededBits() {
        return 64 - SeedSolver.HASH_BUDGET_BITS;
    }

    public double crackProgress() {
        SeedSolver current = solver;
        return current == null ? 0 : current.progress();
    }

    public String crackStage() {
        SeedSolver current = solver;
        return current == null ? "starting" : current.stage();
    }

    public int chunksChecked() {
        return chunksChecked;
    }

    public String found() {
        List<Clue> snapshot = List.copyOf(clues);
        return snapshot.isEmpty() ? "" : describe(snapshot);
    }

    public List<String> status() {
        Long known = seed;
        if (known != null) {
            return List.of("Seed: " + known);
        }
        List<String> lines = new ArrayList<>();
        String found = found();
        lines.add(phase() == Phase.CRACKING
            ? String.format("Seed: cracking, %s %.0f%%", crackStage(), crackProgress() * 100)
            : String.format("Seed: sniffing %.0f/%.0f bits", bits(), neededBits()));
        lines.add("Found: " + (found.isEmpty() ? "nothing yet" : found) + " (" + chunksChecked + " chunks checked)");
        if (phase() == Phase.NEED_FASTER) {
            lines.add("Seed: a shipwreck or temple would speed this way up");
        } else if (phase() == Phase.NEED_ANOTHER) {
            lines.add("Seed: need one more structure");
        }
        return lines;
    }

    private static String describe(List<Clue> snapshot) {
        Map<String, Integer> counts = new LinkedHashMap<>();
        for (Clue clue : snapshot) {
            counts.merge(clue.label(), 1, Integer::sum);
        }
        List<String> parts = new ArrayList<>();
        counts.forEach((label, count) -> parts.add(count + " " + label + (count == 1 ? "" : "s")));
        return String.join(", ", parts);
    }
}
