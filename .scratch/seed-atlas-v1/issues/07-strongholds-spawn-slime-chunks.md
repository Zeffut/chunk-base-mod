# 07: Strongholds, world spawn et slime chunks

**What to build:**
- Trois Layers supplémentaires sur la Seed Map :
  - les strongholds, placés par anneaux comme en vanilla ;
  - le world spawn ;
  - les slime chunks, en surbrillance de chunks visible aux zooms proches.

**Blocked by:** 06

**Status:** ready-for-agent

- [x] Tests à réponse connue : positions des strongholds du premier anneau, spawn, slime chunks d'une zone, comparés à la génération réelle et à la règle vanilla
- [ ] Vérification manuelle en jeu

## Comments

**Livré (branche `ticket-07-strongholds-spawn-slime`) :**
- Strongholds : `FeatureKind.STRONGHOLD` (structure set `strongholds`) et `Layer.STRONGHOLD`. `WorldModel.strongholdChunks()` rend les 128 chunks dans l'ordre des anneaux, via `ChunkGeneratorStructureState#getRingPositionsFor` (comme `/locate` et STRUCTURE_STARTS), calculés une fois par World Model sous verrou (l'état du jeu n'est pas thread-safe). Les régions passent ensuite par l'estimation puis la vérification `Structure#generate` comme les autres kinds. `SeedMap` lance le calcul des anneaux au premier besoin et laisse les régions de strongholds « en attente » jusque-là, pour ne pas bloquer les workers (sans ça, premières icônes à 1 s au lieu de 0,55 s). Visibles jusqu'à 32 blocs/pixel comme les autres Features (`typicalSpacing` 1 536).
- World spawn : `WorldModel.worldSpawn()` → `WorldSpawn(chunkX, chunkZ)`, l'origine du générateur (`ChunkGenerator#getOrigin`, recherche dans le bruit climatique) que `MinecraftServer#setInitialSpawn` utilise ; déjà calculée par `createState`, donc instantané. `SeedMap.worldSpawn()` la sert dès que le modèle est prêt. Icône au coin nord-ouest du chunk (là où la recherche du bloc par le serveur commence), à tout zoom ; survol : nom, coordonnées, « chunk d'apparition X, Z : le bloc exact dépend du terrain ».
- Slime chunks : `SlimeChunks.isSlimeChunk(seed, cx, cz)` appelle `WorldgenRandom.seedSlimeChunk(cx, cz, seed, 987234911L).nextInt(10) == 0` (vérifié dans `Slime#checkSlimeSpawnRules` de 26.3), `SlimeChunks.inRegion` en bit set par `FeatureRegion` ; `SeedMap.slimeChunks(régions)` → `SlimeChunkView(regions, waiting)`, calculé sur le pool des tuiles, file abandonnée pour les régions plus demandées, jamais sur le thread de rendu. Dessinés en vert translucide (bord marqué dès 8 px par chunk) à 4 blocs/pixel ou plus près ; au-delà, la ligne de la barre est grisée et le panneau dit « Zoomez pour voir les chunks à slimes ». Survol : « Chunk à slimes X, Z ».
- Layers et défauts (`layer.<id>.default`, rangées de Réglages automatiques) : ordre Biomes, Chunks à slimes, Point d'apparition, Forts, puis les structures. Affichés par défaut : world spawn et strongholds (repères que tout le monde cherche). Masqué par défaut : slime chunks (teinte sur les biomes, utile surtout pour une ferme ; un clic dans la barre).
- Tout / Aucun agissent désormais sur tous les Layers sauf les biomes (slime chunks et spawn compris), infobulles mises à jour.
- Icônes 16 × 16 dessinées pour Seed Atlas : `stronghold.png` (œil), `world_spawn.png` (étoile), `slime_chunks.png` (cube de slime, pour la barre). Traductions en_us et fr_fr (« Forts », « Point d'apparition », « Chunks à slimes »).

**Vérifié :**
- `StrongholdsKnownAnswerGameTest` (serveur, dans `./gradlew build`) : seeds 8675309 et −4530634556500121041, les 128 positions du World Model (registres côté client) égales à `getRingPositionsFor` du serveur (preset normal, registres du serveur), dans l'ordre ; pour les 3 du premier anneau et les 3 premières du second, l'étape STRUCTURE_STARTS du serveur sur ProtoChunk démarre bien un stronghold, et notre vérification aussi. Premier anneau : 8675309 → chunks (2, −144), (86, 53), (−142, 70) ; l'autre seed → (61, −82), (41, 124), (−149, −28). Anneaux calculés en 84 à 87 ms.
- `FeaturesKnownAnswerGameTest` couvre aussi les strongholds de la zone 4 096² (1 et 2 starts) : 502 et 414 starts, 0 manquant, 0 en trop.
- `WorldSpawnKnownAnswerGameTest` : pour 6 seeds, notre chunk égal à `getOrigin` du serveur (1 à 2 ms).
- `StrongholdsSpawnSlimeClientGameTest` (client) : deux mondes neufs en preset normal (8675309, −4530634556500121041) ; le spawn réel du serveur intégré (16, 64, 80 et −16, 110, −16) est dans notre chunk, et ici exactement au coin affiché (0 bloc d'écart). Dans le premier : spawn et forts affichés par défaut, slime chunks non ; clic sur « Chunks à slimes » dans la barre → 4 régions, 434 slime chunks conformes à la règle, 11 % de la carte teintée ; dézoom → plus de slime chunks, forts du premier anneau à l'écran, tous vérifiés. Captures : `fabric/build/run/clientGameTest/screenshots/0006_seed_map_slime_chunks.png` et `0007_seed_map_strongholds.png`.
- JUnit : `SlimeChunksTest` (règle contre la fonction du jeu et la formule publiée avec `java.util.Random`, 480 000 chunks sur 4 seeds, coordonnées lointaines comprises ; contenu d'une région), `SeedMapSlimeChunksTest` (régions demandées seulement, calculées en fond), `SeedMapTest` (spawn servi une fois le modèle prêt), `SettingsTest` (défauts des nouveaux Layers dans le fichier).
- `./gradlew build` et `./gradlew :fabric:runClientGameTest` verts. Temps à l'ouverture en jeu : premières icônes 0,55 s, tout vérifié 0,75 s (vue 427 × 240 px). `FeatureViewTimingGameTest` : « premières icônes » (toutes les estimations) passe d'environ 10 ms à 100 ms à cause du calcul unique des anneaux ; les autres kinds s'affichent sans l'attendre.

**Limites :**
- Le bloc exact du spawn demande le terrain généré (heightmaps, feuillage) : la carte montre le coin nord-ouest du chunk choisi. Si aucun bloc de ce chunk ne convient (chunk tout en eau…), le serveur prend un chunk voisin en spirale (jusqu'à 5 chunks) ; non reproduit. Les joueurs apparaissent ensuite au hasard dans le rayon de spawn autour de ce point.
- Strongholds invisibles au-delà de 32 blocs/pixel, comme les autres Features : les anneaux extérieurs (jusqu'à environ 24 000 blocs) demandent de déplacer la carte.

**Reste manuel :**
- Vérification en jeu (aller à un fort prédit, comparer le spawn et un slime chunk avec F3) : pas faite, critère non coché ; les GameTests couvrent les mêmes comparaisons contre le serveur.
