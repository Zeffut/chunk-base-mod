package dev.zeffut.chunkbasemod.fabric.gametest;

import dev.zeffut.chunkbasemod.client.VersionedScreens;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.logging.LogUtils;
import dev.zeffut.chunkbasemod.client.map.SeedMapScreen;
import dev.zeffut.chunkbasemod.client.seed.SeedSession;
import dev.zeffut.chunkbasemod.seed.SeedSource;
import dev.zeffut.chunkbasemod.seed.SeedState;
import dev.zeffut.chunkbasemod.seed.SeedStatus;
import java.nio.file.Path;
import java.util.Optional;
import java.util.OptionalLong;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.TestInput;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestDedicatedServerContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.resources.language.I18n;
import org.slf4j.Logger;

import static dev.zeffut.chunkbasemod.fabric.gametest.MultiplayerSeedClientGameTest.assertThat;
import static dev.zeffut.chunkbasemod.fabric.gametest.MultiplayerSeedClientGameTest.awaitMapDrawn;
import static dev.zeffut.chunkbasemod.fabric.gametest.MultiplayerSeedClientGameTest.awaitStatus;
import static dev.zeffut.chunkbasemod.fabric.gametest.MultiplayerSeedClientGameTest.closeScreen;
import static dev.zeffut.chunkbasemod.fabric.gametest.MultiplayerSeedClientGameTest.openSeedMap;
import static dev.zeffut.chunkbasemod.fabric.gametest.SettingsClientGameTest.clickWidget;

/**
 * Typing the World Seed in the Seed Map (ticket 22), on a real dedicated server of a known World Seed, with real
 * clicks and keys. On the "World Seed unknown" page: an empty entry is refused with the command's message; a wrong
 * seed, reached with Tab and sent with Enter, is rejected by the Hashed Seed; the right one, sent with the Use button,
 * is confirmed and the map is drawn. In the Settings tab: the current seed is shown, a text seed replaces it (hashed
 * like the world creation screen, then rejected), the right one comes back with Change, and Forget clears it.
 * Opt-in, opens a game window: {@code ./gradlew :fabric:runClientGameTest}.
 */
public class SeedEntryClientGameTest implements FabricClientGameTest {

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final long SEED = 8675309L;
    /** {@code "hello".hashCode()}: the World Seed the world creation screen makes of the text "hello". */
    private static final long HELLO = 99162322L;

    @Override
    public void runTest(ClientGameTestContext context) {
        MapChoices.reset(context);
        MultiplayerSeedClientGameTest.clearSeedProfiles();
        // The Crack stays off (the default): only the typed seeds change the status here.
        context.runOnClient(mc -> SeedSession.settings().update(s -> s.withCrackAutoCollect(false)));
        try (TestDedicatedServerContext server = context.worldBuilder()
            .setUseConsistentSettings(false)
            .adjustSettings(settings -> settings.setSeed(Long.toString(SEED)))
            .createServer();
             var connection = server.connect()) {
            VersionedClientTests.chunks(connection).waitForChunksRender();
            assertThat(SeedSession.status().state() == SeedState.UNKNOWN, "no seed on a new server");

            // The "World Seed unknown" page has the entry.
            openSeedMap(context);
            assertThat(context.computeOnClient(mc -> screen(mc).map() == null && screen(mc).seedField().isPresent()),
                "a seed entry on the World Seed unknown page");
            Path unknown = context.takeScreenshot("seed_entry_unknown");
            LOGGER.info("[ChunkBaseModSeedEntryTest] unknown page: {}", unknown.toAbsolutePath());

            // Nothing typed: refused with the command's message, nothing changes.
            clickWidget(context, "screen.chunkbasemod.seed_entry.use");
            assertMessage(context, "chunkbasemod.command.empty_seed");
            assertThat(SeedSession.status().state() == SeedState.UNKNOWN, "still no seed after an empty entry");

            // Keyboard: Tab reaches the field, typing goes there, Enter sends it. Seed 1 is wrong: rejected.
            focusFieldWithTab(context);
            typeInFocusedField(context, "1");
            context.getInput().pressKey(InputConstants.KEY_RETURN);
            SeedStatus wrong = awaitStatus(context, s -> s.state() == SeedState.REJECTED, "seed 1 rejected");
            assertThat(wrong.worldSeed().equals(OptionalLong.of(1)) && wrong.source().equals(Optional.of(SeedSource.MANUAL)),
                "the typed seed went through Seed Resolution: " + wrong);
            context.waitTicks(2);
            assertThat(context.computeOnClient(mc -> screen(mc).map() == null && screen(mc).seedField().isPresent()),
                "the rejected page keeps the entry");
            context.takeScreenshot("seed_entry_rejected");

            // Mouse: the right seed, sent with the Use button: confirmed, and the map is drawn.
            clickField(context);
            typeInFocusedField(context, Long.toString(SEED));
            clickWidget(context, "screen.chunkbasemod.seed_entry.use");
            awaitStatus(context, s -> s.state() == SeedState.CONFIRMED && s.worldSeed().equals(OptionalLong.of(SEED)), "seed confirmed");
            context.waitFor(mc -> VersionedScreens.current(mc) instanceof SeedMapScreen screen && screen.map() != null
                && screen.map().worldSeed() == SEED, MultiplayerSeedClientGameTest.TIMEOUT_TICKS);
            awaitMapDrawn(context, "seed_entry_confirmed");

            // Settings tab: the current seed is shown.
            clickWidget(context, "screen.chunkbasemod.tab.settings");
            context.waitFor(mc -> screen(mc).tab() == SeedMapScreen.Tab.SETTINGS);
            context.waitTicks(3);
            assertThat(context.computeOnClient(mc -> texts(mc).stream().anyMatch(text -> text.contains(Long.toString(SEED))
                && text.contains(I18n.get("chunkbasemod.state.confirmed")))), "the Settings tab shows the confirmed seed");
            Path settings = context.takeScreenshot("seed_entry_settings");
            LOGGER.info("[ChunkBaseModSeedEntryTest] Settings tab: {}", settings.toAbsolutePath());

            // A text seed replaces it, hashed like the world creation screen; the server's Hashed Seed rejects it.
            clickField(context);
            typeInFocusedField(context, "hello");
            context.getInput().pressKey(InputConstants.KEY_RETURN);
            SeedStatus hello = awaitStatus(context, s -> s.worldSeed().equals(OptionalLong.of(HELLO)) && s.state() == SeedState.REJECTED,
                "text seed hello rejected");
            LOGGER.info("[ChunkBaseModSeedEntryTest] text seed: {}", hello);
            context.waitFor(mc -> VersionedScreens.current(mc) instanceof SeedMapScreen screen && screen.map() == null
                && screen.tab() == SeedMapScreen.Tab.SETTINGS, MultiplayerSeedClientGameTest.TIMEOUT_TICKS);

            // Change brings the right seed back.
            clickField(context);
            typeInFocusedField(context, " " + SEED + " ");
            clickWidget(context, "chunkbasemod.settings.seed.change");
            awaitStatus(context, s -> s.state() == SeedState.CONFIRMED && s.worldSeed().equals(OptionalLong.of(SEED)), "seed changed back");

            // Forget, like /chunkbasemod seed forget, in two clicks (ticket 34, F14): the first one only asks for the second.
            context.waitTicks(3);
            clickWidget(context, "chunkbasemod.settings.seed.forget");
            context.waitTicks(5);
            assertThat(context.computeOnClient(mc -> screen(mc).forgetAsksConfirmation()), "the first click asks for confirmation");
            assertThat(context.computeOnClient(mc -> SeedSession.status().state() == SeedState.CONFIRMED), "the seed is not forgotten after one click");
            assertThat(context.computeOnClient(mc -> texts(mc).contains(I18n.get("chunkbasemod.settings.seed.forget.confirm"))),
                "the button now says to click again");
            Path confirm = context.takeScreenshot("seed_entry_forget_confirm");
            LOGGER.info("[ChunkBaseModSeedEntryTest] Forget asks for a second click: {}", confirm.toAbsolutePath());
            clickWidget(context, "chunkbasemod.settings.seed.forget.confirm");
            awaitStatus(context, s -> s.state() == SeedState.UNKNOWN, "seed forgotten");
            context.waitFor(mc -> VersionedScreens.current(mc) instanceof SeedMapScreen screen && screen.map() == null,
                MultiplayerSeedClientGameTest.TIMEOUT_TICKS);
            context.takeScreenshot("seed_entry_forgotten");
            closeScreen(context);
        }
    }

