package dev.zeffut.chunkbasemod.map;

import dev.zeffut.chunkbasemod.world.WorldModel;
import dev.zeffut.chunkbasemod.world.WorldSpawn;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.Level;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.biome.Biome;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

class SeedMapTest {

    private static final long SEED = 8675309L;

    @BeforeAll
    static void bootstrapMinecraft() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void aTileShowsTheBiomeOfEachOfItsSamplesInThePaletteColour() {
        SeedMap map = SeedMap.open(SEED, Level.OVERWORLD);
        TileKey key = new TileKey(16, -3, 2);

        BiomeTile tile = awaitTile(map, key);

        WorldModel model = WorldModel.create(SEED, Level.OVERWORLD);
        for (int[] s : new int[][] {{0, 0}, {127, 127}, {5, 90}, {64, 3}}) {
            int blockX = key.minBlockX() + s[0] * 16, blockZ = key.minBlockZ() + s[1] * 16;
            var biome = model.biomeAt(blockX, SeedMap.SAMPLE_Y, blockZ);
            assertEquals(biome, tile.biomeAt(s[0], s[1]));
            assertEquals(BiomePalette.IN_GAME.argb(biome.identifier().toString()), tile.argb(BiomePalette.IN_GAME)[s[1] * TileKey.SIZE + s[0]]);
        }
    }

    @Test
    void aTileIsRecolouredInTheChosenPaletteWithoutSamplingTheWorldAgain() {
        SeedMap map = SeedMap.open(SEED, Level.OVERWORLD);
        TileKey key = new TileKey(16, 5, -7);
        BiomeTile tile = awaitTile(map, key);

        int[] inGame = tile.argb(BiomePalette.IN_GAME);
        int[] classic = tile.argb(BiomePalette.CLASSIC);

        for (int i : new int[] {0, 777, TileKey.SIZE * TileKey.SIZE - 1}) {
            String biome = tile.biomeAt(i % TileKey.SIZE, i / TileKey.SIZE).identifier().toString();
            assertEquals(BiomePalette.IN_GAME.argb(biome), inGame[i]);
            assertEquals(BiomePalette.CLASSIC.argb(biome), classic[i]);
        }
        assertEquals(tile, map.tile(key).orElseThrow(), "the same cached tile, not a new computation");
    }

    @Test
    void highlightingABiomeKeepsItsColourAndDimsEveryOtherBiome_withoutSamplingTheWorldAgain() {
        SeedMap map = SeedMap.open(SEED, Level.OVERWORLD);
        TileKey key = new TileKey(16, 5, -7);
        BiomeTile tile = awaitTile(map, key);
        int[] plain = tile.argb(BiomePalette.CLASSIC);
        ResourceKey<Biome> highlighted = tile.biomeAt(64, 64);

        int[] argb = tile.argb(BiomePalette.CLASSIC, Set.of(highlighted));

        int kept = 0, dimmed = 0;
        for (int i = 0; i < argb.length; i++) {
            if (tile.biomeAt(i % TileKey.SIZE, i / TileKey.SIZE).equals(highlighted)) {
                assertEquals(plain[i], argb[i], "the highlighted biome keeps its colour");
                kept++;
            } else {
                assertTrue(brightness(argb[i]) <= brightness(plain[i]) / 2 + 3 * 24, "dimmed at " + i);
                assertNotEquals(plain[i], argb[i]);
                dimmed++;
            }
        }
        assertTrue(kept > 0 && dimmed > 0, "the tile holds the biome and others: " + kept + " / " + dimmed);
        assertEquals(0xFF, argb[0] >>> 24, "still opaque");
        assertArrayEquals(plain, tile.argb(BiomePalette.CLASSIC, Set.of()), "no highlight, the palette's colours");
        assertEquals(tile, map.tile(key).orElseThrow(), "the same cached tile, not a new computation");
    }

    @Test
    void highlightingSeveralBiomesKeepsEachOfTheirColoursAndDimsTheRest() {
        SeedMap map = SeedMap.open(SEED, Level.OVERWORLD);
        TileKey key = new TileKey(16, 5, -7);
        BiomeTile tile = awaitTile(map, key);
        int[] plain = tile.argb(BiomePalette.IN_GAME);
        Set<ResourceKey<Biome>> inTile = new java.util.LinkedHashSet<>();
        for (int i = 0; i < plain.length; i++) {
            inTile.add(tile.biomeAt(i % TileKey.SIZE, i / TileKey.SIZE));
        }
        assertTrue(inTile.size() >= 3, "the tile holds at least three biomes: " + inTile);
        Set<ResourceKey<Biome>> highlighted = inTile.stream().limit(2).collect(Collectors.toSet());

        int[] argb = tile.argb(BiomePalette.IN_GAME, highlighted);

        for (int i = 0; i < argb.length; i++) {
            ResourceKey<Biome> biome = tile.biomeAt(i % TileKey.SIZE, i / TileKey.SIZE);
            assertEquals(highlighted.contains(biome) ? plain[i] : BiomePalette.dim(plain[i]), argb[i], "pixel " + i + " (" + biome.identifier() + ")");
        }
        assertArrayEquals(plain, tile.argb(BiomePalette.IN_GAME, Set.of()), "an empty set highlights nothing");
        assertEquals(tile, map.tile(key).orElseThrow(), "the same cached tile, not a new computation");
    }

