package dev.zeffut.chunkbasemod.world;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

/**
 * The keys of the three vanilla dimensions, equal to {@link Level#OVERWORLD}, {@link Level#NETHER} and
 * {@link Level#END} but built without loading {@link Level}, whose static fields need the game bootstrapped: the
 * Feature Kinds and Layers, read by the settings before the game starts, use these.
 */
public final class VanillaDimensions {

    public static final ResourceKey<Level> OVERWORLD = key("overworld");
    public static final ResourceKey<Level> NETHER = key("the_nether");
    public static final ResourceKey<Level> END = key("the_end");

    private VanillaDimensions() {
    }

    private static ResourceKey<Level> key(String path) {
        return ResourceKey.create(Registries.DIMENSION, Identifier.withDefaultNamespace(path));
    }
}
