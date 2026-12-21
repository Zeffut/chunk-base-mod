# Chunk Base Mod

Chunk Base Mod is an independent project, not affiliated with or endorsed by ChunkBase (chunkbase.com).

A client-side Minecraft Java mod (Fabric for Minecraft 26.3, 26.2 and 26.1.2; NeoForge for 26.3) that finds a world's seed while you play, shows an in-game map of the biomes and structures that seed generates, and exports points to map mods (Xaero's, JourneyMap…).

The current release is **0.1.0**: the seed map, seed sources (singleplayer, manual entry, and the built-in cracker) and waypoint export are usable. Open the seed map with the **Open Seed Map** key (default: the key left of `1`, `` ` `` on QWERTY / `²` on AZERTY).

## Install

Client only: put the jar in your `mods` folder, nothing on the server. Java 25.

- **Fabric**: `chunkbasemod-fabric-<minecraft>-0.1.0.jar` for your Minecraft version, with Fabric Loader 0.20+ and Fabric API. Mod Menu (optional) opens its settings.
- **NeoForge**: `chunkbasemod-neoforge-26.3-0.1.0.jar`, with NeoForge 26.3. The "Config" button of the mods list opens its settings.

| Minecraft | Fabric jar | Fabric API | NeoForge jar |
| --- | --- | --- | --- |
| 26.3 | `chunkbasemod-fabric-26.3-0.1.0.jar` | 0.168.0+26.3 | `chunkbasemod-neoforge-26.3-0.1.0.jar` (NeoForge 26.3) |
| 26.2 | `chunkbasemod-fabric-26.2-0.1.0.jar` | 0.161.0+26.2 | no |
| 26.1.2 | `chunkbasemod-fabric-26.1.2-0.1.0.jar` (not 26.1 or 26.1.1) | 0.155.3+26.1.2 | no |

The seed map uses the worldgen of the Minecraft version it runs in, so each jar shows what that version generates.

Works alongside performance mods such as ModernFix: the seed map computes the stronghold rings itself rather than
through the game's lazy structure setup, which ModernFix's stronghold cache breaks outside a server (through it, the
map showed no stronghold and used more and more memory, until the whole game lagged).

## Build

Java 25. One build targets one Minecraft version, picked with `-Pmc=<minecraft>` (26.3 by default); the versions of each
are in `versions/<minecraft>.properties`.

- `./gradlew build`: Minecraft 26.3, Fabric and NeoForge, with all tests; jars in `fabric/build/libs/` and `neoforge/build/libs/`.
- `./gradlew -Pmc=26.2 build` (or `-Pmc=26.1.2`): the Fabric jar of that version and its tests, in `fabric/build/mc/<minecraft>/libs/`.
- `./gradlew buildAllVersions`: every version in turn (`assembleAllVersions` for the jars alone), all jars copied to `build/allVersions/`.

## Controls

On joining a world, a line in the chat names the seed map key (once per world and game session; on a server whose
seed is unknown it also says how to get it). The "Join message in chat" setting turns it off.

On the seed map (the help also shows by itself the first time the map opens; **?** at the top or **H** shows it again):

| Control | Does |
| --- | --- |
| Drag, arrow keys, your movement keys (`W` `A` `S` `D` by default) | Move the map |
| Mouse wheel, `+` and `-` | Zoom in and out |
| Click | Mark a point: its coordinates, and where a Nether portal there leads; on a structure, select it (its name, place and distance in the status panel). A click on the marked point, or on its **×** in the status panel, clears it |
| Right-click | A menu: add a pin here, copy the coordinates, centre the map here, pin the structures of an area; on a structure, pin it or mark it completed; on a pin, edit (name, colour) or delete it |
| Drag, with **Pin an area** open | Draw the area whose structures are pinned (the map then moves with the keys and the wheel) |
| Shift + right-click on a structure | Mark it completed (or not) |
| Shift + click | Highlight the biome under the mouse (or stop) |
| **Me** button (bottom right), `C` | Centre the map on you, in your dimension |
| **?** button, `H` | Show or hide the controls help |
| Ctrl + Z | Undo the pin (or group of pins) just added or deleted (while its message shows at the bottom of the map) |
| Click on the seed line (top left) | Show or hide the status details (remembered) |
| Esc | Close the open menu or tool, clear the marked point, then close the map |
| The seed map key | Close the open menu or tool, then the map |

The keys act while no text field has the focus. A scale bar (a round number of blocks) sits left of the **Me** button.

The status panel at the top left holds one line: the seed and where it stands (coloured: confirmed, unconfirmed, rejected),
with the number of warnings, if any (such as a world not made with the default generation); the marked point or the
selected structure goes under it. A click on that line shows the details too (the full status, the structures being
computed, a closed tool's result), and the panel remembers it. The result of the open tool (Nearest, Biome, Measure) is
written just above its buttons, never under a panel.

Zoomed out, each kind of structure is drawn over the whole view or not at all: the rarest kinds stay longest, and the
Layers sidebar marks the kinds left out as hidden at this zoom. The tab and the dimension shown are underlined in yellow.

The map remembers your choices, after closing it and after restarting the game: the layers shown or hidden in the
sidebar (the same as the **Settings** tab's layers shown when the map opens), the sidebar folded or not, the zoom, and,
per dimension, the highlighted biomes and the kinds checked in **Nearest**. It always opens centred on you.

The **Settings** tab groups its settings under titles (world seed and cracker, map, layers by dimension, map mods, keys and
chat); **Done** at the bottom goes back to the map. In a singleplayer world the seed is known, so the cracker's
settings are greyed out.

## Commands

Client-side commands, never sent to the server. `/cbm` is a short alias of `/chunkbasemod`, with the same subcommands.
Every answer starts with `[Chunk Base Mod]`.

- `/chunkbasemod` alone, or `/chunkbasemod help`, lists the commands; a click on one types it in the chat.
- `/chunkbasemod map` opens the seed map.
- `/chunkbasemod seed set <seed>` sets the world seed: a number or a text (as when creating a world). On a server the seed is checked before it is trusted. `/chunkbasemod seed forget` forgets it.
- `/chunkbasemod status` tells where the world seed stands.
- `/chunkbasemod pins area <kind> <x1> <z1> <x2> <z2>` pins every structure of a kind (`ancient_city`, `village`…; Tab suggests the kinds of your dimension) between two corners, in your dimension, as one group of pins: for example `/cbm pins area ancient_city -2500 -2500 2500 2500`. It works like the map's **Pin an area** (below), in the background; the answer comes in the chat.
- `/chunkbasemod pins undo` puts back the pins last deleted with their waypoint in Xaero's or JourneyMap (see Map mods), with their waypoints.
- `/chunkbasemod crack ...` drives the built-in seed cracker (multiplayer). It is **off by default**: nothing is recorded or computed until you start it, from the seed map ("Start the seed cracker", then "Crack the seed") or with these commands:
  - `start` records the structures you meet (kept per server across reconnects); `stop` stops recording and any computation, keeping what was recorded. `resume` and `pause` are aliases of `start` and `stop`.
  - `compute` cracks the seed once one of its two methods is ready: the **structures method** (desert pyramids, jungle temples, swamp huts, igloos and shipwrecks: about five of them), or the **End pillars method** (the pillars of the End's central island, then a few structures of any kind); it never starts on its own. `cancel` stops a computation.
  - `status` shows the structures found and where each method stands, in % with what is left to find (hover a method for its technical details: bits, seed hash, pillar seed); `reset` forgets every structure recorded.
  - The "Seed cracker: collect automatically" setting (off by default) starts recording on every server without the button.
  - **Server reset to a new world.** Each recorded structure remembers the world it was seen in (the seed hash the server sent). When you join a server whose seed hash changed and whose remembered seed it rejects, the mod says the world changed and **sets aside** what it knew of the former one: its structures, the features you saw, its pins (their waypoints are removed from the map mods) and its seed. Nothing is deleted: **Undo** (in the chat, on the cracker, or `crack undo`) puts it all back. The cracker never mixes structures of two worlds. On servers that fake the seed hash (a new one at each connection, or found spoofed), nothing is ever set aside on that ground.
  - **Servers with several worlds** (Multiverse-Core on Paper names every world but the main one `minecraft:<world name>`): structures and biomes are recorded in any world generated like the Overworld (or the End), whatever its name. Each structure keeps the world it was seen in, so worlds with different seeds are not mixed.
  - **Servers that hide blocks.** AntiPie keeps the block entities of chests, spawners, vaults... from you until you see them (the blocks themselves are still sent); the cracker reads blocks only, so it recognises structures all the same, and its screen says that the server hides blocks. When a hidden block shows up later (a chunk sent again, or a block update from an anti-xray plugin), the structures of its chunk are looked for again, at most once every 5 seconds per chunk.
  - If a crack fails with "no world seed fits", the cracker offers **Keep only this world's structures** (`crack keep-this-world`, when the structures come from more than one world) and **Clear all** (`reset`).

Settings and per-world data live in `config/chunkbasemod/` (`chunkbasemod.properties`, `profiles/`). A `config/seedatlas/` folder left by the mod's former working name is moved there once.

## Map tools

The buttons at the bottom left of the seed map:

- **Go to**: type X and Z, then "Go" (or Enter) centres the map there.
- **Nearest**: check the kinds of structure to look for in a searchable list (type part of a name to filter it, accents and case do not matter; "All" and "None" act on the rows shown), then "Find" centres the map on the nearest structure of any checked kind, from you (or from the map centre when you are in another dimension), up to 10,000 blocks away. "Mark completed" then marks it visited, "Pin it" makes a pin on it.
- **Biome**: check any number of biomes in the same kind of list (with each biome's map colour): they keep their colour while the others are dimmed. "Find nearest" looks for the nearest place in one of them (up to 10,000 blocks, sampled every 16 blocks at the map's height, y 64) and centres the map on it; "Next" finds another patch further away (a patch is the area joined to the place found, followed up to 1,024 blocks around it); "Pin it" makes a pin there (named after the biome). **Shift + click** on the map adds or removes the biome under the mouse, panel open or not.
- **Pins**: the pins of the world (a group made by **Pin an area** is one row), newest first, each with its colour, its coordinates and its distance from you; type in a name to rename it, click its colour to change it, "Show" centres the map on it, "×" deletes it ("Undo" in the message at the bottom, or Ctrl + Z, puts it back).
- **Measure**: click two points for the distance between them.
- **Pin an area** (also in the right-click menu: "Pin structures in an area…"): pins every structure of the checked kinds in a rectangle, as one group of pins. The kinds shown on the map are checked when it opens (a searchable list with icons, "All" and "None"). **Drag on the map** to draw the area: its outline, its size and the count of what it holds follow the mouse, and the structures found are ringed; or type its corners (X1 Z1 X2 Z2, filled with the view), or take the **Whole view**. The button then says what it does, "Pin 12 Ancient cities"; a structure that already has a pin at its place is left out. At most 256 pins at once (past that, nothing is made: draw a smaller area) and 10,000 blocks per side. The pins are exported like any other; the message at the bottom offers **Undo** (Ctrl + Z). In **Pins**, the group is one row ("Ancient city ×12", its pin count, "Show"), whose "×" deletes all its pins, with Undo. Esc forgets the area, then closes the tool; "Cancel" closes it.

Esc empties a list's filter, then closes the open tool, then clears the marked point, then closes the map. The checked biomes and structures are kept per dimension until the game closes.

## Map mods

Pins are made on the seed map with a right-click ("Add a pin here…", or "Pin …" on a structure): a small window asks
for the name (the biome's or the structure's, ready to be replaced) and one of eight colours; Enter adds the pin, Esc
cancels. Pins are exported as waypoints, in their colour (Xaero's: its closest colour), to the map mods installed, if
any (each can be turned off in the Settings tab); the message at the bottom of the map, and the chat line, say which
map mods got it, or why none did. None is required, none is shipped with Chunk Base Mod.

Deleting a pin in Chunk Base Mod deletes its waypoints. The other way round, a waypoint of Chunk Base Mod that you
delete in Xaero's (its waypoint list or its World Map) or in JourneyMap (its waypoint list or its full-screen map)
deletes its pin, and its waypoints in the other map mods: a toast and a chat line say so, and the chat line's
**[Undo]** (`/cbm pins undo`) puts them back. Only a deletion you make counts: changing world, dimension or
sub-world, a map mod not ready yet, or its export turned off in the Settings tab never deletes a pin.

| Map mod | Tested versions | How |
| --- | --- | --- |
| JourneyMap | `26.3-6.0.11+fabric` (client API `26.3-2.0.0`, Minecraft 26.3), `26.2-6.0.11+fabric` (Minecraft 26.2) and `26.1.2-6.0.11+fabric` (Minecraft 26.1.2), both compiled against client API `26.2-2.0.0` (none is published for 26.1); on NeoForge compiled against `journeymap-api-neoforge 26.3-2.0.0`, not yet run with JourneyMap | Its official client API: one persistent waypoint per pin, in a "Chunk Base Mod" group, kept by JourneyMap per world. Pins made while JourneyMap was not mapping the world yet, or while its export was off, are exported as soon as it is back; a waypoint removed from JourneyMap is not made again. A waypoint you delete in a JourneyMap screen deletes its pin; one removed otherwise (another mod, a server allowing only its own waypoints) leaves the pin. |
| Xaero's Minimap (and the World Map, which shows its waypoints) | Minimap `fabric-26.3-26.6.2`, World Map `fabric-26.3-1.47.2` (Minecraft 26.3); on Minecraft 26.2 and 26.1.2 compiled against their `fabric-<minecraft>-26.6.2` Minimap, not yet run with Xaero's; on NeoForge compiled against `neoforge-26.3-26.6.2` (same classes), not yet run with Xaero's | Third-party waypoints of origin `chunkbasemod:pins`, given again each time a world is opened; the player's own waypoint sets are not touched. A waypoint deleted in Xaero's (it marks it deleted) deletes its pin. Xaero's has no public API: an update of it may break the export, which then turns itself off for the session (logged) while the game goes on. |

## Icon

The icon is pixel art drawn by `tools/icon/draw_icon.py` from plain shapes (no image model, no third-party art). Run `python tools/icon/draw_icon.py` (needs Pillow) to redraw `common/src/main/resources/assets/chunkbasemod/icon.png`.

## Development

The mod's code, and the script that draws its icon, were written with [Claude](https://www.anthropic.com/claude) (an AI assistant).

## Disclaimer

- Chunk Base Mod is an independent project, **not affiliated with, endorsed by, or connected to ChunkBase (chunkbase.com)** in any way. It does not use ChunkBase's logo, visuals or code.
- Cracking the seed of a multiplayer server may break that server's rules. Check them before using the mod; doing so is your own responsibility.

## License

MIT, see [LICENSE](LICENSE). The built-in seed cracker ports and adapts logic from [SeedcrackerX](https://github.com/19MisterX98/SeedcrackerX) (MIT) and ships [SeedFinding](https://github.com/SeedFinding) libraries (MIT); full attribution is in [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).
