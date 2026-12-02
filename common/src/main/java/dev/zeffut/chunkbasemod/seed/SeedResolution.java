package dev.zeffut.chunkbasemod.seed;

import dev.zeffut.chunkbasemod.crack.BiomeCheck;
import dev.zeffut.chunkbasemod.world.WorldModel;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.concurrent.Executor;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.levelgen.WorldOptions;

/**
 * Seed Resolution (ADR-0003): what is known of one played world's World Seed. Seed Sources offer Seed Candidates,
 * the network brings the Hashed Seed, the player's surroundings bring biome Observations; out comes a
 * {@link SeedStatus}. Any seed not read from the integrated server is checked against the Hashed Seed (with the
 * game's own {@link BiomeManager#obfuscateSeed}) and against the observed biomes (with the {@link WorldModel}):
 *
 * <table>
 *   <tr><th>Hashed Seed</th><th>Biomes</th><th>Result</th></tr>
 *   <tr><td>matches</td><td>match or too few</td><td>Confirmed</td></tr>
 *   <tr><td>matches</td><td>differ</td><td>Candidate, worldgen not vanilla</td></tr>
 *   <tr><td>differs</td><td>match</td><td>Candidate, Hashed Seed spoofed</td></tr>
 *   <tr><td>differs</td><td>differ or too few</td><td>Rejected</td></tr>
 *   <tr><td>none</td><td>match / differ / too few</td><td>Confirmed / Rejected / Candidate awaiting Observations</td></tr>
 * </table>
 *
 * <p>The state is recomputed from all inputs at every change, so a Rejected seed may become a Candidate once enough
 * biomes are seen. Only a Confirmed seed is remembered in the world's Seed Profile (ADR-0003: verified before it is
 * recorded); a Candidate lives in this session only. The remembered seed is the starting Seed Candidate of the next
 * session, verified again and never trusted as it was stored (a Candidate stored by an earlier version included); it
 * stays remembered if it is no longer Confirmed, until {@link #forget()}.
 *
 * <p>Inputs are accepted from any thread and return at once; verification (which may build a World Model, tens of
 * ms) and profile writes run on the {@code verifier} executor.
 */
public final class SeedResolution {

    /** Biome Observations needed before the biomes give a verdict. */
    static final int MIN_BIOMES = 16;
    /** Biome Observations kept (one per chunk); later ones only replace a biome seen more often. */
    public static final int MAX_BIOMES = 64;
    /** Share of observed biomes the World Seed may fail to predict and still be consistent (chunk borders, mods). */
    static final double MAX_MISMATCH_SHARE = 0.1;

    private final PlayedWorld world;
    private final SeedProfiles profiles;
    private final Executor verifier;
    private final Object modelLock = new Object();

    private volatile SeedStatus status = SeedStatus.UNKNOWN;
    /** Bumped at every input change; an evaluation only publishes its result if no newer one was requested. */
    private long version;
    /** The {@code version} whose evaluation was last published. */
    private long published;

    private OptionalLong hashedSeed = OptionalLong.empty();
    private List<Long> candidates = List.of();
    private SeedSource source;
    private final Map<Long, BiomeObservation> biomes = new LinkedHashMap<>();
    private WorldModel model;
    private SeedProfiles.StoredSeed saved;

    /** A biome seen at a block. */
    record BiomeObservation(int x, int y, int z, ResourceKey<Biome> biome) {
    }

    private SeedResolution(PlayedWorld world, SeedProfiles profiles, Executor verifier) {
        this.world = world;
        this.profiles = profiles;
        this.verifier = verifier;
    }

    /**
     * Starts resolving the World Seed of {@code world}, from the seed its Seed Profile remembers if any (read
     * synchronously: one small local file).
     */
    public static SeedResolution start(PlayedWorld world, SeedProfiles profiles, Executor verifier) {
        SeedResolution resolution = new SeedResolution(world, profiles, verifier);
        profiles.seed(world).ifPresent(stored -> {
            synchronized (resolution) {
                resolution.saved = stored;
                resolution.candidates = List.of(stored.worldSeed());
                resolution.source = stored.source();
                resolution.changed();
            }
        });
        return resolution;
    }

    public PlayedWorld world() {
        return world;
    }

    public synchronized void singleplayerSeed(long worldSeed) {
        candidates = List.of(worldSeed);
        source = SeedSource.SINGLEPLAYER;
        changed();
    }

    /** The seed typed by the player: replaces any seed except the singleplayer one. */
    public void manualSeed(long worldSeed) {
        propose(SeedSource.MANUAL, List.of(worldSeed));
    }

