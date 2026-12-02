package dev.zeffut.chunkbasemod.fabric.map;

import com.mojang.blaze3d.platform.NativeImage;
import dev.zeffut.chunkbasemod.map.BiomePalette;
import dev.zeffut.chunkbasemod.map.BiomeTile;
import dev.zeffut.chunkbasemod.map.TileKey;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.biome.Biome;
import org.jspecify.annotations.Nullable;

/**
 * GPU textures of the Seed Map tiles on screen. Render thread only. A texture lives while its tile is drawn: tiles
 * not drawn during a frame are freed at the end of that frame, and everything is freed when the screen closes. The
 * pixels stay in the Tile Cache, so a tile scrolled back into view is only re-uploaded, never recomputed.
 */
final class TileTextures implements AutoCloseable {

    /** Uploads per frame, to keep frames smooth while many tiles arrive at once. */
    private static final int MAX_UPLOADS_PER_FRAME = 8;

    private final Map<TileKey, DynamicTexture> textures = new HashMap<>();
    private final Set<TileKey> usedThisFrame = new HashSet<>();
    private int uploadsThisFrame;
    private BiomePalette palette = BiomePalette.IN_GAME;
    private @Nullable ResourceKey<Biome> highlighted;

    void beginFrame() {
        usedThisFrame.clear();
        uploadsThisFrame = 0;
    }

    /**
     * The texture of a ready tile in {@code palette}, with {@code highlighted} standing out if not null, uploading it if
     * needed; null if this frame's upload budget is spent. A palette or highlight change drops every texture, so the
     * tiles are uploaded again in the new colours.
     */
    DynamicTexture texture(BiomeTile tile, BiomePalette palette, @Nullable ResourceKey<Biome> highlighted) {
        if (palette != this.palette || !Objects.equals(highlighted, this.highlighted)) {
            close();
            this.palette = palette;
            this.highlighted = highlighted;
        }
        DynamicTexture texture = textures.get(tile.key());
        if (texture == null) {
            if (uploadsThisFrame >= MAX_UPLOADS_PER_FRAME) {
                return null;
            }
            uploadsThisFrame++;
            NativeImage image = new NativeImage(TileKey.SIZE, TileKey.SIZE, false);
            int[] argb = tile.argb(palette, highlighted);
            for (int z = 0; z < TileKey.SIZE; z++) {
                for (int x = 0; x < TileKey.SIZE; x++) {
                    image.setPixel(x, z, argb[z * TileKey.SIZE + x]);
                }
            }
            texture = new DynamicTexture(() -> "Chunk Base Mod tile " + tile.key(), image);
            textures.put(tile.key(), texture);
        }
        usedThisFrame.add(tile.key());
        return texture;
    }

    /** Frees the textures of tiles not drawn this frame. */
    void endFrame() {
        Iterator<Map.Entry<TileKey, DynamicTexture>> it = textures.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<TileKey, DynamicTexture> entry = it.next();
            if (!usedThisFrame.contains(entry.getKey())) {
                entry.getValue().close();
                it.remove();
            }
        }
    }

    @Override
    public void close() {
        textures.values().forEach(DynamicTexture::close);
        textures.clear();
    }
}
