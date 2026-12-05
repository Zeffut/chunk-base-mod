package dev.zeffut.chunkbasemod.pin;

/** A change to the Pins of a played world, told to the listeners of {@link Pins#onChange}. */
public sealed interface PinChange {

    /** The Pin concerned (after the change for an edit). */
    Pin pin();

    /** Made, or restored after a delete (the same Pin again). */
    record Created(Pin pin) implements PinChange {
    }

    /** Renamed, recoloured, or both. */
    record Edited(Pin before, Pin pin) implements PinChange {
    }

    record Deleted(Pin pin) implements PinChange {
    }
}