    private static SeedMapScreen screen(Minecraft mc) {
        if (VersionedScreens.current(mc) instanceof SeedMapScreen screen) {
            return screen;
        }
        throw new AssertionError("expected: the Seed Map screen, got " + VersionedScreens.current(mc));
    }

    private static java.util.List<String> texts(Minecraft mc) {
        return VersionedScreens.current(mc).children().stream().filter(AbstractWidget.class::isInstance)
            .map(w -> ((AbstractWidget) w).getMessage().getString()).toList();
    }

    private static void assertMessage(ClientGameTestContext context, String key) {
        Optional<String> message = context.computeOnClient(mc -> screen(mc).seedEntryMessage());
        String expected = context.computeOnClient(mc -> I18n.get(key));
        assertThat(message.equals(Optional.of(expected)), "message " + expected + ", got " + message);
    }

    private static void clickField(ClientGameTestContext context) {
        double[] at = context.computeOnClient(mc -> {
            EditBox field = screen(mc).seedField().orElseThrow(() -> new AssertionError("expected: a seed field"));
            assertThat(field.visible, "the seed field is visible");
            double scale = mc.getWindow().getGuiScale();
            return new double[] {(field.getX() + field.getWidth() / 2.0) * scale, (field.getY() + field.getHeight() / 2.0) * scale};
        });
        TestInput input = context.getInput();
        input.setCursorPos(at[0], at[1]);
        context.waitTick();
        input.pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
        context.waitTick();
        assertThat(context.computeOnClient(mc -> screen(mc).seedField().map(AbstractWidget::isFocused).orElse(false)),
            "the seed field has the focus after a click");
    }

    private static void focusFieldWithTab(ClientGameTestContext context) {
        for (int i = 0; i < 12; i++) {
            context.getInput().pressKey(InputConstants.KEY_TAB);
            context.waitTick();
            if (context.computeOnClient(mc -> screen(mc).seedField().map(AbstractWidget::isFocused).orElse(false))) {
                return;
            }
        }
        throw new AssertionError("expected: the seed field reachable with Tab");
    }

    /** Clears the focused seed field with the keyboard, types {@code text} and checks it landed there. */
    private static void typeInFocusedField(ClientGameTestContext context, String text) {
        TestInput input = context.getInput();
        input.pressKey(InputConstants.KEY_END);
        for (int i = 0; i < 24; i++) {
            input.pressKey(InputConstants.KEY_BACKSPACE);
        }
        input.typeChars(text);
        context.waitTick();
        String value = context.computeOnClient(mc -> screen(mc).seedField().map(EditBox::getValue).orElse(null));
        assertThat(text.equals(value), "typed " + text + " in the seed field, got " + value);
    }
}
