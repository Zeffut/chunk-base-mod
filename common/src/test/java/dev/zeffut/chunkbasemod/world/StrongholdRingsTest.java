package dev.zeffut.chunkbasemod.world;

import java.util.List;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Ticket 41: the strongholds no longer go through the game's lazy structure generation, which ModernFix breaks for a
 * structure state built without a server (it then ran again at every call, piling up gigabytes of placements, and the
 * map showed no stronghold). The World Model computes the rings itself, exactly as the game does.
 */
class StrongholdRingsTest {

    @BeforeAll
    static void bootstrapMinecraft() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void theRingsAreTheGamesForSeveralSeeds() {
        // The player's server (ticket 41), the tests' usual seed, a negative one and zero.
        for (long seed : new long[] {2048000552393630338L, 8675309L, -4172144997902289642L, 0L}) {
            WorldModel model = WorldModel.create(seed, Level.OVERWORLD);
            List<ChunkPos> vanilla = model.vanillaStrongholdChunks();

            assertEquals(128, vanilla.size(), "the game's 128 strongholds for " + seed);
            assertEquals(vanilla, model.strongholdChunks(), "the game's ring positions for " + seed);
        }
    }

    @Test
    void featuresOfManyRegionsNeverRunTheGamesLazyStructureGeneration() {
        WorldModel model = WorldModel.create(2048000552393630338L, Level.OVERWORLD);
        int strongholds = 0;
        // The view of a wide map: the stronghold estimates of a thousand regions, and the estimates of every kind near
        // the centre (exact checks need the block tags of a running game: the GameTests cover them).
        for (int rz = -16; rz < 16; rz++) {
            for (int rx = -16; rx < 16; rx++) {
                strongholds += model.predictFeatures(FeatureKind.STRONGHOLD, new FeatureRegion(rx, rz)).size();
            }
        }
        for (FeatureKind kind : FeatureKind.values()) {
            if (kind.dimension().equals(Level.OVERWORLD)) {
                model.predictFeatures(kind, new FeatureRegion(0, 0));
            }
        }

        assertFalse(model.structureStateGenerated(), "the structure state's lazy generation never ran");
        // 16 384 x 16 384 blocks around 0, 0 hold the first rings' strongholds.
        assertTrue(strongholds >= 3 && strongholds <= 128, "stronghold estimates listed: " + strongholds);
    }
}
