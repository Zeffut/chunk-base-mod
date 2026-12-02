package dev.zeffut.seedatlas.fabric.seed;

import dev.zeffut.seedatlas.Constants;
import dev.zeffut.seedatlas.fabric.map.SingleplayerSeed;
import dev.zeffut.seedatlas.seed.PlayedWorld;
import dev.zeffut.seedatlas.seed.SeedProfiles;
import dev.zeffut.seedatlas.seed.SeedResolution;
import dev.zeffut.seedatlas.seed.SeedSource;
import dev.zeffut.seedatlas.seed.SeedState;
import dev.zeffut.seedatlas.seed.SeedStatus;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

/**
 * The Seed Resolution of the world being played, from join to disconnect, fed by the Fabric hooks: the singleplayer
 * seed, the Hashed Seed of the Login and Respawn packets, the biome Observations and the client commands.
 */
public final class SeedSession {

    /** One thread, so verifications and Seed Profile writes happen in the order they were requested. */
    private static final ExecutorService VERIFIER = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "Seed Atlas seed verifier");
        thread.setDaemon(true);
        return thread;
    });

    private static @Nullable SeedProfiles profiles;
    private static volatile @Nullable SeedResolution current;
    private static volatile OptionalLong lastHashedSeed = OptionalLong.empty();
    /** The status last told to the player in chat, to announce only real changes. */
    private static SeedStatus announced = SeedStatus.UNKNOWN;

    private SeedSession() {
    }

    public static void register() {
        profiles = new SeedProfiles(FabricLoader.getInstance().getConfigDir().resolve(Constants.MOD_ID).resolve("profiles"));
        ClientPlayConnectionEvents.JOIN.register((handler, sender, minecraft) -> join(handler, minecraft));
        ClientPlayConnectionEvents.DISCONNECT.register((handler, minecraft) -> {
            current = null;
            lastHashedSeed = OptionalLong.empty();
        });
    }

    /** Called with the Hashed Seed of every Login and Respawn packet (before the join for the Login one). */
    public static void hashedSeedReceived(long hashedSeed) {
        lastHashedSeed = OptionalLong.of(hashedSeed);
        SeedResolution resolution = current;
        if (resolution != null) {
            resolution.hashedSeed(hashedSeed);
        }
    }

    private static void join(ClientPacketListener handler, Minecraft minecraft) {
        Optional<SingleplayerSeed> singleplayer = SingleplayerSeed.read(minecraft);
        PlayedWorld world = singleplayer.map(seed -> PlayedWorld.singleplayer(seed.saveFolder()))
            .orElseGet(() -> PlayedWorld.server(serverAddress(handler, minecraft)));
        SeedResolution resolution = SeedResolution.start(world, profiles, VERIFIER);
        singleplayer.ifPresent(seed -> resolution.singleplayerSeed(seed.worldSeed()));
        lastHashedSeed.ifPresent(resolution::hashedSeed);
        current = resolution;
        Constants.LOG.info("Seed Atlas: resolving the World Seed of {} {}", world.kind(), world.id());
    }

    private static String serverAddress(ClientPacketListener handler, Minecraft minecraft) {
        ServerData server = minecraft.getCurrentServer();
        if (server != null && !server.ip.isBlank()) {
            return server.ip;
        }
        return handler.getConnection().getRemoteAddress().toString();
    }

    /** Tells the player in chat when the multiplayer seed status changes (set, confirmed, rejected...). */
    public static void tick(Minecraft minecraft) {
        SeedStatus status = status();
        boolean changed = status.state() != announced.state() || !status.worldSeed().equals(announced.worldSeed())
            || !status.reason().equals(announced.reason());
        if (!changed) {
            return;
        }
        announced = status;
        if (minecraft.player != null && !isSingleplayer() && status.state() != SeedState.UNKNOWN) {
            minecraft.player.sendSystemMessage(Component.translatable("seedatlas.announce", SeedStatusText.summary(status))
                .append(status.reason().isPresent() ? Component.literal(" ").append(SeedStatusText.reason(status)) : Component.empty()));
        }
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
