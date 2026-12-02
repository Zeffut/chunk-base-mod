# Seed Atlas

A client-side Minecraft Java mod (Fabric, Minecraft 26.3) that finds a world's seed while you play, shows an in-game map of the biomes and structures that seed generates, and exports points to map mods (Xaero's, JourneyMap…).

**Status:** early development, nothing usable yet.

## Map mods

Pins made on the seed map are exported as waypoints to the map mods installed, if any (each can be turned off in the
Settings tab). None is required, none is shipped with Seed Atlas.

| Map mod | Tested versions | How |
| --- | --- | --- |
| JourneyMap | `26.3-6.0.11+fabric` (client API `26.3-2.0.0`, Minecraft 26.3) | Its official client API: one persistent waypoint per pin, in a "Seed Atlas" group, kept by JourneyMap per world. Pins made while JourneyMap was not mapping the world yet, or while its export was off, are exported as soon as it is back; a waypoint deleted inside JourneyMap is not made again. |
| Xaero's Minimap (and the World Map, which shows its waypoints) | Minimap `fabric-26.3-26.6.2`, World Map `fabric-26.3-1.47.2` (Minecraft 26.3) | Third-party waypoints of origin `seedatlas:pins`, given again each time a world is opened; the player's own waypoint sets are not touched. Xaero's has no public API: an update of it may break the export, which then turns itself off for the session (logged) while the game goes on. |

## Disclaimer

- Seed Atlas is **not affiliated with, endorsed by, or connected to ChunkBase** in any way.
- Cracking the seed of a multiplayer server may break that server's rules. Check them before using the mod; doing so is your own responsibility.

## License

MIT, see [LICENSE](LICENSE). Third-party code is listed in [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).
