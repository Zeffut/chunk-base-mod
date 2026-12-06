package dev.zeffut.chunkbasemod.fabric.gametest;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.logging.LogUtils;
import dev.zeffut.chunkbasemod.Settings;
import dev.zeffut.chunkbasemod.client.seed.PinCommands;
import dev.zeffut.chunkbasemod.client.seed.SeedCommands;
import dev.zeffut.chunkbasemod.map.SeedMap;
import dev.zeffut.chunkbasemod.pin.AreaPins;
import dev.zeffut.chunkbasemod.pin.Pin;
import dev.zeffut.chunkbasemod.pin.Pins;
import dev.zeffut.chunkbasemod.pin.WaypointExport;
import dev.zeffut.chunkbasemod.seed.PlayedWorld;
import dev.zeffut.chunkbasemod.seed.SeedProfiles;
import dev.zeffut.chunkbasemod.world.BlockArea;
import dev.zeffut.chunkbasemod.world.FeatureKind;
import dev.zeffut.chunkbasemod.world.FeatureRegion;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.Executor;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.Holder;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.chunk.PalettedContainerFactory;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.chunk.UpgradeData;
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;
import org.slf4j.Logger;

/**
 * {@code /cbm pins area} on a real world (ticket 37): the player's request, "a waypoint for every ancient city between
 * -2500 -2500 and 2500 2500", run through the client command tree against a world of a fixed seed. The Pins made are
 * exactly the ancient cities the server's own worldgen starts there (STRUCTURE_STARTS on a ProtoChunk, normal preset,
 * server registries and templates, as {@link FeaturesKnownAnswerGameTest}), each at the middle of the structure, as one
 * Pin Group; the same command for mineshafts finds more than the limit and makes nothing. Logs
 * {@code [ChunkBaseModAreaPins]} lines.
 */
public class PinsAreaCommandGameTest {

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final long SEED = 8675309L;
    private static final BlockArea AREA = BlockArea.of(-2500, -2500, 2500, 2500);