    /**
     * The seed typed by the player, as text (the command and the Seed Map's seed entry, ticket 22): read the way the
     * world creation screen reads it ({@link WorldOptions#parseSeed}: surrounding spaces ignored, a number as is, any
     * other text hashed with {@link String#hashCode}), then proposed as {@link #manualSeed(long)}. Returns the World
     * Seed read, or nothing for a blank text, which changes nothing.
     */
    public OptionalLong manualSeed(String typed) {
        OptionalLong worldSeed = WorldOptions.parseSeed(typed);
        worldSeed.ifPresent(this::manualSeed);
        return worldSeed;
    }

    /**
     * The Seed Sources' port: {@code source} offers one or more Seed Candidates (a third-party crack mod, the built-in
     * Crack, the player). With several, the one matching the Hashed Seed is kept, else the first. Never replaces the
     * singleplayer seed; only the player ({@link SeedSource#MANUAL}) replaces a Confirmed seed.
     */
    public synchronized void propose(SeedSource source, Collection<Long> worldSeeds) {
        if (worldSeeds.isEmpty() || this.source == SeedSource.SINGLEPLAYER) {
            return;
        }
        if (source != SeedSource.MANUAL && status.state() == SeedState.CONFIRMED) {
            return;
        }
        candidates = List.copyOf(worldSeeds);
        this.source = source;
        changed();
    }

    /** The Hashed Seed sent by the server in the Login and Respawn packets. */
    public synchronized void hashedSeed(long hashedSeed) {
        if (this.hashedSeed.equals(OptionalLong.of(hashedSeed))) {
            return;
        }
        this.hashedSeed = OptionalLong.of(hashedSeed);
        changed();
    }

    /**
     * A biome seen in the Overworld at a block. One Observation per chunk is kept, up to {@link #MAX_BIOMES}. Once
     * full, an Observation of a biome seen less often than the most common one replaces the oldest of the most
     * common: varied biomes tell World Seeds apart far better than many of the same (ticket 19). Returns whether it
     * was kept.
     */
    public synchronized boolean observeBiome(int blockX, int blockY, int blockZ, ResourceKey<Biome> biome) {
        long chunk = ((long) (blockX >> 4) << 32) | ((blockZ >> 4) & 0xFFFFFFFFL);
        if (biomes.containsKey(chunk)) {
            return false;
        }
        if (biomes.size() >= MAX_BIOMES) {
            Map<ResourceKey<Biome>, Integer> counts = new HashMap<>();
            biomes.values().forEach(seen -> counts.merge(seen.biome(), 1, Integer::sum));
            ResourceKey<Biome> common = Collections.max(counts.entrySet(), Map.Entry.comparingByValue()).getKey();
            if (counts.getOrDefault(biome, 0) + 1 >= counts.get(common)) {
                return false;
            }
            biomes.values().stream().filter(seen -> seen.biome().equals(common)).findFirst()
                .ifPresent(oldest -> biomes.values().remove(oldest));
        }
        biomes.put(chunk, new BiomeObservation(blockX, blockY, blockZ, biome));
        changed();
        return true;
    }

    /**
     * The biome Observations, for the Crack to find the upper 16 bits of the World Seed without the Hashed Seed
     * (ticket 19). Each {@link BiomeCheck#snapshot()} takes the Observations as they are then, and is empty below
     * {@link #MIN_BIOMES} of them; a World Seed {@linkplain BiomeCheck.Snapshot#fits fits} with the same tolerance as
     * here, so a World Seed the Crack finds this way gets a biome verdict that matches here too.
     */
    public BiomeCheck biomeCheck() {
        return () -> {
            List<BiomeObservation> seen;
            synchronized (this) {
                seen = List.copyOf(biomes.values());
            }
            return seen.size() < MIN_BIOMES ? Optional.empty() : Optional.of(new ObservedBiomes(seen));
        };
    }

    /** Drops the Seed Candidate, now and in the Seed Profile (the singleplayer seed comes back at the next session). */
    public synchronized void forget() {
        candidates = List.of();
        source = null;
        saved = null;
        long requested = ++version;
        verifier.execute(() -> {
            profiles.forgetSeed(world);
            publish(requested, SeedStatus.UNKNOWN);
        });
    }

    /**
     * True once no verification is pending: {@link #status()} reflects every input so far (a remembered seed, in
     * particular, has been verified again). Lets the game wait before starting work a Confirmed seed makes useless.
     */
    public synchronized boolean settled() {
        return published == version;
    }

