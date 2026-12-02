/*
 * Ported from SeedcrackerX (https://github.com/19MisterX98/SeedcrackerX), cracker/PillarData.java,
 * cracker/storage/TimeMachine.java and cracker/storage/DataStorage.java, master of 2026-10-12.
 * Authors: KaptainWutax, 19MisterX98.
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
package dev.zeffut.chunkbasemod.crack;

import com.seedfinding.mccore.rand.ChunkRand;
import com.seedfinding.mccore.rand.seed.PillarSeed;
import com.seedfinding.mcseed.lcg.LCG;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ExecutorService;
import java.util.function.BooleanSupplier;

/**
 * The End pillars path of SeedcrackerX: the pillar heights give the 16-bit pillar seed (PillarData, TimeMachine
 * #pokePillars), which fixes bits 16 to 31 of the Java random's state after the {@code nextLong()} vanilla draws from
 * the World Seed; the 32 other bits of that state are brute forced and wound back two steps to a Structure Seed
 * (TimeMachine#timeMachine), kept if every structure Observation starts where it was seen (TimeMachine
 * #pokeStructures), once the structures carry {@value CrackProgress#PILLAR_BITS_NEEDED} bits of any kind
 * (DataStorage#getBaseBits, #getWantedBits). Changed: SeedcrackerX's four fixed threads become range tasks on the
 * Crack's bounded pool that check a cancellation flag and count the seeds tried; no chat.
 */
final class Pillars {

    /** Height of the lowest pillar's bedrock; the others are 3, 6... 27 blocks higher. */
    static final int LOWEST = 76;
    private static final int PILLAR_SEEDS = 1 << 16;
    /** Bits of the random's state the pillar seed leaves unknown. */
    private static final long PARTIAL_SEEDS = 1L << 32;
    /** Seeds per task: spread on the pool and quick to stop. */
    private static final long TASK = 1L << 24;
    /**
     * Seeds submitted at once: the pool is shared with a racing lifting, whose tasks then queue behind one batch only
     * (well under a second) instead of the whole 2^32.
     */
    private static final long BATCH = 1L << 28;

    private static final LCG INVERSE_TWO_STEPS = LCG.JAVA.combine(-2);

    private Pillars() {
    }

    /** PillarData#getPillarHeights: the heights vanilla gives spike by spike for {@code pillarSeed}. */
    static List<Integer> heights(int pillarSeed) {
        List<Integer> indices = new ArrayList<>();
        for (int i = 0; i < PillarObservation.PILLARS; i++) {
            indices.add(i);
        }
        // Collections.shuffle draws as vanilla's Util.toShuffledList does, from the same Java LCG.
        Collections.shuffle(indices, new Random(pillarSeed));
        List<Integer> heights = new ArrayList<>();
        for (int index : indices) {
            heights.add(LOWEST + index * 3);
        }
        return heights;
    }

    /** TimeMachine#pokePillars: every pillar seed that gives these heights. */
    static List<Integer> pillarSeeds(List<Integer> heights) {
        List<Integer> seeds = new ArrayList<>();
        for (int pillarSeed = 0; pillarSeed < PILLAR_SEEDS; pillarSeed++) {
            if (heights(pillarSeed).equals(heights)) {
                seeds.add(pillarSeed);
            }
        }
        return seeds;
    }

    /** The pillar seed of a Structure Seed (vanilla's {@code new Random(seed).nextLong() & 0xFFFF}). */
    static int pillarSeed(long structureSeed) {
        return (int) PillarSeed.fromStructureSeed(structureSeed);
    }

    /**
     * TimeMachine#timeMachine: the Structure Seed whose random's state after {@code nextLong()} has {@code pillarSeed}
     * as bits 16 to 31 and {@code partial} (32 bits) as its other bits.
     */
    static long structureSeed(long partial, int pillarSeed) {
        long state = (partial & 0xFFFF0000L) << 16 | (long) pillarSeed << 16 | partial & 0xFFFFL;
        return INVERSE_TWO_STEPS.nextSeed(state) ^ LCG.JAVA.multiplier;
    }

    /**
     * TimeMachine#pokeStructures: for each pillar seed, the 2^32 Structure Seeds it allows that place every
     * Observation where it was seen.
     *
     * @param tried counts the seeds tried, for progress (2^32 per pillar seed)
     * @throws CancellationException as soon as {@code cancelled} says so
     */
    static Set<Long> structureSeeds(Collection<Integer> pillarSeeds, Collection<StructureObservation> observations,
                                    ExecutorService pool, BooleanSupplier cancelled, SearchMeter tried) {
        List<Lifting.Datum> data = Lifting.data(observations);
        tried.total(pillarSeeds.size() * PARTIAL_SEEDS);
        Set<Long> structureSeeds = new HashSet<>();
        for (int pillarSeed : pillarSeeds) {
            for (long from = 0; from < PARTIAL_SEEDS; from += BATCH) {
                structureSeeds.addAll(Lifting.search(pool, cancelled, from, from + BATCH, TASK, () -> {
                    ChunkRand rand = new ChunkRand();
                    return seed -> Lifting.matchesAll(data, seed, rand);
                }, partial -> structureSeed(partial, pillarSeed), tried));
            }
        }
        return structureSeeds;
    }
}