    @GameTest(maxTicks = WallClock.NO_TICK_LIMIT)
    public void pinsAreaCommandPinsTheAncientCitiesTheServerGenerates(GameTestHelper helper) {
        Path dir;
        try {
            dir = Files.createTempDirectory("chunkbasemod-area-pins");
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        Pins pins = Pins.open(PlayedWorld.server("gametest.example.net"), new SeedProfiles(dir), new WaypointExport(() -> Settings.DEFAULTS));
        SeedMap map = SeedMap.open(SEED, Level.OVERWORLD);
        Executor serverThread = helper.getLevel().getServer();
        List<String> answers = Collections.synchronizedList(new ArrayList<>());
        CommandDispatcher<Object> dispatcher = new CommandDispatcher<>();
        new SeedCommands<Object>((source, line) -> answers.add("said " + keys(line)), (source, line) -> answers.add("error " + keys(line)),
            () -> { }, new PinCommands.Context() {
                @Override
                public Optional<PinCommands.Place> place() {
                    return Optional.of(new PinCommands.Place(pins, map));
                }

                @Override
                public Executor gameThread() {
                    return serverThread;
                }

                @Override
                public AreaPins.Naming naming() {
                    // The dedicated server has no translations of the mod: the names are built from the ids here.
                    return new AreaPins.Naming() {
                        @Override
                        public String pin(FeatureKind kind) {
                            return kind.id();
                        }

                        @Override
                        public String group(Set<FeatureKind> kinds, int count) {
                            return String.join(", ", kinds.stream().map(FeatureKind::id).toList()) + " ×" + count;
                        }
                    };
                }
            }).register(dispatcher);
        long start = System.nanoTime();
        try {
            helper.assertTrue(dispatcher.execute("cbm pins area ancient_city 2500 2500 -2500 -2500", new Object()) == 1, "the command runs");
            helper.assertTrue(dispatcher.execute("chunkbasemod pins area mineshaft -2500 -2500 2500 2500", new Object()) == 1, "with either name");
        } catch (CommandSyntaxException e) {
            throw new IllegalStateException(e);
        }
        helper.assertTrue(answers.size() == 2 && answers.stream().allMatch(answer -> answer.startsWith("said ")),
            "it says at once that it is looking: " + answers);

        WallClock.succeedWithin(helper, Duration.ofMinutes(4), () -> helper.assertTrue(answers.size() == 4, "both done: " + answers), () -> {
            LOGGER.info("[ChunkBaseModAreaPins] answers after {} ms: {}", (System.nanoTime() - start) / 1_000_000, answers);
            Set<String> expected = new Reference(helper, SEED).ancientCities(AREA);
            Set<String> pinned = new TreeSet<>();
            pins.all().forEach(pin -> pinned.add(pin.x() + "," + pin.z()));
            LOGGER.info("[ChunkBaseModAreaPins] {} ancient cities generated in {}, {} pinned: {}", expected.size(), AREA, pinned.size(), pinned);
            helper.assertTrue(expected.size() >= 2, "the area holds ancient cities: " + expected);
            helper.assertTrue(pinned.equals(expected), "one Pin on each ancient city the server generates: expected " + expected + ", pinned " + pinned);
            helper.assertTrue(pins.all().size() == expected.size(), "no Pin twice");
            List<Pin.Group> groups = pins.groups();
            helper.assertTrue(groups.size() == 1 && groups.getFirst().name().equals("ancient_city ×" + expected.size()), "one group: " + groups);
            helper.assertTrue(answers.stream().anyMatch(answer -> answer.startsWith("said ") && answer.contains("chunkbasemod.area.pinned")),
                "the ancient cities pinned, told: " + answers);
            helper.assertTrue(pins.all().stream().allMatch(pin -> pin.group().equals(Optional.of(groups.getFirst()))
                && pin.feature().map(Pin.FeatureRef::kind).orElse("").equals("ancient_city") && pin.dimension().equals(Level.OVERWORLD)),
                "each in the group, on an ancient city of the Overworld");
            helper.assertTrue(answers.stream().anyMatch(answer -> answer.startsWith("error ") && answer.contains("chunkbasemod.area.too_many")),
                "the mineshafts are more than the limit, told: " + answers);
            helper.assertTrue(pins.all().stream().noneMatch(pin -> pin.feature().map(Pin.FeatureRef::kind).orElse("").equals("mineshaft")),
                "and no mineshaft is pinned");
        });
    }

    /** The translation keys of {@code line} and of everything in it, in order: what it says, whatever the language. */
    private static String keys(Component line) {
        List<String> keys = new ArrayList<>();
        collect(line, keys);
        return String.join(" ", keys);
    }

    private static void collect(Component line, List<String> keys) {
        if (line.getContents() instanceof TranslatableContents translatable) {
            keys.add(translatable.getKey());
            for (Object argument : translatable.getArgs()) {
                if (argument instanceof Component child) {
                    collect(child, keys);
                }
            }
        }
        line.getSiblings().forEach(child -> collect(child, keys));
    }

    /** The server's worldgen for a seed (normal preset, server registries and templates). */
    private static final class Reference {
        private final RegistryAccess registries;
        private final StructureTemplateManager templates;
        private final NoiseBasedChunkGenerator generator;
        private final ChunkGeneratorStructureState structureState;
        private final LevelHeightAccessor height;
        private final StructureManager structureManager;
        private final Holder<StructureSet> ancientCities;

        Reference(GameTestHelper helper, long seed) {
            this.registries = helper.getLevel().getServer().registryAccess();
            this.templates = VersionedVanilla.templates(helper.getLevel().getServer());
            LevelStem stem = registries.lookupOrThrow(Registries.WORLD_PRESET).getOrThrow(WorldPresets.NORMAL).value().overworld().orElseThrow();
            this.generator = (NoiseBasedChunkGenerator) stem.generator();
            RandomState randomState = VersionedVanilla.randomState(registries, generator, seed);
            this.structureState = generator.createState(registries.lookupOrThrow(Registries.STRUCTURE_SET), randomState, seed);
            this.height = LevelHeightAccessor.create(stem.type().value().minY(), stem.type().value().height());
            this.structureManager = new StructureManager(helper.getLevel(), new WorldOptions(seed, true, false), null);
            this.ancientCities = registries.lookupOrThrow(Registries.STRUCTURE_SET).getOrThrow(FeatureKind.ANCIENT_CITY.structureSet());
        }

        /** "x,z" of the middle of every ancient city the server starts whose middle is in {@code area}. */
        Set<String> ancientCities(BlockArea area) {
            Set<String> found = new TreeSet<>();
            for (FeatureRegion region : area.regions()) {
                for (int cz = region.minChunkZ(); cz < region.minChunkZ() + FeatureRegion.SIZE_CHUNKS; cz++) {
                    for (int cx = region.minChunkX(); cx < region.minChunkX() + FeatureRegion.SIZE_CHUNKS; cx++) {
                        if (!ancientCities.value().placement().isStructureChunk(structureState, cx, cz)) {
                            continue;
                        }
                        ProtoChunk chunk = new ProtoChunk(new ChunkPos(cx, cz), UpgradeData.EMPTY, height, PalettedContainerFactory.create(registries), null);
                        generator.createStructures(registries, structureState, structureManager, chunk, templates, Level.OVERWORLD);
                        chunk.getAllStarts().forEach((structure, start) -> {
                            boolean ancientCity = ancientCities.value().structures().stream().anyMatch(entry -> entry.structure().value() == structure);
                            BoundingBox box = start.getBoundingBox();
                            int x = (box.minX() + box.maxX()) / 2, z = (box.minZ() + box.maxZ()) / 2;
                            if (ancientCity && start.isValid() && area.contains(x, z)) {
                                found.add(x + "," + z);
                            }
                        });
                    }
                }
            }
            return found;
        }
    }
}
