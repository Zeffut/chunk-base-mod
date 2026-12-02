package dev.zeffut.chunkbasemod.pin;

/** A change to the Pins of a played world, told to the listeners of {@link Pins#onChange}. */
public sealed interface PinChange {

    /** The Pin concerned (after the change for a rename). */
    Pin pin();

    record Created(Pin pin) implements PinChange {
    }

    record Renamed(Pin before, Pin pin) implements PinChange {
    }

    record Deleted(Pin pin) implements PinChange {
    }
}
