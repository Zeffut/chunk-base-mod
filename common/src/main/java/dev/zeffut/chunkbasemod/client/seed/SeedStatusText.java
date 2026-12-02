package dev.zeffut.chunkbasemod.client.seed;

import dev.zeffut.chunkbasemod.seed.SeedSource;
import dev.zeffut.chunkbasemod.seed.SeedState;
import dev.zeffut.chunkbasemod.seed.SeedStatus;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

/** How a {@link SeedStatus} reads to the player, shared by the Seed Map's status panel and {@code /chunkbasemod status}. */
public final class SeedStatusText {

    public static final int CONFIRMED_COLOUR = 0xFF7FD67F;
    public static final int WARNING_COLOUR = 0xFFFFB040;
    public static final int REJECTED_COLOUR = 0xFFFF6060;
    public static final int NEUTRAL_COLOUR = 0xFFB0B8C0;

    private SeedStatusText() {
    }

    public static Component state(SeedState state) {
        return Component.translatable("chunkbasemod.state." + state.name().toLowerCase(Locale.ROOT));
    }

    public static Component source(SeedSource source) {
        return Component.translatable("chunkbasemod.source." + source.name().toLowerCase(Locale.ROOT));
    }

    public static int colour(SeedState state) {
        return switch (state) {
            case CONFIRMED -> CONFIRMED_COLOUR;
            case CANDIDATE -> WARNING_COLOUR;
            case REJECTED -> REJECTED_COLOUR;
            case UNKNOWN -> NEUTRAL_COLOUR;
        };
    }

    /** "Status: Confirmed (manual)". */
    public static Component summary(SeedStatus status) {
        MutableComponent line = Component.translatable("chunkbasemod.status.state", state(status.state()));
        status.source().ifPresent(source -> line.append(" (").append(source(source)).append(")"));
        return line;
    }

    /** Lines for {@code /chunkbasemod status}. */
    public static List<Component> details(SeedStatus status) {
        List<Component> lines = new ArrayList<>();
        lines.add(summary(status));
        status.worldSeed().ifPresent(seed -> lines.add(Component.translatable("screen.chunkbasemod.seed", Long.toString(seed))));
        status.reason().ifPresent(reason -> lines.add(reason(status)));
        if (status.state() == SeedState.UNKNOWN) {
            lines.add(Component.translatable("chunkbasemod.status.how_to"));
        } else if (status.biomesChecked() > 0) {
            lines.add(Component.translatable("chunkbasemod.status.biomes", status.biomesChecked() - status.biomeMismatches(),
                status.biomesChecked()));
        }
        return lines;
    }

    public static Component reason(SeedStatus status) {
        return status.reason()
            .<Component>map(reason -> Component.translatable("chunkbasemod.reason." + reason.name().toLowerCase(Locale.ROOT)))
            .orElse(Component.empty());
    }
}
