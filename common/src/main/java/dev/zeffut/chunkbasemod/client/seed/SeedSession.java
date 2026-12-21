package dev.zeffut.chunkbasemod.client.seed;

import dev.zeffut.chunkbasemod.ConfigFolder;
import dev.zeffut.chunkbasemod.Constants;
import dev.zeffut.chunkbasemod.Settings;
import dev.zeffut.chunkbasemod.SettingsStore;
import dev.zeffut.chunkbasemod.crack.CrackSession;
import dev.zeffut.chunkbasemod.crack.PillarObservation;
import dev.zeffut.chunkbasemod.crack.StructureObservation;
import dev.zeffut.chunkbasemod.client.crack.HiddenBlocks;
import dev.zeffut.chunkbasemod.client.crack.StructureObserver;
import dev.zeffut.chunkbasemod.client.map.SingleplayerSeed;
import dev.zeffut.chunkbasemod.map.CompletedFeatures;
import dev.zeffut.chunkbasemod.map.ObservedFeatures;
import dev.zeffut.chunkbasemod.pin.Pins;
import dev.zeffut.chunkbasemod.pin.WaypointExport;
import dev.zeffut.chunkbasemod.seed.PlayedWorld;
import dev.zeffut.chunkbasemod.seed.SeedProfiles;
import dev.zeffut.chunkbasemod.seed.SeedResolution;
import dev.zeffut.chunkbasemod.seed.SeedSource;
import dev.zeffut.chunkbasemod.seed.SeedState;
import dev.zeffut.chunkbasemod.seed.SeedStatus;
import dev.zeffut.chunkbasemod.seed.WorldChange;
import java.nio.file.Path;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import org.jspecify.annotations.Nullable;

/**
 * The Seed Resolution of the world being played, from join to disconnect, fed by the loader hooks: the singleplayer
 * seed, the Hashed Seed of the Login and Respawn packets, the biome Observations and the client commands. In
 * multiplayer it also holds the built-in Crack (ticket 16), off until the player starts it from the Seed Map or with a
 * command (ticket 25), or the settings collect automatically: while it collects, the structures recognised in the
 * received chunks become Observations of a {@link CrackSession}, which computes only when the player asks, and whose
 * Seed Candidates are proposed to Seed Resolution as {@link SeedSource#CRACK}. The Crack only gets structures, and only
 * computes, while the World Seed is not Confirmed. In every world, singleplayer or multiplayer, seed known or not, the structures recognised also mark
 * their Features Observed on the Seed Map ({@link ObservedFeatures}, ticket 21). In multiplayer, a {@link WorldChange}
 * (ticket 39) sets aside what the profile holds of a former world once the server's world changed, and says so in chat
 * with an [Undo] that types {@value #UNDO_COMMAND}.
 */
public final class SeedSession {

