# La Seed Map réutilise la génération vanilla côté client

Pour calculer les biomes et les Features, on instancie dans le client les classes de génération du jeu (`RandomState`, `MultiNoiseBiomeSource`, `StructurePlacement` et les règles de viabilité des structures) avec la World Seed, sans générer de chunks. On n'utilise ni cubiomes ni une réimplémentation. Ce choix est exact par construction pour la version jouée, sans code natif ni problème de licence, et il suit automatiquement les mises à jour de Minecraft puisque le jeu n'est plus obfusqué.

Le prix est le CPU : l'échantillonnage se fait en basse résolution (1 échantillon par 4 à 16 blocs selon le zoom), hors du thread de rendu, et le résultat est mis en cache par tuiles. Un prototype mesure ce coût avant tout le reste. S'il est rédhibitoire, l'alternative de repli est le fork xpple/cubiomes via FFM, comme le fait SeedMapper.

La carte suppose la génération vanilla : un serveur à datapacks de worldgen ou à salts modifiés produira une carte fausse, et on le signale plutôt que de le masquer (voir ADR-0003).

## Prototype results (2026-12)

Prototype (ticket 02) : `fabric/src/gametest/java/.../prototype/WorldgenPrototypeGameTest.java`, source set gametest uniquement, jamais dans le jar du mod. Mesures : `CHUNKBASEMOD_BENCH=1 ./gradlew :fabric:runGameTest`, lignes `[ChunkBaseModProto]` dans `fabric/build/run/gameTest/logs/latest.log`. Machine : AMD Ryzen 7 9800X3D (8 cœurs / 16 threads), Windows 11, JDK 25.0.4. Un seul thread (le thread serveur), warm-up puis médiane / p95.

| Mesure | Médiane | p95 |
|---|---|---|
| Registres worldgen depuis le data pack vanilla du jar (une fois par session) | 79 ms | 91 ms |
| World Seed → `RandomState` + `ChunkGeneratorStructureState` | 1,6 ms | 2,0 ms |
| Tuile de biomes 256×256, pas 4 / 8 / 16 (échantillonnage batché `DensityVolume`) | 5,1 / 1,3 / 0,37 ms | 5,6 / 1,7 / 0,47 ms |
| Idem, un point à la fois | 5,7 / 1,6 / 0,40 ms | 6,5 / 2,0 / 0,49 ms |
| Structures 4096×4096 : placement seul (toutes les familles, ~1 900 candidats) | 32 ms | 50 ms |
| + biome au centre du chunk, y=64 | 43 ms | 60 ms |
| + biome à la hauteur de surface (colonne de terrain) | 404 ms | 466 ms |
| + `Structure#generate` complet (exact) | 3,3 s | 4,1 s |
| dont villages / ancient cities / trial chambers | 1,16 s / 46 ms / 1,47 s | |
| Strongholds : 128 positions des anneaux (executor de fond) | 91 ms | 93 ms |

Exactitude (World Seed 8675309) : 3 072 biomes sur 48 chunks et 4 hauteurs identiques à ceux de `createBiomes` du serveur, et 161 structure starts sur 2048×2048 identiques à ceux de `createStructures` du serveur (0 manquant, 0 en trop). Le filtre « biome à y=64 » se trompe sur 9 des 161, le filtre « biome en surface » sur 3 (mineshafts et camps).

**Verdict : vanilla retenu, pas de repli cubiomes.** Une tuile de biomes coûte de 0,4 à 5 ms. Le placement des structures et un premier filtre de biome coûtent quelques dizaines de ms par région de 4096². Le `Structure#generate` exact, qui assemble les pièces jigsaw, se fait en arrière-plan sur plusieurs threads, avec un cache par région.

Registres côté client : un client connecté ne reçoit par le réseau que `BIOME` (`RegistryDataLoader.SYNCHRONIZED_REGISTRIES`), sans noise settings, structure sets ni density functions. `VanillaRegistries.createWorldLookup()` existe dans le jar client mais ne charge pas les tags, donc `Structure#biomes()` lève `UnsupportedOperationException`. La voie propre reproduit ce que fait `WorldLoader` sur le data pack vanilla embarqué dans le jar :

