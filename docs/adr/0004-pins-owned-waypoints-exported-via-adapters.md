# Les Pins nous appartiennent ; les Waypoints sont exportés par des adaptateurs optionnels

Chunk Base Mod garde sa propre liste de Pins par Seed Profile, et cette liste fait foi. L'export vers un Map Mod passe par une interface unique d'export de Waypoints, avec un adaptateur par Map Mod. Chaque adaptateur est compilé contre son Map Mod en `compileOnly` et ne se charge que si ce mod est présent. Sinon, rien ne casse.

L'ordre de priorité des adaptateurs :

1. **JourneyMap** : API client officielle v2 (`info.journeymap:journeymap-api-fabric`, sur maven.blamejared.com, `compileOnly`). JourneyMap trouve notre plugin par l'entrypoint `journeymap` du `fabric.mod.json` et lui donne son `IClientAPI`. Chaque Pin devient un Waypoint persistant du mod `chunkbasemod`, rangé dans un groupe « Chunk Base Mod ». Le handle est le guid du Waypoint. JourneyMap range ses Waypoints par monde, comme nos Seed Profiles, et les garde lui-même : le rattrapage (`Pins.reexport`, quand JourneyMap se met à cartographier un monde ou que l'export vers lui est rallumé) ne crée que les Waypoints des Pins sans handle, laisse tels quels ceux qui sont à jour, et ne recrée pas un Waypoint que le joueur a supprimé dans JourneyMap. Le mod JourneyMap lui-même ne sert qu'aux GameTests client.
2. **Xaero's Minimap / World Map** : pas d'API publique. On passe par le système « third-party waypoints » (26.2+), comme le support Waystones de Xaero lui-même, plutôt que par un set de waypoints dédié : les Waypoints restent hors des sets du joueur et disparaissent avec Chunk Base Mod. Xaero ne les garde qu'en mémoire, donc Chunk Base Mod les redonne (`Pins.reexport`) à chaque monde ouvert dans Xaero. Ces internes ARR sont instables : tout accès vit dans le seul paquet `compat.xaero`, et une erreur coupe l'adaptateur pour la session.
3. **VoxelMap-Updated**, puis **FTB Chunks**.

On ne redistribue aucune classe de ces mods.