    /** One thread, so verifications and Seed Profile writes happen in the order they were requested. */
    private static final ExecutorService VERIFIER = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "Chunk Base Mod seed verifier");
        thread.setDaemon(true);
        return thread;
    });

    private static @Nullable SeedProfiles profiles;
    private static @Nullable SettingsStore settings;
    private static @Nullable WaypointExport waypointExport;
    /** The Pins of the world being played, opened on join. */
    private static volatile @Nullable Pins pins;
    /** The Features marked Completed in the world being played, opened on join. */
    private static volatile @Nullable CompletedFeatures completed;
    /** The Features seen in game in the world being played, opened on join; saved on the verifier thread. */
    private static volatile @Nullable ObservedFeatures observed;
    private static final StructureObserver STRUCTURES = new StructureObserver();
    /** Whether the server keeps blocks from the client until the player sees them (ticket 40); on the client thread. */
    private static final HiddenBlocks HIDDEN_BLOCKS = new HiddenBlocks();
    private static volatile @Nullable SeedResolution current;
    private static volatile @Nullable CrackSession crack;
    /** The World Fingerprint and Set-Aside Worlds of the server being played (ticket 39). */
    private static volatile @Nullable WorldChange worldChange;
    /** The command that puts back the latest Set-Aside World. */
    public static final String UNDO_COMMAND = "/cbm crack undo";
    private static volatile OptionalLong lastHashedSeed = OptionalLong.empty();
    /** Whether structures were wanted at the last tick: chunks received while they were not get scanned on the change. */
    private static boolean scanning;
    /** The status last told to the player in chat, to announce only real changes. */
    private static SeedStatus announced = SeedStatus.UNKNOWN;
    /** The line telling how to open the Seed Map, once per world and game session (ticket 32). */
    private static final JoinMessages JOIN_MESSAGES = new JoinMessages();

    private SeedSession() {
    }

    /** Opens the settings and Seed Profiles under the loader's {@code configDir}, once at client start. */
    public static void register(Path configDir) {
        ConfigFolder config = ConfigFolder.in(configDir);
        profiles = new SeedProfiles(config.profiles());
        settings = new SettingsStore(config.settingsFile());
        settings.onChange(changed -> Minecraft.getInstance().execute(() -> settingsChanged(changed)));
        SettingsStore store = settings;
        waypointExport = new WaypointExport(store::get);
    }

    /** Called when the player leaves a world (the loader's disconnect event). */
    public static void disconnect() {
        JOIN_MESSAGES.left();
        HIDDEN_BLOCKS.clear();
        current = null;
        pins = null;
        completed = null;
        observed = null;
        closeCrack();
        lastHashedSeed = OptionalLong.empty();
    }

    /**
     * Waypoint Export, for the whole game session: Map Mod adapters register here when their Map Mod is loaded
     * ({@code SeedSession.waypointExport().register(...)}, tickets 11 and 12).
     */
    public static WaypointExport waypointExport() {
        return waypointExport;
    }

    /** The Pins of the world being played, if any (on the client thread). */
    public static Optional<Pins> pins() {
        return Optional.ofNullable(pins);
    }

    /** The Features marked Completed in the world being played, if any (on the client thread). */
    public static Optional<CompletedFeatures> completed() {
        return Optional.ofNullable(completed);
    }

    /** The Features seen in game in the world being played, if any. */
    public static Optional<ObservedFeatures> observed() {
        return Optional.ofNullable(observed);
    }

    /** The player's settings: read and changed by the commands and the Settings tab of the Seed Map. */
    public static SettingsStore settings() {
        return settings;
    }

    /** Called with the Hashed Seed of every Login and Respawn packet (before the join for the Login one). */
    public static void hashedSeedReceived(long hashedSeed) {
        lastHashedSeed = OptionalLong.of(hashedSeed);
        SeedResolution resolution = current;
        if (resolution != null) {
            resolution.hashedSeed(hashedSeed);
        }
        CrackSession session = crack;
        if (session != null) {
            session.hashedSeed(hashedSeed);
        }
    }

    /** Called when a biome Observation was kept: a Crack waiting for biomes goes on. */
    public static void biomeObserved() {
        CrackSession session = crack;
        if (session != null) {
            session.biomesChanged();
        }
    }

    /**
     * Called on the client thread for every chunk received: queues its structure scan, for the Observed Features of
     * the world being played and for the Crack while it wants structures.
     */
    public static void chunkReceived(ClientLevel level, int chunkX, int chunkZ) {
        if (wantsScans()) {
            STRUCTURES.chunkReceived(level, chunkX, chunkZ, SeedSession::structureFound, SeedSession::pillarsFound);
        }
        if (crack != null && HIDDEN_BLOCKS.wantsChecks()) {
            LevelChunk chunk = level.getChunkSource().getChunk(chunkX, chunkZ, false);
            if (chunk != null) {
                HIDDEN_BLOCKS.chunkChecked(HiddenBlocks.missingBlockEntity(view(chunk)));
                if (HIDDEN_BLOCKS.serverHides()) {
                    Constants.LOG.info("Chunk Base Mod: the server hides block entities (chests, spawners...) until they are seen");
                }
            }
        }
    }

    /**
     * Called on the client thread for every block a block update (single or of a section) sets: a block the server may
     * have hidden, now shown, gets its chunk's structures looked for again (ticket 40).
     */
    public static void blockChanged(ClientLevel level, BlockPos pos, BlockState state) {
        if (HiddenBlocks.reveals(state) && wantsScans()) {
            STRUCTURES.blockRevealed(level, pos.getX() >> 4, pos.getZ() >> 4, SeedSession::structureFound, SeedSession::pillarsFound);
        }
    }

    /** Structures are looked for, for the Observed Features of the world being played or for the Crack. */
    private static boolean wantsScans() {
        CrackSession session = crack;
        return observed != null || session != null && wantsStructures(session);
    }

    /** Whether the server visibly hides blocks (chests, spawners...) until the player sees them (ticket 40). */
    public static boolean blocksHidden() {
        return HIDDEN_BLOCKS.serverHides();
    }

    private static HiddenBlocks.ChunkView view(LevelChunk chunk) {
        return new HiddenBlocks.ChunkView() {
            @Override
            public Iterable<BlockPos> candidates(java.util.function.Predicate<BlockState> wanted) {
                LevelChunkSection[] sections = chunk.getSections();
                java.util.List<BlockPos> positions = new java.util.ArrayList<>();
                int minX = chunk.getPos().getMinBlockX(), minZ = chunk.getPos().getMinBlockZ();
                for (int i = 0; i < sections.length; i++) {
                    if (sections[i].hasOnlyAir() || !sections[i].maybeHas(wanted)) {
                        continue;
                    }
                    int minY = chunk.getSectionYFromSectionIndex(i) << 4;
                    // Only the blocks matching, so few positions are kept (immutable: the loop's position is reused).
                    for (int y = 0; y < 16; y++) {
                        for (int z = 0; z < 16; z++) {
                            for (int x = 0; x < 16; x++) {
                                if (wanted.test(sections[i].getBlockState(x, y, z))) {
                                    positions.add(new BlockPos(minX + x, minY + y, minZ + z));
                                }
                            }
                        }
                    }
                }
                return positions;
            }

            @Override
            public BlockState state(BlockPos pos) {
                return chunk.getBlockState(pos);
            }

            @Override
            public boolean hasBlockEntity(BlockPos pos) {
                return chunk.getBlockEntities().containsKey(pos);
            }
        };
    }

    private static void structureFound(StructureObservation observation) {
        ObservedFeatures features = observed;
        if (features != null && features.observe(observation, lastHashedSeed)) {
            Constants.LOG.info("Chunk Base Mod: {} observed (start chunk {}, {})", observation.kind(), observation.chunkX(), observation.chunkZ());
        }
        CrackSession session = crack;
        if (session != null && wantsStructures(session) && session.observe(observation)) {
            Constants.LOG.info("Chunk Base Mod: {} recorded for the Crack (start chunk {}, {})", observation.kind(),
                observation.chunkX(), observation.chunkZ());
        }
    }

    private static void pillarsFound(PillarObservation pillars) {
        CrackSession session = crack;
        if (session != null && wantsStructures(session) && session.observe(pillars)) {
            Constants.LOG.info("Chunk Base Mod: End pillars {} recorded for the Crack", pillars.heights());
        }
    }

    /** Structures matter while the Crack collects and the World Seed is not (known to be) Confirmed. */
    private static boolean wantsStructures(CrackSession session) {
        SeedResolution resolution = current;
        return resolution != null && resolution.settled() && resolution.status().state() != SeedState.CONFIRMED
            && session.status().collecting();
    }

    private static void openCrack(SeedResolution resolution) {
        // The resolution's biome Observations give the upper bits when the Hashed Seed is spoofed or missing.
        CrackSession session = CrackSession.open(resolution.world(), profiles,
            seeds -> resolution.propose(SeedSource.CRACK, seeds), VERIFIER,
            Math.max(1, Runtime.getRuntime().availableProcessors() / 2), resolution.biomeCheck());
        lastHashedSeed.ifPresent(session::hashedSeed);
        session.autoCollect(settings.get().crackAutoCollect());
        STRUCTURES.clear();
        scanning = false;
        crack = session;
        worldChange = WorldChange.open(profiles, resolution, session, observed, pins);
    }

    private static void closeCrack() {
        CrackSession session = crack;
        crack = null;
        worldChange = null;
        STRUCTURES.clear();
        if (session != null) {
            session.close();
        }
    }

    /** The Crack of the world being played, in multiplayer (it may not collect nor compute). */
    public static Optional<CrackSession> crack() {
        return Optional.ofNullable(crack);
    }

    /** The World Fingerprint and Set-Aside Worlds of the server being played (on the client thread). */
    public static Optional<WorldChange> worldChange() {
        return Optional.ofNullable(worldChange);
    }

    /** The structure scans of this session. */
    public static StructureObserver structures() {
        return STRUCTURES;
    }

    /**
     * Scans again the chunks loaded around the player (after a start or a reset, their structures were not, or no
     * longer, recorded). On the client thread.
     */
    public static void rescanLoadedChunks(Minecraft minecraft) {
        CrackSession session = crack;
        ClientLevel level = minecraft.level;
        if (session == null || level == null || minecraft.player == null) {
            return;
        }
        STRUCTURES.clear();
        int radius = minecraft.options.renderDistance().get();
        int centreX = minecraft.player.getBlockX() >> 4, centreZ = minecraft.player.getBlockZ() >> 4;
        for (int x = centreX - radius; x <= centreX + radius; x++) {
            for (int z = centreZ - radius; z <= centreZ + radius; z++) {
                if (level.getChunkSource().getChunk(x, z, false) != null) {
                    chunkReceived(level, x, z);
                }
            }
        }
    }

    private static void settingsChanged(Settings changed) {
        CrackSession session = crack;
        if (session != null) {
            // The structures around the player are scanned by the next tick once the collection is wanted.
            session.autoCollect(changed.crackAutoCollect());
        }
    }

    /**
     * The player starts the Crack (Seed Map button or command): it records the structures met, those around the
     * player first. On the client thread. False outside a server.
     */
    public static boolean startCrack() {
        CrackSession session = crack;
        if (session == null) {
            return false;
        }
        session.start();
        scanning = false;
        return true;
    }

    /** Called when the player joins a world (the loader's join event, after the Login packet). */
    public static void join(ClientPacketListener handler, Minecraft minecraft) {
        Optional<SingleplayerSeed> singleplayer = SingleplayerSeed.read(minecraft);
        PlayedWorld world = singleplayer.map(seed -> PlayedWorld.singleplayer(seed.saveFolder()))
            .orElseGet(() -> PlayedWorld.server(serverAddress(handler, minecraft)));
        SeedResolution resolution = SeedResolution.start(world, profiles, VERIFIER);
        singleplayer.ifPresent(seed -> resolution.singleplayerSeed(seed.worldSeed()));
        lastHashedSeed.ifPresent(resolution::hashedSeed);
        current = resolution;
        pins = Pins.open(world, profiles, waypointExport);
        completed = CompletedFeatures.open(world, profiles);
        observed = ObservedFeatures.open(world, profiles, VERIFIER);
        closeCrack();
        HIDDEN_BLOCKS.clear();
        if (singleplayer.isEmpty()) {
            openCrack(resolution);
        }
        JOIN_MESSAGES.joined(world.kind() + ":" + world.id());
        Constants.LOG.info("Chunk Base Mod: resolving the World Seed of {} {}", world.kind(), world.id());
    }

    private static String serverAddress(ClientPacketListener handler, Minecraft minecraft) {
        ServerData server = minecraft.getCurrentServer();
        if (server != null && !server.ip.isBlank()) {
            return server.ip;
        }
        return handler.getConnection().getRemoteAddress().toString();
    }

    /**
     * Runs the Crack only while the World Seed is not Confirmed (once a remembered seed has been verified again),
     * and tells the player in chat of its key steps and of the multiplayer seed status changes (set, confirmed,
     * rejected...).
     */
    public static void tick(Minecraft minecraft) {
        CrackSession session = crack;
        SeedResolution resolution = current;
        if (resolution != null && minecraft.player != null) {
            JOIN_MESSAGES.tick(settings.get().joinMessage(), isSingleplayer(), resolution.status().state(), resolution.settled())
                .ifPresent(kind -> minecraft.player.sendSystemMessage(JoinMessageText.of(kind)));
        }
        if (minecraft.level != null && wantsScans()) {
            STRUCTURES.tick(minecraft.level, SeedSession::structureFound, SeedSession::pillarsFound);
        }
        WorldChange change = worldChange;
        if (change != null && minecraft.player != null) {
            change.check().ifPresent(outcome -> minecraft.player.sendSystemMessage(SeedCommands.prefixed(
                Component.empty().append(CrackStatusText.setAside(outcome)).append(" ").append(undoLink()))));
        }
        if (session != null && resolution != null) {
            // Off as soon as Confirmed; on again only once verified otherwise (a proposal alone makes it pending).
            if (resolution.status().state() == SeedState.CONFIRMED) {
                session.activate(false);
            } else if (resolution.settled()) {
                session.activate(true);
            }
            // The chunks around the player arrive before the remembered seed is verified: scan them once it is not.
            boolean wanted = wantsStructures(session);
            if (wanted && !scanning) {
                rescanLoadedChunks(minecraft);
            }
            scanning = wanted;
            for (CrackSession.Milestone milestone : session.takeMilestones()) {
                if (minecraft.player != null) {
                    minecraft.player.sendSystemMessage(Component.translatable("chunkbasemod.announce",
                        CrackStatusText.milestone(milestone, session.status())));
                }
            }
        }
        SeedStatus status = status();
        boolean changed = status.state() != announced.state() || !status.worldSeed().equals(announced.worldSeed())
            || !status.reason().equals(announced.reason());
        if (!changed) {
            return;
        }
        announced = status;
        if (minecraft.player != null && !isSingleplayer() && status.state() != SeedState.UNKNOWN) {
            minecraft.player.sendSystemMessage(Component.translatable("chunkbasemod.announce", SeedStatusText.summary(status))
                .append(status.reason().isPresent() ? Component.literal(" ").append(SeedStatusText.reason(status)) : Component.empty()));
        }
    }

    /** "[Undo]" in yellow: a click types {@value #UNDO_COMMAND}, hovering says so. */
    public static Component undoLink() {
        return Component.literal("[").append(Component.translatable("chunkbasemod.toast.undo")).append("]").withStyle(style -> style
            .withColor(ChatFormatting.YELLOW)
            .withClickEvent(new ClickEvent.SuggestCommand(UNDO_COMMAND))
            .withHoverEvent(new HoverEvent.ShowText(Component.translatable("chunkbasemod.help.click", UNDO_COMMAND))));
    }

    /** The resolution of the world being played, if any. */
    public static Optional<SeedResolution> current() {
        return Optional.ofNullable(current);
    }

    /** The status of the world being played ({@link SeedStatus#UNKNOWN} outside a world). */
    public static SeedStatus status() {
        SeedResolution resolution = current;
        return resolution != null ? resolution.status() : SeedStatus.UNKNOWN;
    }

    /** True when the World Seed comes from the integrated server (nothing to verify, no observations needed). */
    public static boolean isSingleplayer() {
        return status().source().filter(SeedSource.SINGLEPLAYER::equals).isPresent();
    }
}
