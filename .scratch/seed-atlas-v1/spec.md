# Spec — Chunk Base Mod v1

**Status:** ready-for-agent

## Problem Statement

En survie, le joueur qui veut trouver une structure ou un biome précis (ancient city, trial chamber, mushroom island…) doit soit explorer longtemps au hasard, soit sortir du jeu : récupérer la seed (impossible directement en multijoueur), la coller sur ChunkBase dans un navigateur, puis recopier les coordonnées à la main dans son mod de cartes. C'est lent, ça casse l'immersion, et en multijoueur il faut en plus installer et piloter un outil de crack séparé.

## Solution

Chunk Base Mod est un mod client qui :

1. **Connaît la World Seed du monde joué**, sans effort :
   - lue directement en solo ;
   - sur un serveur, trouvée par le Crack intégré (logique de SeedcrackerX) en explorant, ou saisie à la main ;
   - toujours vérifiée, puis mémorisée dans un Seed Profile pour les sessions suivantes.
2. **Ouvre une Seed Map en jeu** avec **une seule touche**, qui donne aussi accès à tous les réglages, dans l'esprit d'une carte de type Xaero's World Map :
   - biomes et Features de la dimension courante calculés depuis la seed ;
   - Layers activables, recherche de la Feature la plus proche, position du joueur, navigation par coordonnées.
3. **Transforme un clic en Waypoint** : le joueur pose un Pin sur la carte, souvent sur une Feature, et Chunk Base Mod l'exporte dans les Map Mods installés (JourneyMap, Xaero's…).

## User Stories

### Seed

