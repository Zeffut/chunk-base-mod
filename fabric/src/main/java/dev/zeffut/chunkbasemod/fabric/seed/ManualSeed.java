package dev.zeffut.chunkbasemod.fabric.seed;

import dev.zeffut.chunkbasemod.seed.SeedResolution;
import dev.zeffut.chunkbasemod.seed.SeedSource;
import java.util.Optional;
import java.util.OptionalLong;
import net.minecraft.network.chat.Component;

/**
 * The World Seed typed by the player, shared by {@code /chunkbasemod seed <seed>|forget} and the Seed Map's seed entry
 * (ticket 22): the same checks, the same reading ({@link SeedResolution#manualSeed(String)}) and the same messages.
 * The seed goes to the Seed Resolution of the world being played as {@link SeedSource#MANUAL}, which verifies it and
 * decides whether the Seed Profile remembers it.
 */
public final class ManualSeed {

    /** What the player's action did: {@code done} false for a refusal, with the message to show either way. */
    public record Outcome(boolean done, Component message) {
    }

    private ManualSeed() {
    }

    /**
     * True when a seed can be typed: in a multiplayer world. In singleplayer the World Seed is read from the world,
     * so the Seed Map shows no entry (the command says why).
     */
    public static boolean available() {
        return SeedSession.current().isPresent() && !SeedSession.isSingleplayer();
    }

    /** Reads {@code typed} (a number, or a text hashed like the world creation screen) and proposes it. */
    public static Outcome type(String typed) {
        Optional<SeedResolution> resolution = SeedSession.current();
        if (resolution.isEmpty()) {
            return refused("chunkbasemod.command.no_world");
        }
        if (SeedSession.isSingleplayer()) {
            return refused("chunkbasemod.command.singleplayer");
        }
        OptionalLong seed = resolution.get().manualSeed(typed);
        if (seed.isEmpty()) {
            return refused("chunkbasemod.command.empty_seed");
        }
        return new Outcome(true, Component.translatable("chunkbasemod.command.seed_set", Long.toString(seed.getAsLong())));
    }

    /** Forgets the World Seed of the world being played, now and in its Seed Profile. */
    public static Outcome forget() {
        Optional<SeedResolution> resolution = SeedSession.current();
        if (resolution.isEmpty()) {
            return refused("chunkbasemod.command.no_world");
        }
        resolution.get().forget();
        return new Outcome(true, Component.translatable("chunkbasemod.command.forgotten"));
    }

    private static Outcome refused(String key) {
        return new Outcome(false, Component.translatable(key));
    }
}
