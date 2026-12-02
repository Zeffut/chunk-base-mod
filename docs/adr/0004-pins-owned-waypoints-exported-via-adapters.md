# Les Pins nous appartiennent ; les Waypoints sont exportés par des adaptateurs optionnels

Seed Atlas garde sa propre liste de Pins par Seed Profile, et cette liste fait foi. L'export vers un Map Mod passe par une interface unique d'export de Waypoints, avec un adaptateur par Map Mod. Chaque adaptateur est compilé contre son Map Mod en `compileOnly` et ne se charge que si ce mod est présent. Sinon, rien ne casse.

L'ordre de priorité des adaptateurs :

1. **JourneyMap** : API officielle.
2. **Xaero's Minimap / World Map** : pas d'API publique. On passe par le système « third-party waypoints » (26.2+) ou par un set de waypoints dédié. Ces internes ARR sont instables, donc l'adaptateur est isolé et tolérant aux erreurs.
3. **VoxelMap-Updated**, puis **FTB Chunks**.

On ne redistribue aucune classe de ces mods.
