package dev.zeffut.chunkbasemod.client.map;

import dev.zeffut.chunkbasemod.client.seed.ManualSeed;
import dev.zeffut.chunkbasemod.client.seed.SeedStatusText;
import java.util.Optional;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Util;
import org.jspecify.annotations.Nullable;

/**
 * The World Seed entry of the Seed Map (ticket 22): a text field and a button, on the "World Seed unknown" page of the
 * Map tab and in the World Seed section of the Settings tab, plus a Forget button there. Enter in the field submits
 * too (the screen routes it). It goes through {@link ManualSeed}, as the command does: same reading, same checks,
 * same messages, shown under the field instead of in chat. The typed text and the last message survive the rebuilds
 * of the screen's widgets. Forgetting asks for a second click (ticket 34, review item F14): the first one turns the button
 * into a red "Click again to forget" for {@link #CONFIRM_TIME} milliseconds.
 */
final class SeedEntry {

    /** Long enough for any number and for the texts players use as seeds; the world creation screen allows 32. */
    private static final int MAX_LENGTH = 64;
    /** How long the Forget button waits for its second click, in milliseconds. */
    static final long CONFIRM_TIME = 5000;

    private String text = "";
    private ManualSeed.@Nullable Outcome feedback;
    private @Nullable EditBox field;
    private @Nullable Button forgetButton;
    /** Until when a click on Forget forgets (the first click asked for confirmation), or 0. */
    private long confirmUntil;

    /** The text field, at the given place (its y may be moved later). */
    EditBox field(Font font, int x, int y, int width, int height) {
        EditBox box = new EditBox(font, x, y, width, height, Component.translatable("screen.chunkbasemod.seed_entry.field"));
        box.setMaxLength(MAX_LENGTH);
        box.setValue(text);
        box.setHint(Component.translatable("screen.chunkbasemod.seed_entry.hint").withStyle(ChatFormatting.DARK_GRAY));
        box.setTooltip(Tooltip.create(Component.translatable("screen.chunkbasemod.seed_entry.tooltip")));
        box.setResponder(value -> text = value);
        field = box;
        return box;
    }

    /** The button that submits the typed seed, named {@code key}. */
    Button submitButton(String key) {
        return Button.builder(Component.translatable(key), pressed -> submit())
            .tooltip(Tooltip.create(Component.translatable("screen.chunkbasemod.seed_entry.tooltip")))
            .build();
    }

    /**
     * The button that forgets the World Seed of the world, like {@code /chunkbasemod seed forget}, in two clicks: the
     * first asks for the second, which must come within {@link #CONFIRM_TIME}.
     */
    Button forgetButton(boolean seedKnown) {
        Button button = Button.builder(Component.translatable("chunkbasemod.settings.seed.forget"), pressed -> forgetClicked())
            .build();
        button.active = seedKnown;
        forgetButton = button;
        showForget(confirming());
        return button;
    }

    private boolean confirming() {
        return confirmUntil != 0 && Util.getMillis() < confirmUntil;
    }

    private void forgetClicked() {
        if (confirming()) {
            confirmUntil = 0;
            showForget(false);
            forget();
        } else {
            confirmUntil = Util.getMillis() + CONFIRM_TIME;
            showForget(true);
        }
    }

    private void showForget(boolean confirm) {
        if (forgetButton == null) {
            return;
        }
        forgetButton.setMessage(confirm ? Component.translatable("chunkbasemod.settings.seed.forget.confirm").withStyle(ChatFormatting.RED)
            : Component.translatable("chunkbasemod.settings.seed.forget"));
        forgetButton.setTooltip(Tooltip.create(Component.translatable(confirm ? "chunkbasemod.settings.seed.forget.confirm.tooltip"
            : "chunkbasemod.settings.seed.forget.tooltip", CONFIRM_TIME / 1000)));
    }

    /** Each tick: a Forget left unconfirmed goes back to normal. */
    void tick() {
        if (confirmUntil != 0 && !confirming()) {
            confirmUntil = 0;
            showForget(false);
        }
    }

    /** True while the Forget button waits for its second click (tests and tooling). */
    boolean forgetAsksConfirmation() {
        return confirming();
    }

    boolean isField(@Nullable Object widget) {
        return widget != null && widget == field;
    }

    /** Submits the typed seed; once accepted the field is emptied. */
    void submit() {
        ManualSeed.Outcome outcome = ManualSeed.type(text);
        if (outcome.done() && field != null) {
            field.setValue("");
        }
        text = outcome.done() ? "" : text;
        feedback = outcome;
    }

    void forget() {
        feedback = ManualSeed.forget();
    }

    /** The message of the last submit or forget, until the seed status changes. */
    Optional<ManualSeed.Outcome> feedback() {
        return Optional.ofNullable(feedback);
    }

    /** The colour of the last message: a refusal in red. */
    static int colour(ManualSeed.Outcome outcome) {
        return outcome.done() ? SeedStatusText.NEUTRAL_COLOUR : SeedStatusText.REJECTED_COLOUR;
    }

    /** Called when the seed status changed: the last message is out of date. */
    void statusChanged() {
        feedback = null;
    }
}