    @Test
    void theBiomesOfADimensionAreTheOnesItsGeneratorCanPlace() {
        SeedMap nether = SeedMap.open(SEED, Level.NETHER);
        long deadline = System.nanoTime() + Duration.ofSeconds(30).toNanos();
        while (!nether.isReady() && System.nanoTime() < deadline) {
            List<ResourceKey<Biome>> biomes = nether.biomes();
            if (!nether.isReady()) {
                assertEquals(List.of(), biomes, "nothing before the World Model is built");
            }
            Thread.onSpinWait();
        }

        assertEquals(Set.of("nether_wastes", "crimson_forest", "warped_forest", "soul_sand_valley", "basalt_deltas"),
            nether.biomes().stream().map(biome -> biome.identifier().getPath()).collect(Collectors.toSet()));
        List<String> overworld = WorldModel.create(SEED, Level.OVERWORLD).biomes().stream().map(biome -> biome.identifier().getPath()).toList();
        assertTrue(overworld.contains("plains") && overworld.contains("deep_dark") && !overworld.contains("nether_wastes"), overworld.toString());
    }

    private static int brightness(int argb) {
        return (argb >> 16 & 0xFF) + (argb >> 8 & 0xFF) + (argb & 0xFF);
    }

    @Test
    void theWorldSpawnIsKnownOnceTheMapIsReady() {
        SeedMap map = SeedMap.open(SEED, Level.OVERWORLD);
        long deadline = System.nanoTime() + Duration.ofSeconds(30).toNanos();
        while (!map.isReady() && System.nanoTime() < deadline) {
            Optional<WorldSpawn> spawn = map.worldSpawn();
            if (!map.isReady()) {
                assertEquals(Optional.empty(), spawn, "nothing before the World Model is built");
            }
            Thread.onSpinWait();
        }

        assertEquals(Optional.of(WorldModel.create(SEED, Level.OVERWORLD).worldSpawn()), map.worldSpawn());
    }

    @Test
    void everyTileOfALargeZoomedOutViewStaysReadyOnceDrawn() throws InterruptedException {
        // The view of the bug report: a 1030 x 890 GUI pixel map at GUI scale 2, zoomed out to just under 32 blocks
        // per GUI pixel (Feature icons still shown). Its tiles, chosen as the Seed Map screen does, outnumber the
        // cache's base capacity; once drawn, none may go missing (the screen would show a hole, then compute it again).
        int width = 1030, height = 890, guiScale = 2;
        MapCamera camera = new MapCamera(0, 0, 31.6);
        int sampleStep = TileKey.sampleStepFor(camera.blocksPerPixel() / guiScale);
        List<TileKey> view = TileKey.covering(camera.blockX(0, width), camera.blockZ(0, height),
            camera.blockX(width, width), camera.blockZ(height, height), sampleStep);
        assertTrue(view.size() > SeedMap.TILE_CAPACITY, view.size() + " tiles in view");
        SeedMap map = SeedMap.open(SEED, Level.OVERWORLD);

        long deadline = System.nanoTime() + Duration.ofSeconds(90).toNanos();
        int ready;
        do {
            ready = frame(map, view);
            Thread.sleep(16);
        } while (ready < view.size() && System.nanoTime() < deadline);
        assertEquals(view.size(), ready, "the view never filled: tiles drawn kept going missing");

        for (int i = 0; i < 30; i++) {
            assertEquals(view.size(), frame(map, view), "a tile of the view went missing at frame " + i);
        }
    }

    /** One frame of the Seed Map screen's biome Layer: the tiles on screen, then each of them; how many were ready. */
    private static int frame(SeedMap map, List<TileKey> view) {
        map.retainOnly(view);
        int ready = 0;
        for (TileKey key : view) {
            if (map.tile(key).isPresent()) {
                ready++;
            }
        }
        return ready;
    }

    private static BiomeTile awaitTile(SeedMap map, TileKey key) {
        long deadline = System.nanoTime() + Duration.ofSeconds(30).toNanos();
        while (System.nanoTime() < deadline) {
            Optional<BiomeTile> tile = map.tile(key);
            if (tile.isPresent()) {
                return tile.get();
            }
            Thread.onSpinWait();
        }
        return fail("tile never ready");
    }
}
