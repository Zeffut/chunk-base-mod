package dev.zeffut.seedatlas;

import java.nio.file.Path;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;
import java.util.function.UnaryOperator;

/**
 * The player's {@link Settings}, read and changed in one place: the commands now, the settings panel of the Seed Map
 * screen later (ticket 14). Every change is saved to the plain file at once and announced to the listeners (the
 * game applies it, e.g. stops the Crack when it is disabled). No GUI library involved.
 */
public final class SettingsStore {

    private final Path file;
    private final List<Consumer<Settings>> listeners = new CopyOnWriteArrayList<>();
    private volatile Settings settings;

    /** Loads {@code file}, writing it with the defaults if it is missing. */
    public SettingsStore(Path file) {
        this.file = file;
        this.settings = Settings.load(file);
    }

    /** The current settings (never blocks). */
    public Settings get() {
        return settings;
    }

    /** Changes the settings, e.g. {@code update(s -> s.withCrackEnabled(false))}: saved, then announced if changed. */
    public void update(UnaryOperator<Settings> change) {
        Settings changed;
        synchronized (this) {
            changed = Objects.requireNonNull(change.apply(settings));
            if (changed.equals(settings)) {
                return;
            }
            settings = changed;
            changed.save(file);
        }
        listeners.forEach(listener -> listener.accept(changed));
    }

    /** Called with the new settings after each change. */
    public void onChange(Consumer<Settings> listener) {
        listeners.add(listener);
    }
}
