package dev.zeffut.seedatlas.fabric.map;

import dev.zeffut.seedatlas.Constants;
import dev.zeffut.seedatlas.world.FeatureKind;
import java.util.EnumMap;
import java.util.Map;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;

/**
 * The icon of each Feature Kind: 16 x 16 pixel art drawn for Seed Atlas ({@code assets/seedatlas/textures/feature/<id>.png}),
 * never taken from another map tool (ADR-0005).
 */
final class FeatureIcons {

    /** Texture side, in texture pixels. */
    static final int TEXTURE_SIZE = 16;

    private static final Map<FeatureKind, Identifier> TEXTURES = new EnumMap<>(FeatureKind.class);

    static {
        for (FeatureKind kind : FeatureKind.values()) {
            TEXTURES.put(kind, Identifier.fromNamespaceAndPath(Constants.MOD_ID, "textures/feature/" + kind.id() + ".png"));
        }
    }

    private FeatureIcons() {
    }

    /** Draws the icon of {@code kind} in the square at ({@code x}, {@code y}) of side {@code size}, tinted by {@code colour} (ARGB). */
    static void draw(GuiGraphicsExtractor graphics, FeatureKind kind, int x, int y, int size, int colour) {
        graphics.blit(RenderPipelines.GUI_TEXTURED, TEXTURES.get(kind), x, y, 0, 0, size, size,
            TEXTURE_SIZE, TEXTURE_SIZE, TEXTURE_SIZE, TEXTURE_SIZE, colour);
    }
}
