package dev.zeffut.chunkbasemod.fabric.map;

import dev.zeffut.chunkbasemod.crack.CrackProgress;
import dev.zeffut.chunkbasemod.crack.CrackSession;
import dev.zeffut.chunkbasemod.crack.CrackStatus;
import dev.zeffut.chunkbasemod.fabric.seed.CrackStatusText;
import dev.zeffut.chunkbasemod.fabric.seed.SeedSession;
import dev.zeffut.chunkbasemod.fabric.seed.SeedStatusText;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import org.jspecify.annotations.Nullable;

/**
 * The seed cracker on the "World Seed unknown" (or rejected) page of the Seed Map, in multiplayer (ticket 25). Off by
 * default: a line says what it does and "Start the seed cracker" starts the collection. While it collects, a live
 * checklist of each path's requirements (lifting structures and bits, filters apart, Hashed Seed; End pillars and bits
 * of any structures), what to do next, "Stop", and "Crack the seed", greyed out with the reason until a path is
 * ready. While it computes, a progress bar (part of the search done, time elapsed and left) and "Cancel". Both buttons
 * do what {@code /chunkbasemod crack start|stop|compute|cancel} do.
 *
 * <p>Drawn by {@link #render}, which also places the buttons under the text; the same call with {@code draw} false only
 * measures, so that the page can centre its whole block.
 */
final class CrackPanel {

    static final int BUTTON_HEIGHT = 20;
    private static final int LINE = 10;
    private static final int GAP = 4;
    private static final int BAR_HEIGHT = 6;
    private static final int BAR_WIDTH = 220;
    private static final int COLUMN_GAP = 16;
    private static final int TEXT_DIM = 0xFFB0B8C0;
    private static final int BAR_BACK = 0xFF303840;
    private static final int BAR_FILL = 0xFF60C060;

    private @Nullable Button startStop;
    private @Nullable Button computeCancel;
    /** The answer to the last button pressed, until another one is pressed. */
    private @Nullable Component feedback;
    private String tooltipShown = "";

    /** Whether the panel is shown: on a server, where the world has a Crack. */
    static boolean available() {
        return SeedSession.crack().isPresent();
    }

    /** Builds the two buttons (placed by {@link #render}). */
    void init(Font font, Consumer<AbstractWidget> add) {
        int width = Math.max(110, Math.max(font.width(Component.translatable("screen.chunkbasemod.crack.start")),
            font.width(Component.translatable("screen.chunkbasemod.crack.compute"))) + 16);
        startStop = Button.builder(Component.translatable("screen.chunkbasemod.crack.start"), pressed -> startOrStop())
            .bounds(0, 0, width, BUTTON_HEIGHT).build();
        computeCancel = Button.builder(Component.translatable("screen.chunkbasemod.crack.compute"), pressed -> computeOrCancel())
            .bounds(0, 0, width, BUTTON_HEIGHT).build();
        add.accept(startStop);
        add.accept(computeCancel);
    }

    /** "Start the seed cracker" or "Stop" (tests and tooling). */
    Optional<Button> startStopButton() {
        return Optional.ofNullable(startStop);
    }

    /** "Crack the seed" or "Cancel" (tests and tooling). */
    Optional<Button> computeCancelButton() {
        return Optional.ofNullable(computeCancel);
    }

    private void startOrStop() {
        SeedSession.crack().ifPresent(crack -> {
            if (crack.status().collecting()) {
                crack.stop();
                feedback = Component.translatable("chunkbasemod.command.crack.stopped");
            } else {
                SeedSession.startCrack();
                feedback = null;
            }
        });
    }

    private void computeOrCancel() {
        SeedSession.crack().ifPresent(crack -> {
            if (crack.status().computing()) {
                crack.cancel();
                feedback = Component.translatable("chunkbasemod.command.crack.cancelled");
            } else {
                CrackSession.Compute result = crack.compute();
                feedback = result == CrackSession.Compute.STARTED ? null : CrackStatusText.compute(result, crack.status());
            }
        });
    }

    /**
     * Draws the panel from {@code y}, centred in {@code width}, and places the buttons; returns the y below it. With
     * {@code draw} false, only measures. The lines that only repeat what the panel already says (why "Crack the seed"
     * is greyed out, also its tooltip; the Structure Seeds left) are left out when they would go below {@code bottom}.
     */
    int render(GuiGraphicsExtractor graphics, Font font, int y, int width, int bottom, boolean draw) {
        Optional<CrackSession> session = SeedSession.crack();
        if (session.isEmpty()) {
            hide();
            return y;
        }
        CrackStatus status = session.get().status();
        boolean started = status.collecting() || status.computing();
        boolean anything = status.progress().observations() > 0 || status.progress().pillarsSeen();
        y = centred(graphics, font, List.of(CrackStatusText.title(status)), y, width, draw);
        if (!started && !anything) {
            y = centred(graphics, font, List.of(new CrackStatusText.Line(Component.translatable("screen.chunkbasemod.crack.off"),
                TEXT_DIM)), y, width, draw);
        } else {
            y = columns(graphics, font, CrackStatusText.requirements(status), y + 2, width, draw);
            if (!status.computing()) {
                // While it computes, the progress bar below says what is going on.
                y = centred(graphics, font, List.of(CrackStatusText.hint(status)), y + 2, width, draw);
            }
        }
        y = buttons(status, y + GAP, width, draw);
        if (status.computing()) {
            y = progress(graphics, font, status.progress(), y, width, bottom, draw);
        } else if (!status.requirements().met() && started && y + LINE + 1 <= bottom) {
            y = centred(graphics, font, List.of(new CrackStatusText.Line(
                CrackStatusText.computeRefusal(CrackSession.Compute.NEED_MORE_DATA, status), TEXT_DIM)), y, width, draw);
        }
        if (feedback != null) {
            y = centred(graphics, font, List.of(new CrackStatusText.Line(feedback, SeedStatusText.WARNING_COLOUR)), y, width, draw);
        }
        return y;
    }

