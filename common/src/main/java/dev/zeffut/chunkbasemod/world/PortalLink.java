package dev.zeffut.chunkbasemod.world;

import java.util.Optional;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

/**
 * The point a Nether portal links a block to: the same place in the other dimension, its horizontal coordinates
 * divided by 8 into the Nether (the Nether's coordinate scale), multiplied by 8 back into the Overworld. Divisions round
 * down, as the game does when it scales the player's position and takes the block it lands in. The End has none.
 *
 * <p>This is where the game starts looking for a portal, or builds one: an existing portal within 16 blocks (Nether)
 * or 128 blocks (Overworld) of it is used instead.
 */
public record PortalLink(ResourceKey<Level> dimension, int blockX, int blockZ) {

    /** The Nether's coordinate scale. */
    public static final int NETHER_SCALE = 8;

    /** The point linked to block ({@code blockX}, {@code blockZ}) of {@code from}, if Nether portals link it. */
    public static Optional<PortalLink> from(ResourceKey<Level> from, int blockX, int blockZ) {
        if (Level.OVERWORLD.equals(from)) {
            return Optional.of(new PortalLink(Level.NETHER, Math.floorDiv(blockX, NETHER_SCALE), Math.floorDiv(blockZ, NETHER_SCALE)));
        }
        if (Level.NETHER.equals(from)) {
            return Optional.of(new PortalLink(Level.OVERWORLD, blockX * NETHER_SCALE, blockZ * NETHER_SCALE));
        }
        return Optional.empty();
    }
}
