# Recherche — crack de seed et cartes de seed (2026-12-02)

Synthèse de sources primaires. « Non vérifié » = à confirmer dans le code avant d'en dépendre.

## Version de Minecraft

- Dernière release : **26.3** (2026-09-15). 26.4-pre-3 sorti le 2026-12-01.
- Depuis 26.1, le jeu est livré **non obfusqué** (plus de mappings ; Fabric Loom n'a plus de remapping).
- Java requis : **25**.

## ChunkBase Seed Map (référence fonctionnelle)

- Entrées : seed, version, dimension (Overworld / Nether / End).
- Couches activables :
  - spawn, slime chunks
  - structures : village, ancient city, dungeon, stronghold, mansion, monument, outpost, mineshaft, ruined portal, jungle temple, desert temple, witch hut, buried treasure, shipwreck, igloo, ocean ruins, fossil, desert well, trail ruins, trial chamber, camp
  - géologie : caves, ravines, lava pools, geodes, ore veins
  - Nether / End : fortress, bastion, end city…
- Vues : biomes, élévation, climat, cavernes (Nether). Hauteur de biome réglable (surface, souterrain, Y choisi).
- UX : coordonnées + Go, zoom molette, recherche de structures, marqueurs, mesure de distance, case « complété » par structure, favoris, partage.

## Crack de seed

- **SeedcrackerX** (github.com/19MisterX98/SeedcrackerX) :
  - Licence MIT, Fabric, maintenu : 2.16.1 cible 26.2, 2.16.2-pre cible 26.3.
  - Sur 1.18+ : positions de structures (igloo, desert pyramid, jungle temple, swamp hut, shipwreck, outpost, monument) → 48 bits de la **structure seed** (calcul de 1 à 5 min) → 16 bits hauts par force brute validée par la **hashed seed**.
  - Désactiver les finders emerald, gateway, biome, desert well et warped fungus sur 1.18+ : ils produisent des données fausses.
  - End : 5 end cities ou plus, puis les piliers. Nether : non supporté.
  - **API** : artefact JitPack `seedcrackerx-api`. Un mod tiers implémente `SeedCrackerAPI.pushWorldSeed(long)` via l'entrypoint `seedcrackerx` et reçoit la seed crackée.
  - Option opt-in d'upload des seeds vers une base publique (point de vie privée).
  - Seuls GitHub et CurseForge « SeedCracker_X » sont officiels ; des copies malveillantes circulent.
- Bibliothèques SeedFinding (MIT) : arrêtées à 1.21.3, inutilisables telles quelles pour 26.x. LattiCG (MIT) : réduction de réseau pour `java.util.Random`.
- **Hashed seed** :
  - Le paquet Login (play) et le paquet Respawn contiennent les 8 premiers octets du SHA-256 de la seed (`BiomeManager.obfuscateSeed`).
  - Cette valeur valide les candidats de façon quasi unique.
  - L'ordre des octets reste à vérifier dans le code décompilé.
- **Contre-mesures serveur** (AntiSeedCracker, SeedVeil, SeedShield, SecureSeed) :
  - hashed seed falsifiée par joueur
  - salts de structures aléatoires
  - piliers de l'End randomisés
  - faux `/locate` et faux yeux de l'Ender

  ⇒ ne jamais faire confiance à la hashed seed seule ; recouper avec les biomes et structures observés.

## Calcul des biomes et structures

- Option vanilla : `RandomState`, `MultiNoiseBiomeSource` et `StructurePlacement` côté client.
  - Exact pour la version jouée, sans souci de licence.
  - Coûteux en CPU (bruit à chaque échantillon) ; les datapacks du serveur sont inconnus.
- **cubiomes** (C, MIT) : upstream arrêté en 2024. Fork maintenu xpple/cubiomes (26.3+, licence non vérifiée).
- **SeedMapper** (xpple, LGPL-3.0, Fabric 1.16.5 → 26.3) :
  - Carte de seed in-game via cubiomes et des bindings Panama FFM avec natifs embarqués.
  - Ne cracke pas la seed : renvoie vers SeedcrackerX.
  - C'est le concurrent le plus proche, mais sans crack automatique ni export de waypoints.

## Plateforme

- Fabric : Loader 0.20.1, Fabric API `0.168.0+26.3`, Loom 1.19.x (plugin `net.fabricmc.fabric-loom`, `implementation` simple), Gradle 9.8.2.
- NeoForge : 26.3.0.119, ModDevGradle 2.0.149.
- MultiLoader-Template (jaredlll08) : branche `26.3`, à jour.
- Stonecutter 0.10 : pour plus tard, si plusieurs versions de Minecraft sont ciblées.

## Mods de cartes — ajout de waypoints par un mod tiers

| Mod | API | Licence / dépendance |
|---|---|---|
| JourneyMap 6.0.x | **API officielle v2** : `WaypointFactory`, `IClientAPI.addWaypoint`, `@JourneyMapPlugin` ; maven.blamejared.com `info.journeymap:journeymap-api-*:26.3-2.0.0` | compileOnly, ne pas redistribuer |
| Xaero's Minimap / World Map | Pas d'API publique. « Third-party waypoints » depuis 26.2.0 (`getThirdPartyWaypointManager`), ou set de waypoints dédié (voir XaeroPlus `WaypointAPI`). Repli : chaîne de chat `xaero-waypoint:` (format non vérifié) | ARR, compileOnly, internes instables |
| VoxelMap-Updated | `WaypointManager.addWaypoint` public, pas d'API officielle | ARR, compileOnly ou réflexion |
| FTB Chunks | package API client `WaypointManager` (noms de méthodes non vérifiés) ; 26.1.2 seulement | ARR |

## Interface

- Vanilla `Screen` / `GuiGraphics` pour la carte.
- YACL 3.9.7+26.3 (LGPL) en option pour l'écran de réglages.
- Mod Menu 21.0.2 (Fabric).
- owo-lib n'a pas encore de build 26.3.
