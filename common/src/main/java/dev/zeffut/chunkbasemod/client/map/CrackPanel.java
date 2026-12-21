package dev.zeffut.chunkbasemod.client.map;

import dev.zeffut.chunkbasemod.crack.CrackProgress;
import dev.zeffut.chunkbasemod.crack.CrackSession;
import dev.zeffut.chunkbasemod.crack.CrackState;
import dev.zeffut.chunkbasemod.seed.WorldChange;
import dev.zeffut.chunkbasemod.crack.CrackStatus;
import dev.zeffut.chunkbasemod.client.seed.CrackStatusText;
import dev.zeffut.chunkbasemod.client.seed.SeedSession;
import dev.zeffut.chunkbasemod.client.seed.SeedStatusText;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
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
 * default: a line says what it does and "Start the seed cracker" starts the collection. While it collects: the
 * structures found, then each method side by side (ticket 33: its percentage and bar, what is left to find or see, its
 * technical numbers in a tooltip on the method), what to do next, "Stop", and "Crack the seed", greyed out with the
 * reason until a method is ready. While it computes, a progress bar (part of the search done, time elapsed and left)
 * and "Cancel". Both buttons do what {@code /chunkbasemod crack start|stop|compute|cancel} do.
 *
 * <p>Ticket 39: once the former world of a server was set aside, a line says so with "Undo" ({@code crack undo}); after
 * a failed Crack, "Keep only this world's structures" ({@code crack keep-this-world}, when the structures come from more
 * than one world) and "Clear all" ({@code crack reset}).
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
    /** The bar under a method's title. */
    private static final int ROUTE_BAR_HEIGHT = 3;
    private static final int COLUMN_GAP = 16;
    private static final int TEXT_DIM = 0xFFB0B8C0;
    private static final int BAR_BACK = 0xFF303840;
    private static final int BAR_FILL = 0xFF60C060;
    /** A method not ready yet: its bar in the colour of the cracker collecting. */
    private static final int BAR_FILL_PARTIAL = 0xFFD09030;

    private @Nullable Button startStop;
    private @Nullable Button computeCancel;
    /** Puts back what was set aside (ticket 39). */
    private @Nullable Button undo;
    /** After a failure: sets aside the structures of other worlds. */
    private @Nullable Button keepThisWorld;
    /** After a failure: forgets every structure. */
    private @Nullable Button clearAll;
    /** The answer to the last button pressed, until another one is pressed. */
    private @Nullable Component feedback;
    private String tooltipShown = "";
    /** Where each method was last drawn, for its details tooltip. */
    private final List<RouteArea> routeAreas = new ArrayList<>();

    /** A method and the rectangle it was drawn in. */
    private record RouteArea(int x0, int y0, int x1, int y1, CrackStatusText.Route route) {
    }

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
        undo = hidden(Button.builder(Component.translatable("chunkbasemod.toast.undo"), pressed -> undo())
            .bounds(0, 0, font.width(Component.translatable("chunkbasemod.toast.undo")) + 16, BUTTON_HEIGHT)
            .tooltip(Tooltip.create(Component.translatable("screen.chunkbasemod.crack.undo.tooltip"))).build());
        keepThisWorld = hidden(Button.builder(Component.translatable("screen.chunkbasemod.crack.keep_this_world"), pressed -> keepThisWorld())
            .bounds(0, 0, font.width(Component.translatable("screen.chunkbasemod.crack.keep_this_world")) + 16, BUTTON_HEIGHT)
            .tooltip(Tooltip.create(Component.translatable("screen.chunkbasemod.crack.keep_this_world.tooltip"))).build());
        clearAll = hidden(Button.builder(Component.translatable("screen.chunkbasemod.crack.clear_all"), pressed -> clearAll())
            .bounds(0, 0, font.width(Component.translatable("screen.chunkbasemod.crack.clear_all")) + 16, BUTTON_HEIGHT)
            .tooltip(Tooltip.create(Component.translatable("screen.chunkbasemod.crack.clear_all.tooltip"))).build());
        add.accept(undo);
        add.accept(keepThisWorld);
        add.accept(clearAll);
    }

    private static Button hidden(Button button) {
        button.visible = false;
        return button;
    }

    /** "Undo" next to what was set aside, if shown (tests and tooling). */
    Optional<Button> undoButton() {
        return Optional.ofNullable(undo).filter(button -> button.visible);
    }

    /** "Keep only this world's structures", if shown (tests and tooling). */
    Optional<Button> keepThisWorldButton() {
        return Optional.ofNullable(keepThisWorld).filter(button -> button.visible);
    }

    /** "Clear all", if shown (tests and tooling). */
    Optional<Button> clearAllButton() {
        return Optional.ofNullable(clearAll).filter(button -> button.visible);
    }

    private void undo() {
        SeedSession.worldChange().ifPresent(change -> feedback = change.undo().map(CrackStatusText::putBack)
            .orElse(Component.translatable("chunkbasemod.world_change.nothing_to_undo")));
    }

    private void keepThisWorld() {
        SeedSession.worldChange().ifPresent(change -> feedback = change.keepOnlyThisWorld().isPresent() ? null
            : Component.translatable("chunkbasemod.world_change.no_other_world"));
    }

    private void clearAll() {
        SeedSession.crack().ifPresent(crack -> {
            crack.reset();
            SeedSession.rescanLoadedChunks(Minecraft.getInstance());
            feedback = Component.translatable("chunkbasemod.command.crack.reset");
        });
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
        if (draw) {
            routeAreas.clear();
        }
        y = centred(graphics, font, List.of(CrackStatusText.title(status)), y, width, draw);
        y = setAside(graphics, font, y, width, draw);
        if (!started && !anything) {
            y = centred(graphics, font, List.of(new CrackStatusText.Line(Component.translatable("screen.chunkbasemod.crack.off"),
                TEXT_DIM)), y, width, draw);
        } else {
            y = centred(graphics, font, List.of(CrackStatusText.found(status)), y + 1, width, draw);
            y = routes(graphics, font, CrackStatusText.routes(status), y + 2, width, draw);
            if (!status.computing()) {
                // While it computes, the progress bar below says what is going on.
                y = centred(graphics, font, List.of(CrackStatusText.hint(status)), y + 2, width, draw);
            }
            if (SeedSession.blocksHidden() && !status.requirements().met()) {
                y = centred(graphics, font, List.of(CrackStatusText.hiddenBlocks()), y + 2, width, draw);
            }
        }
        y = buttons(status, y + GAP, width, draw);
        y = failureButtons(session.get(), status, y, width, draw);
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
        for (Button button : new Button[] {startStop, computeCancel, undo, keepThisWorld, clearAll}) {
            if (button != null) {
                button.visible = false;
            }
        }
    }

    /** What was set aside in this session, with "Undo" under it; nothing if nothing was. */
    private int setAside(GuiGraphicsExtractor graphics, Font font, int y, int width, boolean draw) {
        Optional<WorldChange.Outcome> notice = SeedSession.worldChange().flatMap(WorldChange::notice);
        if (notice.isEmpty() || undo == null) {
            if (draw && undo != null) {
                undo.visible = false;
            }
            return y;
        }
        y = centred(graphics, font, List.of(new CrackStatusText.Line(CrackStatusText.setAside(notice.get()), SeedStatusText.WARNING_COLOUR)),
            y + 1, width, draw);
        if (draw) {
            undo.setPosition((width - undo.getWidth()) / 2, y);
            undo.visible = true;
        }
        return y + BUTTON_HEIGHT + GAP;
    }

    /**
     * After a failed Crack: "Keep only this world's structures" (when they come from more than one world) and "Clear
     * all", side by side; nothing otherwise.
     */
    private int failureButtons(CrackSession session, CrackStatus status, int y, int width, boolean draw) {
        if (keepThisWorld == null || clearAll == null) {
            return y;
        }
        boolean failed = status.progress().state() == CrackState.FAILED;
        boolean keep = failed && session.spansWorlds() && session.currentFingerprint().isPresent();
        if (draw) {
            keepThisWorld.visible = keep;
            clearAll.visible = failed;
        }
        if (!failed) {
            return y;
        }
        if (draw) {
            int total = clearAll.getWidth() + (keep ? keepThisWorld.getWidth() + GAP : 0);
            int left = (width - total) / 2;
            if (keep) {
                keepThisWorld.setPosition(left, y);
                left += keepThisWorld.getWidth() + GAP;
            }
            clearAll.setPosition(left, y);
        }
        return y + BUTTON_HEIGHT + GAP;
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

    /** Where each method was last drawn, {x0, y0, x1, y1} (tests: its details show on hover). */
    List<int[]> routeBoxes() {
        return routeAreas.stream().map(area -> new int[] {area.x0(), area.y0(), area.x1(), area.y1()}).toList();
    }

    /** The details of the method under the mouse, as a tooltip (the bits, seed hash, pillar seed...), if any. */
    void tooltip(GuiGraphicsExtractor graphics, Font font, int mouseX, int mouseY) {
        for (RouteArea area : routeAreas) {
            if (mouseX >= area.x0() && mouseX < area.x1() && mouseY >= area.y0() && mouseY < area.y1()) {
                List<Component> lines = new ArrayList<>();
                lines.add(Component.translatable("chunkbasemod.crack.details.title", area.route().title().text()));
                lines.addAll(area.route().details());
                graphics.setComponentTooltipForNextFrame(font, lines, mouseX, mouseY);
                return;
            }
        }
    }

    /** The methods in two columns (structures, End pillars) when the screen is wide enough, else one under the other. */
    private int routes(GuiGraphicsExtractor graphics, Font font, List<CrackStatusText.Route> routes, int y, int width, boolean draw) {
        int columnWidth = Math.min(220, (width - 20 - COLUMN_GAP) / 2);
        if (columnWidth < 150) {
            int stackedWidth = Math.min(300, width - 20);
            for (CrackStatusText.Route route : routes) {
                y = route(graphics, font, route, (width - stackedWidth) / 2, y, stackedWidth, draw) + 2;
            }
            return y;
        }
        int left = (width - 2 * columnWidth - COLUMN_GAP) / 2;
        int bottom = y;
        for (int i = 0; i < routes.size(); i++) {
            bottom = Math.max(bottom, route(graphics, font, routes.get(i), left + i * (columnWidth + COLUMN_GAP), y, columnWidth, draw));
        }
        return bottom;
    }

    /** One method: its title, its bar, then what is left to do; returns the y below it. */
    private int route(GuiGraphicsExtractor graphics, Font font, CrackStatusText.Route route, int x, int y, int width, boolean draw) {
        int top = y;
        for (FormattedCharSequence part : font.split(route.title().text(), width)) {
            if (draw) {
                graphics.text(font, part, x, y, route.title().colour());
            }
            y += LINE;
        }
        if (draw) {
            graphics.fill(x, y, x + width, y + ROUTE_BAR_HEIGHT, BAR_BACK);
            graphics.fill(x, y, x + (int) Math.round(width * route.fraction()), y + ROUTE_BAR_HEIGHT,
                route.ready() ? BAR_FILL : BAR_FILL_PARTIAL);
        }
        y += ROUTE_BAR_HEIGHT + 3;
        for (CrackStatusText.Line item : route.items()) {
            for (FormattedCharSequence part : font.split(item.text(), width)) {
                if (draw) {
                    graphics.text(font, part, x, y, item.colour());
                }
                y += LINE;
            }
        }
        if (draw) {
            routeAreas.add(new RouteArea(x, top, x + width, y, route));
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
