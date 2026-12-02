package dev.zeffut.seedatlas.fabric.crack;

import dev.zeffut.seedatlas.crack.StructureObservation;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelReader;

/**
 * Recognises the structures the Crack's lifting uses (desert pyramids, jungle pyramids, swamp huts, igloos,
 * shipwrecks) in the blocks of a received chunk, with the finders ported from SeedcrackerX, and gives each as a
 * {@link StructureObservation} of its start chunk.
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

    /** The structures recognised around chunk ({@code chunkX}, {@code chunkZ}), biomes read from {@code biomes}. */
    public Set<StructureObservation> find(LevelReader level, BiomeLookup biomes, int chunkX, int chunkZ) {
        Set<StructureObservation> found = new LinkedHashSet<>();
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
            }
        }
        return found;
    }
}
