package dev.zeffut.chunkbasemod.crack;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.BooleanSupplier;

/**
 * The upper 16 bits of the World Seed from biome Observations, when the Hashed Seed cannot give them (ticket 19):
 * each of the 2^16 World Seeds of each Structure Seed is checked against the observed biomes, on the Crack's bounded
 * pool. About 0.1 ms per World Seed (the climate sampler of each seed is built, then a few biomes tell most of them
 * apart), so a few seconds per Structure Seed on half the processors.
 */
final class UpperBits {

    /** World Seeds per Structure Seed. */
    static final long PER_STRUCTURE_SEED = 1L << 16;
    /** World Seeds per task: about 0.1 s of work, so that tasks of a cancelled search drain quickly. */
    private static final int TASK = 1 << 10;
    private static final long STRUCTURE_SEED_MASK = (1L << 48) - 1;

    private UpperBits() {
    }

    /**
     * The World Seeds of {@code structureSeeds} whose biomes fit {@code biomes}, sorted. {@code tried} counts the World
     * Seeds checked so far, for progress.
     *
     * @throws CancellationException as soon as {@code cancelled} says so
     */
    static List<Long> fromBiomes(Collection<Long> structureSeeds, BiomeCheck.Snapshot biomes, ExecutorService pool,
                                 BooleanSupplier cancelled, AtomicLong tried) {
        ConcurrentLinkedQueue<Long> found = new ConcurrentLinkedQueue<>();
        List<Future<?>> tasks = new ArrayList<>();
        for (long structureSeed : structureSeeds) {
            for (long first = 0; first < PER_STRUCTURE_SEED; first += TASK) {
                long from = first;
                tasks.add(pool.submit(() -> {
                    for (long upper = from; upper < from + TASK; upper++) {
                        if (cancelled.getAsBoolean()) {
                            return;
                        }
                        long worldSeed = upper << 48 | structureSeed & STRUCTURE_SEED_MASK;
                        if (biomes.fits(worldSeed)) {
                            found.add(worldSeed);
                        }
                        tried.incrementAndGet();
                    }
                }));
            }
        }
        try {
            for (Future<?> task : tasks) {
                task.get();
            }
        } catch (InterruptedException e) {
            tasks.forEach(task -> task.cancel(true));
            Thread.currentThread().interrupt();
            throw new CancellationException();
        } catch (ExecutionException e) {
            throw new IllegalStateException(e.getCause());
        }
        if (cancelled.getAsBoolean()) {
            throw new CancellationException();
        }
        return found.stream().sorted().toList();
    }

    /** The Structure Seed of a World Seed: its lower 48 bits. */
    static long structureSeed(long worldSeed) {
        return worldSeed & STRUCTURE_SEED_MASK;
    }
}
