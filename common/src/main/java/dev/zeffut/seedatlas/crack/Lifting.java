/*
 * Ported from SeedcrackerX (https://github.com/19MisterX98/SeedcrackerX), cracker/storage/TimeMachine.java and
 * cracker/storage/DataStorage.java, master of 2026-10-12. Authors: KaptainWutax, 19MisterX98.
 *
 * MIT License
 *
 * Copyright (c) 2020 KaptainWutax
 *
 * Permission is hereby granted, free of charge, to any person obtaining a copy
 * of this software and associated documentation files (the "Software"), to deal
 * in the Software without restriction, including without limitation the rights
 * to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
 * copies of the Software, and to permit persons to whom the Software is
 * furnished to do so, subject to the following conditions:
 *
 * The above copyright notice and this permission notice shall be included in all
 * copies or substantial portions of the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
 * IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
 * FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
 * AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
 * LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
 * OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
 * SOFTWARE.
 */
package dev.zeffut.seedatlas.crack;

import com.seedfinding.mccore.rand.ChunkRand;
import com.seedfinding.mccore.rand.seed.WorldSeed;
import com.seedfinding.mccore.version.MCVersion;
import com.seedfinding.mcfeature.structure.DesertPyramid;
import com.seedfinding.mcfeature.structure.Igloo;
import com.seedfinding.mcfeature.structure.JunglePyramid;
import com.seedfinding.mcfeature.structure.RegionStructure;
import com.seedfinding.mcfeature.structure.Shipwreck;
import com.seedfinding.mcfeature.structure.SwampHut;
import com.seedfinding.mcfeature.structure.UniformStructure;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.function.BooleanSupplier;
import java.util.function.LongPredicate;

/**
 * The lifting path of SeedcrackerX's TimeMachine: structure Observations to Structure Seeds (pokeLifting), their
 * reduction by later Observations (pokeStructureReduce) and the upper 16 bits from the Hashed Seed (pokeBiomes,
 * hashed seed branch). Kept from SeedcrackerX: the algorithm, the SeedFinding features and the bit counts. Changed:
 * the parallel streams become range tasks on a bounded pool that check a cancellation flag; no chat, config or
 * database.
 */
final class Lifting {

    /** Lower bits of the Structure Seed the lifting recovers first: offset mod 4 only depends on them. */
    private static final int LOWER_BITS = 19;
    private static final int UPPER_BITS = 48 - LOWER_BITS;
    /** Seeds per task: small enough to spread on the pool and to stop quickly once cancelled. */
    private static final int LOWER_TASK = 1 << 13;
    private static final int UPPER_TASK = 1 << 22;
    private static final int CANCEL_CHECK_MASK = (1 << 16) - 1;

    /** The newest version the SeedFinding libraries know; its placements are checked against vanilla 26.3. */
    static final MCVersion VERSION = MCVersion.latest();

    private static final Map<StructureObservation.Kind, UniformStructure<?>> FEATURES = new EnumMap<>(StructureObservation.Kind.class);

    static {
        FEATURES.put(StructureObservation.Kind.DESERT_PYRAMID, new DesertPyramid(VERSION));
        FEATURES.put(StructureObservation.Kind.JUNGLE_PYRAMID, new JunglePyramid(VERSION));
        FEATURES.put(StructureObservation.Kind.SWAMP_HUT, new SwampHut(VERSION));
        FEATURES.put(StructureObservation.Kind.IGLOO, new Igloo(VERSION));
        FEATURES.put(StructureObservation.Kind.SHIPWRECK, new Shipwreck(VERSION));
    }

    private Lifting() {
    }

    static UniformStructure<?> feature(StructureObservation.Kind kind) {
        return FEATURES.get(kind);
    }

    static RegionPlacement placement(StructureObservation.Kind kind) {
        UniformStructure<?> feature = feature(kind);
        return new RegionPlacement(feature.getSpacing(), feature.getSeparation(), feature.getSalt());
    }

    /** DataStorage#getLiftingBits: each structure fixes its two offsets in the region, log2(offset²) bits. */
    static double bits(StructureObservation.Kind kind) {
        int offset = feature(kind).getOffset();
        return Math.log((double) offset * offset) / Math.log(2);
    }

    /** An Observation as SeedFinding data. */
    private record Datum(UniformStructure<?> feature, RegionStructure.Data<?> data) {
        static Datum of(StructureObservation observation) {
            UniformStructure<?> feature = Lifting.feature(observation.kind());
            return new Datum(feature, feature.at(observation.chunkX(), observation.chunkZ()));
        }
    }