```java
PackRepository packs = ServerPacksSource.createVanillaTrustedRepository();
packs.reload();
packs.setSelected(List.of("vanilla"));
try (CloseableResourceManager rm = new MultiPackResourceManager(PackType.SERVER_DATA, packs.openAllSelected())) {
    LayeredRegistryAccess<RegistryLayer> layers = RegistryLayer.createRegistryAccess();
    var ctx = TagLoader.buildUpdatedLookups(layers.getAccessForLoading(RegistryLayer.WORLD),
        TagLoader.loadTagsForExistingRegistries(rm, layers.getLayer(RegistryLayer.STATIC)));
    RegistryAccess.Frozen world = RegistryDataLoader.load(rm, ctx, RegistryDataLoader.WORLD_REGISTRIES, Runnable::run).join();
    regs = layers.replaceFrom(RegistryLayer.WORLD, world).compositeAccess();
}
var settings = regs.lookupOrThrow(Registries.NOISE_SETTINGS).getOrThrow(NoiseGeneratorSettings.OVERWORLD);
var biomes = MultiNoiseBiomeSource.createFromPreset(regs.lookupOrThrow(Registries.MULTI_NOISE_BIOME_SOURCE_PARAMETER_LIST)
    .getOrThrow(MultiNoiseBiomeSourceParameterLists.OVERWORLD));
var generator = new NoiseBasedChunkGenerator(biomes, settings);
var randomState = RandomState.create(regs.lookupOrThrow(Registries.NOISE), seed, settings.value());   // as ChunkMap does
var structures = generator.createState(regs.lookupOrThrow(Registries.STRUCTURE_SET), randomState, seed);
// biomes: biomes.createResolver(randomState.createClimateSampler(SamplerContext.builder().enableCaches().build())).getNoiseBiome(qx, qy, qz)
// structures: placement.isStructureChunk(structures, cx, cz), then Structure#generate(..., templateManager, ...)
```

Points ouverts : le `StructureTemplateManager` vient du serveur dans le prototype. Côté client, il faudra l'instancier sur le même resource manager. La carte de biomes est échantillonnée à y=64.

## Structures côté client (ticket 06, 2026-12)

Le point ouvert du prototype est tranché : le client construit son propre `StructureTemplateManager`, sans le serveur. `VanillaWorldgen.templates()` l'instancie sur un `MultiPackResourceManager` du data pack vanilla du jar, laissé ouvert pour la session (les templates se lisent à la demande puis restent en cache). Le constructeur exige un `LevelStorageAccess` pour les templates « generated » des blocs de structure : on lui donne un dossier temporaire vide, supprimé aussitôt, donc seul le data pack est lu. Ce n'est pas le gestionnaire du serveur intégré, même en solo : le résultat ne dépend pas d'un monde ouvert.

Deux étapes par Feature Kind et région de 32 × 32 chunks, en cache dans la `SeedMap` :
- **estimation** (`WorldModel.predictFeatures`) : placement du structure set, puis biome au centre du chunk à la hauteur de départ habituelle (y = −27 pour les ancient cities, −30 pour les trial chambers, 50 pour les mines, 64 sinon), en essayant les structures du set dans l'ordre pondéré du jeu ;
- **vérification** (`WorldModel.features`) : même placement, puis `Structure#generate` du jeu, comme l'étape STRUCTURE_STARTS du serveur.

Exactitude (`FeaturesKnownAnswerGameTest`, seeds 8675309 et −4530634556500121041, 4096 × 4096 blocs, les 16 Feature Kinds) : 913 starts générés par le serveur, 913 vérifiés côté client, 0 manquant, 0 en trop. L'estimation, à l'échelle du kind et du chunk, rate 4 starts sur 501 et en ajoute 9 (première seed), rate 4 sur 412 et en ajoute 10 (seconde) : environ 97 % de justes, surtout des mines et des portails en ruine ; la variante (village de plaine ou de désert, portail de montagne…) diffère un peu plus souvent.

