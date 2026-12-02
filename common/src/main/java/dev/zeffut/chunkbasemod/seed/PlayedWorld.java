package dev.zeffut.chunkbasemod.seed;

import java.util.Objects;

/**
 * A played world, the key of its Seed Profile: a server address in multiplayer, a save folder name in singleplayer.
 */
public record PlayedWorld(Kind kind, String id) {

    public enum Kind {
        SERVER, SINGLEPLAYER
    }

    public PlayedWorld {
        Objects.requireNonNull(kind);
        Objects.requireNonNull(id);
    }

    public static PlayedWorld server(String address) {
        return new PlayedWorld(Kind.SERVER, address.trim().toLowerCase(java.util.Locale.ROOT));
    }

    public static PlayedWorld singleplayer(String saveFolder) {
        return new PlayedWorld(Kind.SINGLEPLAYER, saveFolder);
    }
}