    private static List<Datum> data(Collection<StructureObservation> observations) {
        List<Datum> data = new ArrayList<>();
        for (StructureObservation observation : observations) {
            data.add(Datum.of(observation));
        }
        // DataStorage's order: most informative first, so that wrong seeds are dropped sooner.
        data.sort(Comparator.comparingDouble((Datum d) -> bits(kindOf(d.feature))).reversed());
        return data;
    }

    private static StructureObservation.Kind kindOf(UniformStructure<?> feature) {
        for (Map.Entry<StructureObservation.Kind, UniformStructure<?>> e : FEATURES.entrySet()) {
            if (e.getValue() == feature) {
                return e.getKey();
            }
        }
        throw new IllegalArgumentException(feature.getName());
    }

    /**
     * TimeMachine#pokeLifting: the Structure Seeds that place every observed structure where it was seen. First the
     * {@value #LOWER_BITS} lower bits, which alone decide each offset modulo 4 (spacing - separation is 24 or 20),
     * then the {@value #UPPER_BITS} upper bits for each lower bits left.
     *
     * @throws CancellationException as soon as {@code cancelled} says so
     */
    static Set<Long> structureSeeds(Collection<StructureObservation> observations, ExecutorService pool, BooleanSupplier cancelled) {
        List<Datum> data = data(observations);

        Set<Long> lowerBits = search(pool, cancelled, 0, 1L << LOWER_BITS, LOWER_TASK, () -> {
            ChunkRand rand = new ChunkRand();
            return lower -> {
                for (Datum d : data) {
                    rand.setRegionSeed(lower, d.data.regionX, d.data.regionZ, d.feature.getSalt(), VERSION);
                    if (rand.nextInt(d.feature.getOffset()) % 4 != d.data.offsetX % 4
                        || rand.nextInt(d.feature.getOffset()) % 4 != d.data.offsetZ % 4) {
                        return false;
                    }
                }
                return true;
            };
        }, x -> x);

        Set<Long> structureSeeds = new HashSet<>();
        for (long lower : lowerBits) {
            structureSeeds.addAll(search(pool, cancelled, 0, 1L << UPPER_BITS, UPPER_TASK, () -> {
                ChunkRand rand = new ChunkRand();
                return seed -> matchesAll(data, seed, rand);
            }, upper -> (upper << LOWER_BITS) | lower));
        }
        return structureSeeds;
    }

    /** TimeMachine#pokeStructureReduce (without pillars): keeps the Structure Seeds every Observation agrees with. */
    static Set<Long> reduce(Set<Long> structureSeeds, Collection<StructureObservation> observations) {
        List<Datum> data = data(observations);
        ChunkRand rand = new ChunkRand();
        Set<Long> kept = new HashSet<>();
        for (long seed : structureSeeds) {
            if (matchesAll(data, seed, rand)) {
                kept.add(seed);
            }
        }
        return kept;
    }

    /** The hashed seed branch of TimeMachine#pokeBiomes: the World Seeds of these Structure Seeds with this hash. */
    static List<Long> worldSeeds(Set<Long> structureSeeds, long hashedSeed, BooleanSupplier cancelled) {
        List<Long> worldSeeds = new ArrayList<>();
        for (long structureSeed : structureSeeds) {
            if (cancelled.getAsBoolean()) {
                throw new CancellationException();
            }
            worldSeeds.addAll(WorldSeed.fromHash(structureSeed, hashedSeed));
        }
        return worldSeeds;
    }

    private static boolean matchesAll(List<Datum> data, long structureSeed, ChunkRand rand) {
        for (Datum d : data) {
            if (!d.data.testStart(structureSeed, rand)) {
                return false;
            }
        }
        return true;
    }

    private interface MatcherFactory {
        /** One matcher per task: SeedFinding's ChunkRand is not thread-safe. */
        LongPredicate create();
    }

    private interface SeedMapping {
        long seed(long index);
    }

    /** The seeds {@code seed(i)} for i in [from, to) that match, searched in tasks of {@code taskSize} on the pool. */
    private static Set<Long> search(ExecutorService pool, BooleanSupplier cancelled, long from, long to, long taskSize,
                                    MatcherFactory matchers, SeedMapping seeds) {
        Set<Long> found = ConcurrentHashMap.newKeySet();
        List<Future<?>> tasks = new ArrayList<>();
        for (long start = from; start < to; start += taskSize) {
            long first = start, end = Math.min(to, start + taskSize);
            tasks.add(pool.submit(() -> {
                LongPredicate matcher = matchers.create();
                for (long i = first; i < end; i++) {
                    if ((i & CANCEL_CHECK_MASK) == 0 && cancelled.getAsBoolean()) {
                        return;
                    }
                    long seed = seeds.seed(i);
                    if (matcher.test(seed)) {
                        found.add(seed);
                    }
                }
            }));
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
        return found;
    }
}