    private void hide() {
        if (startStop != null) {
            startStop.visible = false;
        }
        if (computeCancel != null) {
            computeCancel.visible = false;
        }
    }

    /** The two buttons side by side, labelled and enabled for {@code status}. */
    private int buttons(CrackStatus status, int y, int width, boolean draw) {
        if (startStop == null || computeCancel == null) {
            return y;
        }
        if (draw) {
            startStop.setMessage(Component.translatable(status.collecting() ? "screen.chunkbasemod.crack.stop" : "screen.chunkbasemod.crack.start"));
            computeCancel.setMessage(Component.translatable(status.computing() ? "screen.chunkbasemod.crack.cancel" : "screen.chunkbasemod.crack.compute"));
            computeCancel.active = status.computing() || status.requirements().met();
            Component reason = computeCancel.active ? Component.translatable(status.computing()
                ? "screen.chunkbasemod.crack.cancel.tooltip" : "screen.chunkbasemod.crack.compute.tooltip")
                : CrackStatusText.computeRefusal(CrackSession.Compute.NEED_MORE_DATA, status);
            if (!reason.getString().equals(tooltipShown)) {
                tooltipShown = reason.getString();
                computeCancel.setTooltip(Tooltip.create(reason));
            }
            startStop.setTooltip(Tooltip.create(Component.translatable(status.collecting()
                ? "screen.chunkbasemod.crack.stop.tooltip" : "screen.chunkbasemod.crack.start.tooltip")));
            int left = (width - startStop.getWidth() - GAP - computeCancel.getWidth()) / 2;
            startStop.setPosition(left, y);
            computeCancel.setPosition(left + startStop.getWidth() + GAP, y);
            startStop.visible = true;
            computeCancel.visible = true;
        }
        return y + BUTTON_HEIGHT + GAP;
    }

    /** The bar of the search running, and "Searching: 42% · 0:31 elapsed · about 0:43 left". */
    private int progress(GuiGraphicsExtractor graphics, Font font, CrackProgress progress, int y, int width, int bottom, boolean draw) {
        CrackProgress.Search search = progress.search();
        if (search.known()) {
            int barWidth = Math.min(BAR_WIDTH, width - 20);
            int left = (width - barWidth) / 2;
            if (draw) {
                graphics.fill(left, y, left + barWidth, y + BAR_HEIGHT, BAR_BACK);
                graphics.fill(left, y, left + (int) Math.round(barWidth * search.fraction()), y + BAR_HEIGHT, BAR_FILL);
            }
            y += BAR_HEIGHT + 3;
        }
        List<CrackStatusText.Line> lines = new java.util.ArrayList<>();
        if (search.known()) {
            lines.add(new CrackStatusText.Line(CrackStatusText.search(search), SeedStatusText.NEUTRAL_COLOUR));
        }
        if (progress.structureSeedCandidates() > 0 && y + (lines.size() + 1) * (LINE + 1) <= bottom) {
            lines.add(new CrackStatusText.Line(Component.translatable("chunkbasemod.crack.candidates", progress.structureSeedCandidates()), TEXT_DIM));
        }
        return centred(graphics, font, lines, y, width, draw);
    }

    /** The checklist in two columns (lifting path, End pillars path) when the screen is wide enough, else in one. */
    private static int columns(GuiGraphicsExtractor graphics, Font font, List<CrackStatusText.Line> lines, int y, int width, boolean draw) {
        int liftingLines = 4;
        int columnWidth = Math.min(220, (width - 20 - COLUMN_GAP) / 2);
        if (columnWidth < 150) {
            return centred(graphics, font, lines, y, width, draw);
        }
        int left = (width - 2 * columnWidth - COLUMN_GAP) / 2;
        int leftBottom = column(graphics, font, lines.subList(0, liftingLines), left, y, columnWidth, draw);
        int rightBottom = column(graphics, font, lines.subList(liftingLines, lines.size()), left + columnWidth + COLUMN_GAP, y,
            columnWidth, draw);
        return Math.max(leftBottom, rightBottom);
    }

    private static int column(GuiGraphicsExtractor graphics, Font font, List<CrackStatusText.Line> lines, int x, int y, int width,
                              boolean draw) {
        boolean first = true;
        for (CrackStatusText.Line line : lines) {
            // The path's title, then its items, indented.
            int indent = first ? 0 : 6;
            for (FormattedCharSequence part : font.split(line.text(), width - indent)) {
                if (draw) {
                    graphics.text(font, part, x + indent, y, line.colour());
                }
                y += LINE;
            }
            first = false;
        }
        return y;
    }

    private static int centred(GuiGraphicsExtractor graphics, Font font, List<CrackStatusText.Line> lines, int y, int width, boolean draw) {
        for (CrackStatusText.Line line : lines) {
            for (FormattedCharSequence part : font.split(line.text(), width - 20)) {
                if (draw) {
                    graphics.centeredText(font, part, width / 2, y, line.colour());
                }
                y += LINE + 1;
            }
        }
        return y;
    }
}
