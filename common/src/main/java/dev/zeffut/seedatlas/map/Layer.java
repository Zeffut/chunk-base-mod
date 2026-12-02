package dev.zeffut.seedatlas.map;

/**
 * The Layers of the Seed Map. Each one can be shown or hidden by default in the settings ({@code layer.<id>.default}
 * in the settings file); the structure Layers of tickets 06 to 08 are added here and get their setting with no
 * other change.
 */
public enum Layer {

    BIOMES("biomes");

    private final String id;

    Layer(String id) {
        this.id = id;
    }

    /** The id used in the settings file and the translation keys, e.g. {@code biomes}. */
    public String id() {
        return id;
    }
}
