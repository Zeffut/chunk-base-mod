package dev.zeffut.chunkbasemod.crack;

import java.util.HashSet;
import java.util.List;

/**
 * An Observation for the Crack: the heights of the End's ten obsidian pillars, as the y of the bedrock on top of each,
 * in vanilla's spike order (spike {@code i} stands at angle {@code 2(-π + iπ/10)}, 42 blocks from the origin). Vanilla
 * shuffles the ten heights 76, 79... 103 with a 16-bit pillar seed drawn from the Structure Seed: the pillars give
 * those 16 bits, so the Crack only has 2^32 Structure Seeds left to try against ~32 bits of structures.
 */
public record PillarObservation(List<Integer> heights) {

    /** Pillars of the End. */
    public static final int PILLARS = 10;

    /** @throws IllegalArgumentException unless {@code heights} are the ten heights vanilla builds, each once */
    public PillarObservation {
        heights = List.copyOf(heights);
        if (heights.size() != PILLARS || new HashSet<>(heights).size() != PILLARS
            || heights.stream().anyMatch(h -> h < Pillars.LOWEST || h > Pillars.LOWEST + 3 * (PILLARS - 1) || (h - Pillars.LOWEST) % 3 != 0)) {
            throw new IllegalArgumentException("Not the End's pillar heights: " + heights);
        }
    }

    /** The pillar seeds (16 bits) that shuffle the pillars this way: one, rarely two. */
    public List<Integer> pillarSeeds() {
        return Pillars.pillarSeeds(heights);
    }
}
