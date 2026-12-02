package dev.zeffut.chunkbasemod.fabric.crack;

import dev.zeffut.chunkbasemod.crack.StructureObservation;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelReader;

/**
 * Recognises the structures the Crack uses in the blocks of a received chunk, with the finders ported from
 * SeedcrackerX, and gives each as a {@link StructureObservation} of its start chunk: in the Overworld the lifting's
 * (desert pyramids, jungle pyramids, swamp huts, igloos, shipwrecks) and the filters (buried treasures, ocean
 * monuments, trial chambers), in the End the end cities.
 *
 * <p>A structure spans its start chunk and its neighbours, which arrive in any order: for each received chunk, the
 * nine chunks around it are tried as start chunks, so the structure is recognised once its last chunk has arrived.
 * Unloaded chunks read as void air, which no finder accepts. Stateless and read-only once built: safe on any
 * thread, as long as {@code level} may be read from it.
 */
public final class StructureFinders {

    private final List<AbstractTempleFinder> temples =
        List.of(new DesertPyramidFinder(), new JunglePyramidFinder(), new SwampHutFinder());
    private final IglooFinder igloo = new IglooFinder();
    private final ShipwreckFinder shipwreck = new ShipwreckFinder();
    private final BuriedTreasureFinder treasure = new BuriedTreasureFinder();
    private final MonumentFinder monument = new MonumentFinder();
    private final TrialChambersFinder trialChambers = new TrialChambersFinder();
    private final EndCityFinder endCity = new EndCityFinder();

    /**
     * The Overworld structures recognised around chunk ({@code chunkX}, {@code chunkZ}), biomes read from
     * {@code biomes}.
     */
    public Set<StructureObservation> find(LevelReader level, BiomeLookup biomes, int chunkX, int chunkZ) {
        Set<StructureObservation> found = new LinkedHashSet<>();
        // A buried treasure is a chest in its start chunk: nothing to wait for from the neighbours.
        ChunkPos received = new ChunkPos(chunkX, chunkZ);
        if (treasure.startsIn(level, biomes, received)) {
            found.add(new StructureObservation(treasure.kind(), chunkX, chunkZ));
        }
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                ChunkPos start = new ChunkPos(chunkX + dx, chunkZ + dz);
                for (AbstractTempleFinder temple : temples) {
                    if (temple.startsIn(level, biomes, start)) {
                        found.add(new StructureObservation(temple.kind(), start.x(), start.z()));
                    }
                }
                if (igloo.startsIn(level, biomes, start)) {
                    found.add(new StructureObservation(igloo.kind(), start.x(), start.z()));
                }
                shipwreck.findInChunk(level, biomes, start.x(), start.z(), found::add);
                if (monument.startsIn(level, biomes, start)) {
                    found.add(new StructureObservation(monument.kind(), start.x(), start.z()));
                }
                if (trialChambers.startsIn(level, biomes, start)) {
                    found.add(new StructureObservation(trialChambers.kind(), start.x(), start.z()));
                }
            }
        }
        return found;
    }

    /**
     * The End structures (end cities) recognised around chunk ({@code chunkX}, {@code chunkZ}), biomes read from
     * {@code biomes}: a base floor spans at most four chunks, so its corner is in this chunk or one of the three
     * before it.
     */
    public Set<StructureObservation> findInEnd(LevelReader level, BiomeLookup biomes, int chunkX, int chunkZ) {
        Set<StructureObservation> found = new LinkedHashSet<>();
        for (int dx = -1; dx <= 0; dx++) {
            for (int dz = -1; dz <= 0; dz++) {
                endCity.findInChunk(level, biomes, chunkX + dx, chunkZ + dz, found::add);
            }
        }
        return found;
    }
}
