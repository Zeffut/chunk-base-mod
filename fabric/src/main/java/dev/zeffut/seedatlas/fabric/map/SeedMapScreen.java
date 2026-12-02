package dev.zeffut.seedatlas.fabric.map;

import com.mojang.blaze3d.platform.InputConstants;
import dev.zeffut.seedatlas.map.BiomeTile;
import dev.zeffut.seedatlas.map.MapCamera;
import dev.zeffut.seedatlas.map.SeedMap;
import dev.zeffut.seedatlas.map.TileKey;
import java.util.List;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import org.jspecify.annotations.Nullable;

/**
 * The Seed Map: the Overworld biomes of the World Seed, centred on the player. Drag to pan, wheel to zoom, hover for
 * the biome and coordinates. Tiles are computed by the {@link SeedMap} in the background and shown as they arrive.
 */
public final class SeedMapScreen extends Screen {

    private static final int BACKGROUND = 0xFF101418;
    private static final int PENDING_TILE = 0xFF1C2228;
    private static final int TEXT = 0xFFFFFFFF;
    private static final int TEXT_DIM = 0xFFB0B8C0;
    private static final double WHEEL_ZOOM_STEP = 0.8;

    /** The last map opened, reused while the World Seed does not change so its tiles stay cached between openings. */
    private static @Nullable SeedMap lastMap;

    private final @Nullable SeedMap map;
    private final boolean vanillaOverworld;
    private final TileTextures textures = new TileTextures();
    private @Nullable MapCamera camera;

    private SeedMapScreen(@Nullable SeedMap map, boolean vanillaOverworld) {
        super(Component.translatable("screen.seedatlas.seed_map"));
        this.map = map;
        this.vanillaOverworld = vanillaOverworld;
    }

    /** Opens the Seed Map for the current world (singleplayer), or the "seed unknown" message (multiplayer). */
    public static SeedMapScreen open(Minecraft minecraft) {
        Optional<SingleplayerSeed> seed = SingleplayerSeed.read(minecraft);
        if (seed.isEmpty()) {
            return new SeedMapScreen(null, true);
        }
        long worldSeed = seed.get().worldSeed();
        if (lastMap == null || lastMap.worldSeed() != worldSeed || lastMap.hasFailed()) {
            lastMap = SeedMap.open(worldSeed, Level.OVERWORLD);
        }
        return new SeedMapScreen(lastMap, seed.get().vanillaOverworld());
    }