    /** The latest verified status (never blocks). */
    public SeedStatus status() {
        return status;
    }

    private void changed() {
        OptionalLong candidate = OptionalLong.empty();
        if (!candidates.isEmpty()) {
            candidate = OptionalLong.of(candidates.getFirst());
            if (hashedSeed.isPresent()) {
                for (long seed : candidates) {
                    if (BiomeManager.obfuscateSeed(seed) == hashedSeed.getAsLong()) {
                        candidate = OptionalLong.of(seed);
                        break;
                    }
                }
            }
        }
        Inputs inputs = new Inputs(candidate, source, hashedSeed, List.copyOf(biomes.values()));
        long requested = ++version;
        verifier.execute(() -> {
            SeedStatus result = evaluate(inputs);
            if (publish(requested, result)) {
                remember(result);
            }
        });
    }

    private synchronized boolean publish(long requested, SeedStatus result) {
        if (requested != version) {
            return false;
        }
        status = result;
        published = requested;
        return true;
    }

    /**
     * Records a Confirmed World Seed in the Seed Profile (ADR-0003: verified before it is recorded). A Candidate only
     * lives in this session; a seed recorded earlier stays when it is no longer Confirmed. Runs on the verifier.
     */
    private void remember(SeedStatus result) {
        if (result.worldSeed().isEmpty() || result.source().isEmpty() || result.state() != SeedState.CONFIRMED) {
            return;
        }
        SeedProfiles.StoredSeed stored =
            new SeedProfiles.StoredSeed(result.worldSeed().getAsLong(), result.source().get(), result.state());
        synchronized (this) {
            if (stored.equals(saved)) {
                return;
            }
            saved = stored;
        }
        profiles.saveSeed(world, stored);
    }

    private record Inputs(OptionalLong candidate, SeedSource source, OptionalLong hashedSeed, List<BiomeObservation> biomes) {
    }

    private enum BiomeVerdict { UNDECIDED, MATCH, MISMATCH }

    private SeedStatus evaluate(Inputs in) {
        if (in.candidate.isEmpty()) {
            return SeedStatus.UNKNOWN;
        }
        long seed = in.candidate.getAsLong();
        if (in.source == SeedSource.SINGLEPLAYER) {
            return new SeedStatus(SeedState.CONFIRMED, in.candidate, Optional.of(in.source), Optional.empty(), 0, 0);
        }
        int mismatches = 0;
        for (BiomeObservation seen : in.biomes) {
            if (!model(seed).biomeAt(seen.x, seen.y, seen.z).equals(seen.biome)) {
                mismatches++;
            }
        }
        int checked = in.biomes.size();
        BiomeVerdict biomes = checked < MIN_BIOMES ? BiomeVerdict.UNDECIDED
            : mismatches <= checked * MAX_MISMATCH_SHARE ? BiomeVerdict.MATCH : BiomeVerdict.MISMATCH;

        SeedState state;
        SeedStatus.Reason reason = null;
        if (in.hashedSeed.isEmpty()) {
            switch (biomes) {
                case MATCH -> state = SeedState.CONFIRMED;
                case MISMATCH -> {
                    state = SeedState.REJECTED;
                    reason = SeedStatus.Reason.BIOMES_MISMATCH;
                }
                default -> {
                    state = SeedState.CANDIDATE;
                    reason = SeedStatus.Reason.AWAITING_OBSERVATIONS;
                }
            }
        } else if (BiomeManager.obfuscateSeed(seed) == in.hashedSeed.getAsLong()) {
            if (biomes == BiomeVerdict.MISMATCH) {
                state = SeedState.CANDIDATE;
                reason = SeedStatus.Reason.WORLDGEN_NOT_VANILLA;
            } else {
                state = SeedState.CONFIRMED;
            }
        } else if (biomes == BiomeVerdict.MATCH) {
            state = SeedState.CANDIDATE;
            reason = SeedStatus.Reason.HASHED_SEED_SPOOFED;
        } else {
            state = SeedState.REJECTED;
            reason = SeedStatus.Reason.HASHED_SEED_MISMATCH;
        }
        return new SeedStatus(state, in.candidate, Optional.of(in.source), Optional.ofNullable(reason), checked, mismatches);
    }

    private WorldModel model(long seed) {
        synchronized (modelLock) {
            if (model == null || model.worldSeed() != seed) {
                model = WorldModel.create(seed, Level.OVERWORLD);
            }
            return model;
        }
    }
}
