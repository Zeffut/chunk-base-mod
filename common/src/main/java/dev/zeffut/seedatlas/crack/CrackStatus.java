package dev.zeffut.seedatlas.crack;

import java.util.Map;

/**
 * What the player is shown of a {@link CrackSession}.
 *
 * @param perKind structure Observations recorded per Feature Kind
 * @param paused  the player paused the Crack
 */
public record CrackStatus(CrackProgress progress, Map<StructureObservation.Kind, Integer> perKind, boolean paused) {
}