1. As a solo player, I want the mod to know my world's seed instantly, so that I can open the map without any setup.
2. As a multiplayer player, I want to start the built-in seed cracker from the Seed Map, have it record the structures I walk past, and crack the seed when I press "Crack the seed", so that I don't have to install or drive a separate tool. The Crack is off by default and never computes on its own (ticket 25); a setting starts the recording automatically on every server.
3. As a multiplayer player, I want to type a known seed with a command or in the map screen, so that I can use a seed shared by the server or friends.
4. As a multiplayer player, I want the mod to remember each server's seed, so that I only crack or type it once.
5. As a player, I want a seed to be checked against the world before it is trusted, so that I'm never shown a wrong map presented as right.
6. As a player on a server with anti-seedcrack protection, I want a clear "unconfirmed seed" warning, so that I know the map may be wrong.
7. As a player, I want to see the current seed status (unknown, cracking, candidate, confirmed, and its source) in the map screen, so that I understand what the map is based on (ticket 35: one line, the seed and its status in colour with the number of warnings; a click unfolds the details and the panel remembers it; a tool's result is written beside the tool, never under a panel).
8. As a player, I want to forget or replace a server's stored seed, so that I can recover from a server reset (forgetting asks a second click, ticket 34).
9. As a player, I want per-dimension handling (Overworld, Nether, End share the World Seed), so that the map works in every dimension once the seed is known.
10. As a player who cares about privacy, I want no seed ever sent to any online service by this mod, so that server seeds stay private.
11. As a player, I want the crack to work without visiting the End (desert/jungle pyramids, swamp huts, igloos, shipwrecks), and faster if I have seen the End pillars, so that it fits normal early-game play.
12. As a player, I want a live checklist of what each crack path still needs (lifting structures and bits out of 40, about how many more, filters apart, Hashed Seed received; End pillars and 32 bits of any structures), what to look for next, and while it computes a progress bar with the time elapsed and left, so that I know where to explore and how long to wait.
12b. As a player, I want the recorded structures kept between sessions on the same server, so that a crack can span several play sessions.
12c. As a player, I want to start, stop, compute, cancel or reset the crack (Seed Map buttons, or `/chunkbasemod crack start|stop|compute|cancel|reset`; `pause`/`resume` are aliases of `stop`/`start`), stopping keeping what was recorded, so that I stay in control on servers where it may be unwelcome.

### Seed Map

13. As a player, I want exactly one key for the whole mod, opening the Seed Map interface, with a default that almost no mod or player uses (the key left of `1`: `²` on AZERTY, `` ` `` on QWERTY), so that it never clashes with my other mods.
13b. As a new player, I want a line in chat on joining a world that names the Seed Map key (and, on a server whose seed is unknown, how to get it), once per world and game session and that I can turn off, so that I discover the mod without reading its page (ticket 32).
13c. As a new player, I want the map's gestures and keys listed in a help shown by itself the first time I open the map, and again with a "?" button or the H key, so that I learn them without hovering every widget (ticket 32).
14. As a player, I want the map to center on my position and show my heading, so that I can orient myself.
14b. As a player who moved the map away, I want a "Me" button (and the C key) that centres it back on me, in my dimension, so that I never get lost (ticket 32).
15. As a player, I want to pan by dragging and zoom with the wheel, so that I can explore far areas.
15b. As a player, I want to pan with the arrow keys or my movement keys and zoom with + and -, and a scale bar of a round number of blocks, so that I can use the map from the keyboard and judge distances (ticket 32).
16. As a player, I want biomes drawn with in-game-like colors and a hover tooltip naming the biome and its coordinates, so that I can read the map.
17. As a player, I want to toggle each Layer (biomes, each Feature Kind, slime chunks, world spawn) from a sidebar, so that I only see what I care about.
18. As a player, I want select-all / deselect-all for Feature Kinds, so that toggling is quick.
19. As a player, I want icons for each Feature Kind at their predicted positions, so that I can spot structures at a glance (ticket 35: zoomed out, a kind is drawn over the whole view or not at all, the rarest kinds first, never in a disc around the centre).
20. As a player, I want Overworld structures: village, pillager outpost, desert pyramid, jungle temple, swamp hut, igloo, shipwreck, ocean ruin, buried treasure, ocean monument, woodland mansion, ruined portal, mineshaft, ancient city, trail ruins, trial chamber, stronghold, so that the map covers what I hunt.
21. As a player, I want Nether Features (fortress, bastion remnant, ruined portal) and End Features (end city, end gateway when computable), so that the other dimensions are useful.
22. As a player, I want slime chunks and the world spawn shown, so that I can plan farms.
23. As a player, I want the map to show only structures that would really generate (biome viability checked), so that I don't travel to nothing.
24. As a player, I want to type X/Z coordinates and jump there, so that I can inspect a precise spot.
25. As a player, I want to search the nearest structure of one or several Feature Kinds, checked in a list I can filter by typing, from my position, so that I find the closest one instantly (ticket 30).
26. As a player, I want a searchable "highlight biomes" checklist that keeps any number of biomes in colour and dims the others, so that I can find rare biomes (ticket 30).
26b. As a player, I want to find the nearest place in one of the highlighted biomes, then the next patch further away, and pin it, so that I can travel to a rare biome without scanning the map by eye (ticket 30).
26c. As a player, I want Shift + click on the map to add or remove the biome under the mouse from the highlight, so that I can pick biomes straight from the map (ticket 30).
27. As a player, I want to mark a Feature as Completed and optionally hide Completed ones, so that I track progress.
28. As a player, I want Features I have actually seen in game marked as Observed, so that I trust the prediction.
29. As a player, I want the map to stay smooth while it computes (progressive tile loading), so that the game doesn't freeze.
30. As a player, I want a measure-distance tool between two points, so that I can plan trips.
31. As a player, I want the map to work only for the dimension I'm in by default but let me switch dimension, so that I can plan Nether travel.
32. As a player, I want Nether↔Overworld coordinate conversion shown for a point, so that I can plan portals (ticket 35: the marked point is cleared by Esc, a click on it or its × in the status panel).

### Pins & Waypoints

33. As a player, I want to right-click a Feature or any point to create a Pin, so that I can remember a destination (ticket 34: a menu — add a Pin here, copy the coordinates, centre here; on a Feature pin it or mark it Completed; on a Pin edit or delete it — and a window naming the Pin, pre-filled with the Feature's or biome's name, with its colour; an added or deleted Pin can be undone).
34. As a player, I want Pins listed per Seed Profile with name, color, and dimension, so that I can manage them (ticket 34: eight colours to choose from, shown on the map, in the Pins panel with coordinates and distance, and given to the Map Mods).
35. As a player with JourneyMap, I want each Pin exported as a JourneyMap waypoint, so that my usual map guides me.
36. As a player with Xaero's Minimap/World Map, I want each Pin exported as a Xaero waypoint, so that my usual map guides me.
37. As a player with VoxelMap or FTB Chunks (later), I want the same, so that the mod fits my modpack.
38. As a player without any Map Mod, I want Pins still visible on the Seed Map and announced in chat with coordinates, so that the mod is useful standalone.
39. As a player, I want to choose which installed Map Mods receive Pins (all by default), so that I avoid duplicates.
40. As a player, I want deleting a Pin to delete the exported Waypoints it created, so that my Map Mods stay clean.
41. As a player, I want the mod to keep working if a Map Mod update breaks its integration (export silently disabled with a log line), so that a Map Mod update never crashes my game.

### Settings

42. As a player, I want every setting (automatic collection of the Crack, default Layers, colors palette, Map Mods receiving Pins, hide Completed…) inside the Seed Map interface itself, so that one key gives me everything; Mod Menu, if installed, only opens that same interface (ticket 35: titled sections, Layers grouped by dimension, a Done button back to the map, the cracker's settings greyed in singleplayer; the current tab is highlighted, not greyed).
43. As a player, I want settings stored in a plain config file, so that I can edit them without a GUI library; the map's own choices (Layers shown from the sidebar, folded sidebar, zoom, highlighted biomes and Nearest kinds per dimension) are kept there too, so that closing the map or the game loses nothing (ticket 36).

## Implementation Decisions

- **Platform** (ADR-0001) :
  - Minecraft 26.3, Java 25, layout MultiLoader : `common` et `fabric` d'abord, NeoForge plus tard.
  - Mod id `chunkbasemod`, package `dev.zeffut.chunkbasemod`, licence MIT (ADR-0005).
- **Modules dans `common`** :
  - **Seed Resolution** (module profond). En entrée : les événements des Seed Sources (seed solo, seed poussée par un mod tiers, seed manuelle, Hashed Seed reçue, Observations). En sortie : un état de seed par monde joué (`Unknown`, `Candidate`, `Confirmed` ou `Rejected`, plus la source).
    - Il vérifie un Seed Candidate contre la Hashed Seed et contre les biomes observés.
    - Le calcul de la Hashed Seed suit la formule vanilla ; l'ordre des octets est vérifié contre le code du jeu.
  - **Seed Profiles** :
    - persistance par monde joué, avec pour clé l'adresse du serveur, ou le nom de la sauvegarde en solo ;
    - un fichier JSON dans le dossier de config du jeu ;
    - contenu : World Seed, Seed Source, état, Pins, Features Completed.
  - **World Model** (module profond, ADR-0002). Il enveloppe la génération vanilla pour une World Seed et une dimension et expose une petite interface :
    - le biome en (x, z) à une hauteur donnée ;
    - les Features d'une Feature Kind dans une région ;
    - la Feature la plus proche d'un point pour une Feature Kind ;
    - les slime chunks d'une région ;
    - le world spawn.

    Il vérifie la viabilité de chaque structure par son biome. Les strongholds passent par la logique d'anneaux vanilla. Le World Model est sans état vis-à-vis de l'interface et sûr entre threads.
  - **Tile Cache** : la carte est découpée en tuiles par niveau de zoom, calculées sur un pool de threads de fond, avec un cache LRU borné. Les tuiles rendues deviennent des textures dynamiques.
  - **Pins** : CRUD par Seed Profile (nom et couleur modifiables, un Pin supprimé peut être remis à sa place), et émission d'événements (créé ou remis, modifié, supprimé) vers l'export, qui dit à quels Map Mods un Pin est parti ou pourquoi aucun.
  - **Waypoint Export** : une interface d'export et un registre d'adaptateurs.
    - Chaque adaptateur déclare s'il est disponible (Map Mod présent et compatible).
    - Les erreurs d'un adaptateur sont isolées : log et désactivation, jamais de crash.
    - Chaque adaptateur garde la correspondance entre un Pin et le Waypoint créé.
- **Modules dans `fabric`** :
  - hooks : keybind, tick client, connexion et déconnexion, lecture de la Hashed Seed dans les paquets Login et Respawn, serveur intégré ;
  - relevé des structures dans les chunks reçus (finders portés de SeedcrackerX), qui produit des Observations pour le Crack ;
  - adaptateurs JourneyMap et Xaero's (en `compileOnly`) ;
  - intégration Mod Menu optionnelle : son bouton ouvre la même interface, onglet Réglages.
- **Interface** :
  - écran vanilla `Screen` ;
  - zone de carte pannable et zoomable, barre latérale de Layers, barre d'outils (coordonnées, recherche, mesure, sélecteur de dimension) ;
  - panneau de statut de la seed ;
  - liste des Pins ;
  - **une seule keybind** pour tout le mod (défaut : `InputConstants.KEY_GRAVE`, la touche à gauche du 1). Les réglages sont un panneau ou un onglet **dans** la Seed Map, fait maison, sans YACL ni Cloth Config. La keybind elle-même se change dans les contrôles vanilla, et le panneau Réglages y renvoie.
- **Commandes client** : `/chunkbasemod` ou `/chunkbasemod help` (liste des commandes, cliquables, ticket 32), `/chunkbasemod map`, `/chunkbasemod seed set <seed>` (`seed <nombre>` reste accepté mais n'est plus affiché), `/chunkbasemod seed forget`, `/chunkbasemod status` (alias court `/cbm`, ticket 24). Chaque réponse commence par « [Chunk Base Mod] ».
- **Observations en v1** :
  - la Hashed Seed ;
  - les biomes échantillonnés autour du joueur, à partir des chunks chargés côté client ;
  - les structures relevées pour le Crack intégré.
- **Crack intégré** (ADR-0006) : un module `common` porté de SeedcrackerX. Il prend en entrée les Observations de structures et la Hashed Seed, et renvoie des Seed Candidates avec la progression en bits. Le calcul se fait sur un pool de fond et alimente Seed Resolution par le port générique des Seed Sources. Éteint par défaut : le joueur lance le relevé (bouton de la Seed Map ou `/chunkbasemod crack start`), puis le calcul (« Crack the seed » ou `crack compute`) une fois qu'une voie a ce qu'il lui faut (ticket 25). Commandes `/chunkbasemod crack status|start|stop|compute|cancel|reset` (`pause`/`resume` en alias).
- **Confidentialité** : aucune requête réseau sortante.

## Testing Decisions

- **Ce qu'est un bon test ici** :
  - il passe par l'interface publique d'un module profond (Seed Resolution, World Model, Pins et Waypoint Export) et vérifie un comportement observable ;
  - pas de mock des internes de la génération.
- **Seed Resolution** : tests unitaires JUnit dans `common`.
  - Scénarios : une seed solo est confirmée immédiatement ; une seed poussée qui correspond à la Hashed Seed est confirmée ; une Hashed Seed qui ne correspond pas donne `Rejected` ; une Hashed Seed falsifiée mais des biomes cohérents donne `Candidate` avec avertissement.
  - Les valeurs de Hashed Seed de référence sont calculées par la fonction vanilla elle-même.
- **World Model** : tests à réponse connue.
  - Pour quelques seeds fixes, comparer les prédictions (biomes en des points, positions de villages, strongholds, ancient cities, spawn, slime chunks) à une **génération réelle** faite par le serveur vanilla dans un test d'intégration (Fabric GameTest ou serveur headless), plutôt qu'à des valeurs copiées d'un site tiers.
  - C'est le test-seam le plus important du projet.
- **Pins et Waypoint Export** : tests unitaires avec un adaptateur factice : création, suppression et propagation, isolation d'un adaptateur qui lève une exception.
- **Adaptateurs réels et interface** : vérification manuelle en client de dev, avec la checklist du ticket.
- **Prior art** : aucune (dépôt neuf). Le ticket de scaffold met en place JUnit 5 dans `common` et une première GameTest.

## Out of Scope

- Bedrock Edition, versions antérieures à 26.3, multi-version (Stonecutter) en v1.
- Crack du Nether ; finders décorateurs (dungeons…) pour les serveurs qui masquent la Hashed Seed (ticket optionnel 19).
- Vues élévation, climat et cavernes ; minerais, ore veins, géodes, caves et ravines ; loot des coffres.
- Serveurs à worldgen moddée ou à datapacks : non supportés, seulement détectés et signalés si possible.
- Rendu des Pins dans le monde 3D (faisceau, HUD) : on délègue aux Map Mods.
- Partage de seeds ou de Pins entre joueurs, toute fonction en ligne.
- Port NeoForge (layout prêt, ticket ultérieur).

## Further Notes

- **Éthique et règles des serveurs** : cracker la seed d'un serveur peut être contraire à son règlement. Le mod ne cache rien ; c'est un outil client dont l'usage relève de la responsabilité du joueur, et le README le dit.
- **Performance** : c'est le risque principal (ADR-0002). Le ticket 02 est un prototype de mesure qui conditionne le reste du World Model.
- La recherche de référence est dans `docs/research/2026-12-02-seedcracking-and-seed-maps.md`.