    @Override
    protected void init() {
        if (camera == null) {
            LocalPlayer player = minecraft.player;
            camera = player != null ? new MapCamera(player.getX(), player.getZ(), 2) : new MapCamera(0, 0, 2);
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void removed() {
        textures.close();
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        graphics.fill(0, 0, width, height, BACKGROUND);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        super.extractRenderState(graphics, mouseX, mouseY, partialTick);
        if (map == null) {
            graphics.centeredText(font, Component.translatable("screen.seedatlas.seed_unknown"), width / 2, height / 2 - 4, TEXT);
            return;
        }
        if (map.hasFailed()) {
            graphics.centeredText(font, Component.translatable("screen.seedatlas.failed"), width / 2, height / 2 - 4, TEXT);
            return;
        }
        if (!map.isReady()) {
            graphics.centeredText(font, Component.translatable("screen.seedatlas.preparing"), width / 2, height / 2 - 4, TEXT_DIM);
            return;
        }
        int sampleStep = sampleStep();
        drawTiles(graphics, sampleStep);
        drawPlayer(graphics);
        drawHud(graphics);
        hoverTooltip(graphics, mouseX, mouseY, sampleStep);
    }

    private int sampleStep() {
        // Tile resolution follows real (framebuffer) pixels, not GUI pixels.
        return TileKey.sampleStepFor(camera.blocksPerPixel() / minecraft.getWindow().getGuiScale());
    }

    private void drawTiles(GuiGraphicsExtractor graphics, int sampleStep) {
        List<TileKey> visible = TileKey.covering(camera.blockX(0, width), camera.blockZ(0, height),
            camera.blockX(width, width), camera.blockZ(height, height), sampleStep);
        map.retainOnly(visible);
        textures.beginFrame();
        for (TileKey key : visible) {
            // Whole GUI pixels, rounded the same way for neighbouring tiles, so tiles meet without seams.
            int x0 = (int) Math.round(camera.screenX(key.minBlockX(), width));
            int y0 = (int) Math.round(camera.screenY(key.minBlockZ(), height));
            int x1 = (int) Math.round(camera.screenX(key.minBlockX() + key.blockSpan(), width));
            int y1 = (int) Math.round(camera.screenY(key.minBlockZ() + key.blockSpan(), height));
            Optional<BiomeTile> tile = map.tile(key);
            DynamicTexture texture = tile.map(textures::texture).orElse(null);
            if (texture != null) {
                graphics.blit(texture.getTextureView(), texture.getSampler(), x0, y0, x1, y1, 0, 1, 0, 1);
            } else {
                graphics.fill(x0, y0, x1, y1, PENDING_TILE);
            }
        }
        textures.endFrame();
    }

    private void drawPlayer(GuiGraphicsExtractor graphics) {
        LocalPlayer player = minecraft.player;
        if (player == null || !Level.OVERWORLD.equals(player.level().dimension())) {
            return;
        }
        float x = (float) camera.screenX(player.getX(), width);
        float y = (float) camera.screenY(player.getZ(), height);
        graphics.pose().pushMatrix();
        graphics.pose().translate(x, y);
        // Yaw 0 faces +Z (down on the map); the marker is drawn pointing up, hence the half turn.
        graphics.pose().rotate((float) Math.toRadians(player.getYRot()) + (float) Math.PI);
        graphics.fill(-4, -4, 4, 4, 0xFF000000);
        graphics.fill(-3, -3, 3, 3, 0xFFFFFFFF);
        graphics.fill(-1, -9, 1, -3, 0xFFFFFFFF);
        graphics.fill(-2, -8, -1, -5, 0xFFFFFFFF);
        graphics.fill(1, -8, 2, -5, 0xFFFFFFFF);
        graphics.pose().popMatrix();
    }

    private void drawHud(GuiGraphicsExtractor graphics) {
        graphics.text(font, title, 6, 6, TEXT);
        graphics.text(font, Component.translatable("screen.seedatlas.seed", Long.toString(map.worldSeed())), 6, 18, TEXT_DIM);
        int line = 30;
        if (!vanillaOverworld) {
            graphics.text(font, Component.translatable("screen.seedatlas.not_vanilla"), 6, line, 0xFFFFB040);
            line += 12;
        }
        LocalPlayer player = minecraft.player;
        if (player != null && !Level.OVERWORLD.equals(player.level().dimension())) {
            graphics.text(font, Component.translatable("screen.seedatlas.overworld_only"), 6, line, TEXT_DIM);
        }
    }

    private void hoverTooltip(GuiGraphicsExtractor graphics, int mouseX, int mouseY, int sampleStep) {
        int blockX = (int) Math.floor(camera.blockX(mouseX, width));
        int blockZ = (int) Math.floor(camera.blockZ(mouseY, height));
        TileKey key = TileKey.containing(blockX, blockZ, sampleStep);
        Optional<BiomeTile> tile = map.tile(key);
        Component coordinates = Component.translatable("screen.seedatlas.coordinates", blockX, blockZ);
        if (tile.isEmpty()) {
            graphics.setTooltipForNextFrame(font, coordinates, mouseX, mouseY);
            return;
        }
        int sx = Math.floorDiv(blockX - key.minBlockX(), sampleStep);
        int sz = Math.floorDiv(blockZ - key.minBlockZ(), sampleStep);
        ResourceKey<Biome> biome = tile.get().biomeAt(sx, sz);
        graphics.setComponentTooltipForNextFrame(font,
            List.of(Component.translatable(biome.identifier().toLanguageKey("biome")), coordinates), mouseX, mouseY);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        if (camera != null && event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
            camera.drag(dx, dy);
            return true;
        }
        return super.mouseDragged(event, dx, dy);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (camera != null && scrollY != 0) {
            camera.zoomAt(Math.pow(WHEEL_ZOOM_STEP, scrollY), mouseX, mouseY, width, height);
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }
}
