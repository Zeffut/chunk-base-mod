package dev.zeffut.chunkbasemod.crack;

import java.util.Collection;
import java.util.List;

/**
 * What the Observations bring to each path of the Crack, and whether one of them has enough to compute (ticket 25: the
 * player presses "Crack the seed" once {@link #met()}).
 *
 * <ul>
 *   <li>The lifting path: the lifting structures (desert and jungle pyramids, swamp huts, igloos, shipwrecks) must
 *   carry {@value CrackProgress#LIFTING_BITS_NEEDED} bits. The filters (buried treasures, monuments, trial chambers,
 *   end cities) only narrow its Structure Seeds down. The Hashed Seed then gives the World Seed; without it (or spoofed)
 *   the biomes seen do, more slowly.</li>
 *   <li>The End pillars path: the pillars of the End's central island, then structures of any kind carrying
 *   {@value CrackProgress#PILLAR_BITS_NEEDED} bits.</li>
 * </ul>
 *
 * @param liftingBits       bits of the lifting structures recorded
 * @param liftingStructures lifting structures recorded
 * @param filterBits        bits of the filter structures recorded
 * @param filterStructures  filter structures recorded
 * @param hashedSeed        the server sent its Hashed Seed
 * @param pillarsSeen       the End's pillars are recorded
 * @param pillarsFit        some pillar seed fits their heights (false if they were misread)
 */
public record CrackRequirements(double liftingBits, int liftingStructures, double filterBits, int filterStructures,
                                boolean hashedSeed, boolean pillarsSeen, boolean pillarsFit) {

    /** The fewest bits a lifting structure gives (a shipwreck), so that "about N more" does not promise too few. */
    private static final double FEWEST_LIFTING_BITS = List.of(StructureObservation.Kind.values()).stream()
        .filter(StructureObservation.Kind::lifting).mapToDouble(StructureObservation.Kind::bits).min().orElseThrow();

    /** The requirements these Observations meet. */
    public static CrackRequirements of(Collection<StructureObservation> observations, boolean pillarsSeen,
                                       Collection<Integer> pillarSeeds, boolean hashedSeed) {
        int lifting = (int) observations.stream().filter(o -> o.kind().lifting()).count();
        return new CrackRequirements(CrackProgress.liftingBits(observations), lifting, CrackProgress.filterBits(observations),
            observations.size() - lifting, hashedSeed, pillarsSeen, pillarsSeen && !pillarSeeds.isEmpty());
    }

    /** The lifting structures carry their 40 bits. */
    public boolean liftingReady() {
        return liftingBits >= CrackProgress.LIFTING_BITS_NEEDED;
    }

    /** Bits of every structure recorded, lifting and filters: what the pillars path counts. */
    public double anyBits() {
        return liftingBits + filterBits;
    }

    /** The pillars are recorded, a pillar seed fits them, and the structures carry their 32 bits. */
    public boolean pillarsReady() {
        return pillarsFit && anyBits() >= CrackProgress.PILLAR_BITS_NEEDED;
    }

    /** One path has what it needs: the Crack can compute. */
    public boolean met() {
        return liftingReady() || pillarsReady();
    }

    /** About how many more lifting structures the lifting path needs (0 once ready). */
    public int liftingStructuresToGo() {
        return toGo(CrackProgress.LIFTING_BITS_NEEDED - liftingBits);
    }

    /** About how many more structures, of any kind, the pillars path needs once the pillars are seen (0 once enough). */
    public int pillarStructuresToGo() {
        return toGo(CrackProgress.PILLAR_BITS_NEEDED - anyBits());
    }

    private static int toGo(double missingBits) {
        return missingBits <= 0 ? 0 : (int) Math.ceil(missingBits / FEWEST_LIFTING_BITS - 1e-9);
    }
}
