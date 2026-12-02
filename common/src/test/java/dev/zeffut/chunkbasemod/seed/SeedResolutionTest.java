package dev.zeffut.chunkbasemod.seed;

import dev.zeffut.chunkbasemod.world.WorldModel;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.biome.Biomes;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SeedResolutionTest {

    private static final long SEED = 8675309L;
    private static final PlayedWorld SERVER = PlayedWorld.server("play.example.net:25565");
    private static final PlayedWorld SAVE = PlayedWorld.singleplayer("New World");

    @TempDir
    Path configDir;

    @BeforeAll
    static void bootstrapMinecraft() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    /**
     * Feeds {@code count} biome Observations around the origin, one per chunk, as the game generates them for
     * {@code worldSeed} (the World Model matches the real server generation, see WorldModelKnownAnswerGameTest).
     */
    private static void observeBiomesOf(long worldSeed, SeedResolution resolution, int count) {
        WorldModel truth = WorldModel.create(worldSeed, Level.OVERWORLD);
        for (int i = 0; i < count; i++) {
            int x = (i % 8) * 160 - 600 + 8, z = (i / 8) * 160 - 600 + 8, y = 64;
            resolution.observeBiome(x, y, z, truth.biomeAt(x, y, z));
        }
    }

    private SeedResolution start(PlayedWorld world) {
        return SeedResolution.start(world, new SeedProfiles(configDir), Runnable::run);
    }

    @Test
    void aSingleplayerSeedIsConfirmedImmediately() {
        SeedResolution resolution = start(SAVE);

        resolution.singleplayerSeed(SEED);

        SeedStatus status = resolution.status();
        assertEquals(SeedState.CONFIRMED, status.state());
        assertEquals(OptionalLong.of(SEED), status.worldSeed());
        assertEquals(Optional.of(SeedSource.SINGLEPLAYER), status.source());
    }

    @Test
    void aManualSeedMatchingTheHashedSeedIsConfirmed() {
        SeedResolution resolution = start(SERVER);
        resolution.hashedSeed(BiomeManager.obfuscateSeed(SEED));

        resolution.manualSeed(SEED);

        SeedStatus status = resolution.status();
        assertEquals(SeedState.CONFIRMED, status.state());
        assertEquals(OptionalLong.of(SEED), status.worldSeed());
        assertEquals(Optional.of(SeedSource.MANUAL), status.source());
    }

    @Test
    void aSeedWhoseHashDoesNotMatchTheHashedSeedIsRejected() {
        SeedResolution resolution = start(SERVER);
        resolution.hashedSeed(BiomeManager.obfuscateSeed(SEED));

        resolution.manualSeed(SEED + 1);

        SeedStatus status = resolution.status();
        assertEquals(SeedState.REJECTED, status.state());
        assertEquals(OptionalLong.of(SEED + 1), status.worldSeed());
        assertEquals(Optional.of(SeedStatus.Reason.HASHED_SEED_MISMATCH), status.reason());
    }

    @Test
    void aSpoofedHashedSeedWithConsistentBiomesLeavesACandidateWithAWarning() {
        SeedResolution resolution = start(SERVER);
        resolution.hashedSeed(0x5EEDL);
        resolution.manualSeed(SEED);

        observeBiomesOf(SEED, resolution, 32);

        SeedStatus status = resolution.status();
        assertEquals(SeedState.CANDIDATE, status.state());
        assertEquals(OptionalLong.of(SEED), status.worldSeed());
        assertEquals(Optional.of(SeedStatus.Reason.HASHED_SEED_SPOOFED), status.reason());
        assertEquals(32, status.biomesChecked());
    }

    @Test
    void withoutHashedSeedAManualSeedStaysACandidateUntilTheBiomesConfirmIt() {
        SeedResolution resolution = start(SERVER);
        resolution.manualSeed(SEED);

        assertEquals(SeedState.CANDIDATE, resolution.status().state());
        assertEquals(Optional.of(SeedStatus.Reason.AWAITING_OBSERVATIONS), resolution.status().reason());

        observeBiomesOf(SEED, resolution, 32);

        assertEquals(SeedState.CONFIRMED, resolution.status().state());
        assertEquals(Optional.empty(), resolution.status().reason());
    }

    @Test
    void withoutHashedSeedASeedTheBiomesContradictIsRejected() {
        SeedResolution resolution = start(SERVER);
        resolution.manualSeed(SEED + 1);

        observeBiomesOf(SEED, resolution, 32);

        SeedStatus status = resolution.status();
        assertEquals(SeedState.REJECTED, status.state());
        assertEquals(Optional.of(SeedStatus.Reason.BIOMES_MISMATCH), status.reason());
        assertEquals(32, status.biomesChecked());
        assertTrue(status.biomeMismatches() > 16, "most biomes differ: " + status.biomeMismatches());
    }

    @Test
    void aMatchingHashedSeedWithBiomesThatDifferWarnsTheWorldgenIsNotVanilla() {
        SeedResolution resolution = start(SERVER);
        resolution.hashedSeed(BiomeManager.obfuscateSeed(SEED + 1));
        resolution.manualSeed(SEED + 1);

        observeBiomesOf(SEED, resolution, 32);

        SeedStatus status = resolution.status();
        assertEquals(SeedState.CANDIDATE, status.state());
        assertEquals(Optional.of(SeedStatus.Reason.WORLDGEN_NOT_VANILLA), status.reason());
    }

    @Test
    void aPushedSeedMatchingTheHashedSeedIsConfirmedWithItsSource() {
        SeedResolution resolution = start(SERVER);
        resolution.hashedSeed(BiomeManager.obfuscateSeed(SEED));

        resolution.propose(SeedSource.THIRD_PARTY, List.of(SEED));

        SeedStatus status = resolution.status();
        assertEquals(SeedState.CONFIRMED, status.state());
        assertEquals(Optional.of(SeedSource.THIRD_PARTY), status.source());
    }

    @Test
    void amongSeveralProposedCandidatesTheOneMatchingTheHashedSeedIsKept() {
        SeedResolution resolution = start(SERVER);
        resolution.propose(SeedSource.CRACK, List.of(SEED - 7, SEED, SEED + 7));

        resolution.hashedSeed(BiomeManager.obfuscateSeed(SEED));

        assertEquals(SeedState.CONFIRMED, resolution.status().state());
        assertEquals(OptionalLong.of(SEED), resolution.status().worldSeed());
    }

    @Test
    void aPushedSeedDoesNotReplaceAConfirmedSeedButAManualOneDoes() {
        SeedResolution resolution = start(SERVER);
        resolution.hashedSeed(BiomeManager.obfuscateSeed(SEED));
        resolution.manualSeed(SEED);

        resolution.propose(SeedSource.THIRD_PARTY, List.of(SEED + 1));
        assertEquals(OptionalLong.of(SEED), resolution.status().worldSeed());

        resolution.manualSeed(SEED + 1);
        assertEquals(OptionalLong.of(SEED + 1), resolution.status().worldSeed());
        assertEquals(SeedState.REJECTED, resolution.status().state());
    }

    @Test
    void theSingleplayerSeedIsNeverReplaced() {
        SeedResolution resolution = start(SAVE);
        resolution.singleplayerSeed(SEED);

        resolution.manualSeed(SEED + 1);

        assertEquals(OptionalLong.of(SEED), resolution.status().worldSeed());
        assertEquals(SeedState.CONFIRMED, resolution.status().state());
    }

    @Test
    void theSeedOfAServerSurvivesAReconnectAndIsVerifiedAgain() {
        SeedResolution firstSession = start(SERVER);
        firstSession.hashedSeed(BiomeManager.obfuscateSeed(SEED));
        firstSession.manualSeed(SEED);

        SeedResolution reconnected = start(SERVER);
        assertEquals(OptionalLong.of(SEED), reconnected.status().worldSeed());
        reconnected.hashedSeed(BiomeManager.obfuscateSeed(SEED));

        assertEquals(SeedState.CONFIRMED, reconnected.status().state());
        assertEquals(Optional.of(SeedSource.MANUAL), reconnected.status().source());
        assertEquals(SeedStatus.UNKNOWN, start(PlayedWorld.server("other.example.net")).status());
    }

    @Test
    void theStatusIsSettledOnlyOnceEveryPendingVerificationHasRun() {
        SeedResolution firstSession = start(SERVER);
        firstSession.hashedSeed(BiomeManager.obfuscateSeed(SEED));
        firstSession.manualSeed(SEED);
        java.util.Queue<Runnable> pending = new java.util.ArrayDeque<>();

        SeedResolution reconnected = SeedResolution.start(SERVER, new SeedProfiles(configDir), pending::add);
        assertFalse(reconnected.settled(), "the remembered seed is still being verified");
        while (!pending.isEmpty()) {
            pending.poll().run();
        }
        assertTrue(reconnected.settled());
        assertTrue(SeedResolution.start(PlayedWorld.server("other.example.net"), new SeedProfiles(configDir), pending::add).settled());
    }

    @Test
    void aRememberedSeedIsRejectedWhenTheServerWasReset() {
        SeedResolution beforeReset = start(SERVER);
        beforeReset.hashedSeed(BiomeManager.obfuscateSeed(SEED));
        beforeReset.propose(SeedSource.THIRD_PARTY, List.of(SEED));

        SeedResolution afterReset = start(SERVER);
        afterReset.hashedSeed(BiomeManager.obfuscateSeed(SEED + 1));

        assertEquals(SeedState.REJECTED, afterReset.status().state());
        assertEquals(Optional.of(SeedSource.THIRD_PARTY), afterReset.status().source());
    }

    @Test
    void aRejectedSeedIsNotRemembered() {
        SeedResolution resolution = start(SERVER);
        resolution.hashedSeed(BiomeManager.obfuscateSeed(SEED));
        resolution.manualSeed(SEED + 1);

        assertEquals(SeedStatus.UNKNOWN, start(SERVER).status());
    }

    @Test
    void aMultiplayerSeedNothingHasVerifiedYetIsNotRemembered() {
        SeedResolution resolution = start(SERVER);
        resolution.manualSeed(SEED);
        assertEquals(Optional.of(SeedStatus.Reason.AWAITING_OBSERVATIONS), resolution.status().reason());

        assertEquals(SeedStatus.UNKNOWN, start(SERVER).status());
    }

    @Test
    void aCandidateWithASpoofedHashedSeedIsNotRemembered() {
        SeedResolution resolution = start(SERVER);
        resolution.hashedSeed(0x5EEDL);
        resolution.propose(SeedSource.CRACK, List.of(SEED));
        observeBiomesOf(SEED, resolution, 32);
        assertEquals(Optional.of(SeedStatus.Reason.HASHED_SEED_SPOOFED), resolution.status().reason());

        assertEquals(SeedStatus.UNKNOWN, start(SERVER).status());
    }

    @Test
    void aCandidateOfANonVanillaWorldgenSeenBeforeItsHashedSeedIsNotRemembered() {
        SeedResolution resolution = start(SERVER);
        resolution.manualSeed(SEED + 1);
        observeBiomesOf(SEED, resolution, 32);
        resolution.hashedSeed(BiomeManager.obfuscateSeed(SEED + 1));
        assertEquals(Optional.of(SeedStatus.Reason.WORLDGEN_NOT_VANILLA), resolution.status().reason());

        assertEquals(SeedStatus.UNKNOWN, start(SERVER).status());
    }

    @Test
    void anUnverifiedMultiplayerSeedIsRememberedOnceTheBiomesConfirmIt() {
        SeedResolution resolution = start(SERVER);
        resolution.manualSeed(SEED);

        observeBiomesOf(SEED, resolution, 32);

        SeedStatus remembered = start(SERVER).status();
        assertEquals(OptionalLong.of(SEED), remembered.worldSeed());
        assertEquals(Optional.of(SeedSource.MANUAL), remembered.source());
        assertEquals(Optional.of(new SeedProfiles.StoredSeed(SEED, SeedSource.MANUAL, SeedState.CONFIRMED)),
            new SeedProfiles(configDir).seed(SERVER));
    }

    @Test
    void aRememberedSeedStaysWhenItIsNoLongerConfirmed() {
        SeedResolution resolution = start(SERVER);
        resolution.hashedSeed(BiomeManager.obfuscateSeed(SEED + 1));
        resolution.manualSeed(SEED + 1);
        assertEquals(SeedState.CONFIRMED, resolution.status().state());

        observeBiomesOf(SEED, resolution, 32);
        assertEquals(Optional.of(SeedStatus.Reason.WORLDGEN_NOT_VANILLA), resolution.status().reason());

        assertEquals(Optional.of(new SeedProfiles.StoredSeed(SEED + 1, SeedSource.MANUAL, SeedState.CONFIRMED)),
            new SeedProfiles(configDir).seed(SERVER));
    }

    @Test
    void aCandidateRememberedByAnEarlierVersionIsVerifiedAgainNotTrusted() {
        // Earlier versions remembered every seed that was not Rejected, Candidates included.
        SeedProfiles profiles = new SeedProfiles(configDir);
        profiles.saveSeed(SERVER, new SeedProfiles.StoredSeed(SEED, SeedSource.THIRD_PARTY, SeedState.CANDIDATE));

        SeedResolution reconnected = start(SERVER);
        assertEquals(OptionalLong.of(SEED), reconnected.status().worldSeed());
        assertEquals(SeedState.CANDIDATE, reconnected.status().state(), "nothing verified it yet");
        assertEquals(SeedState.CANDIDATE, profiles.seed(SERVER).orElseThrow().state());

        reconnected.hashedSeed(BiomeManager.obfuscateSeed(SEED));

        assertEquals(SeedState.CONFIRMED, reconnected.status().state());
        assertEquals(Optional.of(new SeedProfiles.StoredSeed(SEED, SeedSource.THIRD_PARTY, SeedState.CONFIRMED)),
            profiles.seed(SERVER));
    }

    @Test
    void aCandidateRememberedByAnEarlierVersionThatTheHashedSeedContradictsIsRejected() {
        new SeedProfiles(configDir).saveSeed(SERVER, new SeedProfiles.StoredSeed(SEED, SeedSource.MANUAL, SeedState.CANDIDATE));

        SeedResolution reconnected = start(SERVER);
        reconnected.hashedSeed(BiomeManager.obfuscateSeed(SEED + 1));

        assertEquals(SeedState.REJECTED, reconnected.status().state());
    }

    @Test
    void forgettingTheSeedMakesItUnknownNowAndOnTheNextConnection() {
        SeedResolution resolution = start(SERVER);
        resolution.hashedSeed(BiomeManager.obfuscateSeed(SEED));
        resolution.manualSeed(SEED);

        resolution.forget();

        assertEquals(SeedState.UNKNOWN, resolution.status().state());
        assertEquals(SeedStatus.UNKNOWN, start(SERVER).status());
    }

    @Test
    void theSingleplayerSeedIsRememberedUnderTheSaveFolder() {
        start(SAVE).singleplayerSeed(SEED);

        SeedStatus remembered = start(SAVE).status();
        assertEquals(OptionalLong.of(SEED), remembered.worldSeed());
        assertEquals(Optional.of(SeedSource.SINGLEPLAYER), remembered.source());
        assertEquals(SeedStatus.UNKNOWN, start(PlayedWorld.server("New World")).status());
    }

    @Test
    void theHashedSeedIsTheFirstEightBytesOfTheSha256OfTheSeedLittleEndianAsVanillaComputesIt() {
        // Independent reference: SHA-256 of 8675309 as 8 little-endian bytes, first 8 bytes read little-endian
        // (computed outside the game), equal to the game's own BiomeManager.obfuscateSeed.
        long reference = 8580917108473614843L;
        assertEquals(reference, BiomeManager.obfuscateSeed(SEED));
        SeedResolution resolution = start(SERVER);
        resolution.hashedSeed(reference);

        resolution.manualSeed(SEED);

        assertEquals(SeedState.CONFIRMED, resolution.status().state());
    }

    @Test
    void verificationRunsOnTheVerifierAndInputsNeverWaitForIt() throws InterruptedException {
        ExecutorService verifier = Executors.newSingleThreadExecutor();
        try {
            SeedResolution resolution = SeedResolution.start(SERVER, new SeedProfiles(configDir), verifier);
            resolution.manualSeed(SEED);
            observeBiomesOf(SEED, resolution, 32);

            verifier.shutdown();
            assertTrue(verifier.awaitTermination(30, TimeUnit.SECONDS));
            assertEquals(SeedState.CONFIRMED, resolution.status().state());
            assertEquals(32, resolution.status().biomesChecked());
        } finally {
            verifier.shutdownNow();
        }
    }

    @Test
    void onceFullTheBiomeObservationsMakeRoomForBiomesSeenLess() {
        SeedResolution resolution = start(SERVER);
        // A player who stayed in plains: every Observation kept is plains.
        for (int i = 0; i < SeedResolution.MAX_BIOMES; i++) {
            assertTrue(resolution.observeBiome(i * 16 + 8, 64, 8, Biomes.PLAINS));
        }
        assertFalse(resolution.observeBiome(-8, 64, 8, Biomes.PLAINS), "more of the same biome");

        // New biomes replace plains, until they are no rarer than the plains.
        assertTrue(resolution.observeBiome(8, 64, 1000, Biomes.DESERT));
        assertTrue(resolution.observeBiome(8, 64, 1016, Biomes.DESERT));
        assertTrue(resolution.observeBiome(8, 64, 2000, Biomes.SAVANNA));
        assertFalse(resolution.observeBiome(8, 64, 1000, Biomes.DESERT), "same chunk");
        assertEquals(SeedResolution.MAX_BIOMES, resolution.biomeCheck().snapshot().orElseThrow().observations());
        for (int i = 0; i < 40; i++) {
            resolution.observeBiome(8, 64, 3000 + i * 16, Biomes.DESERT);
        }
        assertEquals(SeedResolution.MAX_BIOMES, resolution.biomeCheck().snapshot().orElseThrow().observations());
        assertFalse(resolution.observeBiome(8, 64, 5000, Biomes.DESERT), "desert is now as common as plains");
    }
}