Temps (même machine, pools réels, Layers par défaut, fenêtre 640 × 360 px d'interface) : vue de 1 280 × 720 blocs (8 régions) premières icônes en 9 ms, tout vérifié en 0,34 s ; 5 120 × 2 880 blocs (60 régions) 12 ms et 1,2 s ; 10 240 × 5 760 blocs (240 régions) 13 ms et 4,0 s (`FeatureViewTimingGameTest`). En jeu, à l'ouverture de la carte dans une session neuve : premières icônes 0,3 à 0,4 s après la touche, tout vérifié en 0,55 à 0,75 s sur trois exécutions (`SeedMapScreenClientGameTest`).

## Strongholds, world spawn et slime chunks (ticket 07, 2026-12)

Les trois viennent du jeu, sans réimplémentation :
- **strongholds** : `ChunkGeneratorStructureState#getRingPositionsFor` sur l'état des structures du World Model, comme `/locate` et l'étape STRUCTURE_STARTS. Les 128 positions sont calculées une fois par World Model (environ 85 ms, sur l'executor de fond du jeu, sous un verrou car l'état n'est pas thread-safe), puis filtrées par région : le Feature Kind `STRONGHOLD` passe par l'estimation et la vérification comme les autres ;
- **world spawn** : `ChunkGenerator#getOrigin`, déjà calculé pour l'état des structures, donne le chunk que `MinecraftServer#setInitialSpawn` choisit. Le bloc exact demande le terrain généré (heightmaps, arbres compris), donc la carte montre le coin nord-ouest du chunk, où la recherche du serveur commence ;
- **slime chunks** : `WorldgenRandom.seedSlimeChunk(x, z, seed, 987234911).nextInt(10) == 0`, la règle de `Slime#checkSlimeSpawnRules`, calculée par région de 32 × 32 chunks en fond.

## Nether et End (ticket 08, 2026-12)

Le World Model couvre les trois dimensions vanilla avec les générateurs du preset normal (`world_preset/normal.json`) : noise settings `nether` et `end`, source de biomes multi-noise du preset `nether`, et `TheEndBiomeSource`. Rien n'est réimplémenté :
- **biomes** : le Nether est échantillonné en lot comme l'Overworld, à y = 64 (`SeedMap.SAMPLE_Y`) : ses biomes changent avec la hauteur, et 64 est la tranche où l'on circule, entre la mer de lave (31) et le plafond (128). L'End décide un biome par chunk (bruit des îles au centre du chunk, sans dépendance à la hauteur) : la grille calcule un biome par chunk et le réutilise pour les échantillons du même chunk. Dans un rayon de 64 chunks autour de 0, 0, c'est `the_end` (l'île centrale) ; au-delà, hautes terres, terres moyennes, petites îles ou terres arides, y compris au-dessus du vide (`small_end_islands`).
- **Features** : fortress et bastion remnant partagent le structure set `nether_complexes` ; le jeu tire l'une des deux par chunk de placement (poids 2 et 3, et une fortress si le bastion tombe en basalt deltas). Chaque Feature Kind garde les chunks où le tirage donne sa structure (`FeatureKind.structure()`). Les portails en ruine du Nether viennent du set de l'Overworld, où seul `ruined_portal_nether` accepte les biomes du Nether. L'estimation des end cities appelle `Structure#findValidGenerationPoint` du jeu (quelques hauteurs de terrain : la ville veut un sol à y ≥ 60, puis le biome), sans assembler les tours ; la vérification ajoute les pièces, dont le navire (variante `end_city_ship`, repéré par le template `end_city/ship`).
- **end gateways** : non affichées. Les portails de retour des îles extérieures sont posés par la décoration (`end_gateway_return`, rareté 1/700 par chunk des hautes terres) à la hauteur du terrain (heightmap) et selon l'index de la feature dans l'étape de décoration : ce n'est pas calculable exactement sans générer le terrain du chunk. Les 20 portails autour de l'île centrale ont des positions fixes (anneau de rayon 96) ; seul leur ordre d'ouverture dépend de la seed, ce qui n'aide pas à les trouver. On ne les montre donc pas.

Exactitude (`NetherEndKnownAnswerGameTest`, seeds 8675309 et −4530634556500121041, contre les générateurs du serveur sur ProtoChunk) : 1 824 biomes (24 points × 3 hauteurs + grille 4 × 4 à y = 64, par seed et dimension) identiques ; Nether, 4 096 × 4 096 blocs : 128 et 136 starts (fortress 47 / 47, bastion 43 / 47, portail 38 / 42), 0 manquant, 0 en trop ; End, 4 096 × 4 096 blocs des îles extérieures (x de 1 024 à 5 120) : 12 et 8 end cities, dont 5 et 4 avec navire, 0 manquant, 0 en trop, navires compris. L'estimation des end cities est juste à 100 % ; celle du Nether se trompe sur 3 des 128 (fortress au lieu de bastion ou l'inverse, à cause des basalt deltas qui changent avec la hauteur), 0 sur la seconde seed.

Temps (un thread, 64 régions) : Nether, estimation 1 à 3 ms, vérification 0,23 à 0,47 s ; End, estimation 38 à 42 ms, vérification 30 à 53 ms.

## Vérifications exactes sur plusieurs threads (2026-12)

Les vérifications exactes tournent en parallèle (workers de vérification de la carte, recherche du plus proche, GameTests). Or un template de structure du jeu remplit paresseusement, au premier usage, un cache non synchronisé : `StructureTemplate.Palette#blocks(Block)` (un `HashMap`), puis ses blocs jigsaw. Deux assemblages jigsaw qui touchent ensemble un template neuf lèvent `ConcurrentModificationException` ou corrompent ce cache (crash du serveur de GameTests, `NearestFeatureTimingGameTest`). Le serveur vanilla a la même course, rarement atteinte.

Correctif : `VanillaWorldgen.templates()` est un `StructureTemplateManager` qui ne livre un template qu'après avoir rempli ces caches (blocs jigsaw et blocs de structure de chaque palette, les seuls que la génération demande), avant de le publier par une `ConcurrentHashMap`. Ensuite toute lecture est un succès de cache, sans écriture ni verrou : pas de verrou global, les temps mesurés plus haut restent valables. Les palettes sont lues par réflexion (`StructureTemplate#palettes`, sans accesseur dans le jeu) ; si un futur Minecraft renomme le champ, le chargement échoue tout de suite et `ConcurrentFeatureChecksTest` le signale. Ce test JUnit lance les vérifications exactes de 8 threads à la fois sur un jeu de templates neuf et compare au résultat d'un seul thread ; il échouait à chaque exécution avant le correctif.

Autres états partagés passés en revue : `RandomState` (caches en `ConcurrentHashMap`), le `Climate.Sampler` (un par requête), l'état des structures (`ensureStructuresGenerated` paresseux, appelé seulement par `strongholdChunks()` sous verrou), `StructureTemplatePool#getMaxSize` (course bénigne : même entier écrit), `StructureTemplateManager` (déjà une `ConcurrentHashMap`).
