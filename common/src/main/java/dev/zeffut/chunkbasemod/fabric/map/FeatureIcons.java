package dev.zeffut.chunkbasemod.fabric.map;

import dev.zeffut.chunkbasemod.Constants;
import dev.zeffut.chunkbasemod.map.Layer;
import dev.zeffut.chunkbasemod.world.FeatureKind;
import java.util.EnumMap;
import java.util.Map;
import java.util.Optional;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;

/**
 * The icon of each Feature Kind: 16 x 16 pixel art drawn for Chunk Base Mod ({@code assets/chunkbasemod/textures/feature/<id>.png}),
 * never taken from another map tool (ADR-0005).
 */
final class FeatureIcons {

    /** Texture side, in texture pixels. */
    static final int TEXTURE_SIZE = 16;

    private static final Map<Layer, Identifier> TEXTURES = new EnumMap<>(Layer.class);

    static {
        for (Layer layer : Layer.values()) {
            if (layer != Layer.BIOMES) {
                TEXTURES.put(layer, Identifier.fromNamespaceAndPath(Constants.MOD_ID, "textures/feature/" + layer.id() + ".png"));
            }
        }
    }

    private FeatureIcons() {
    }

    /** Draws the icon of {@code kind} in the square at ({@code x}, {@code y}) of side {@code size}, tinted by {@code colour} (ARGB). */
    static void draw(GuiGraphicsExtractor graphics, FeatureKind kind, int x, int y, int size, int colour) {
        draw(graphics, Layer.of(kind), x, y, size, colour);
    }

    /** True if {@code layer} has an icon (every Layer but the biomes). */
    static boolean has(Layer layer) {
        return TEXTURES.containsKey(layer);
    }

    /** Draws the icon of {@code layer}, which must have one ({@link #has}). */
    static void draw(GuiGraphicsExtractor graphics, Layer layer, int x, int y, int size, int colour) {
        Identifier texture = Optional.ofNullable(TEXTURES.get(layer)).orElseThrow(() -> new IllegalArgumentException("No icon for " + layer));
        graphics.blit(RenderPipelines.GUI_TEXTURED, texture, x, y, 0, 0, size, size,
            TEXTURE_SIZE, TEXTURE_SIZE, TEXTURE_SIZE, TEXTURE_SIZE, colour);
    }
}
