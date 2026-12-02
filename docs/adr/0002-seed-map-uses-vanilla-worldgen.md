# La Seed Map réutilise la génération vanilla côté client

Pour calculer les biomes et les Features, on instancie dans le client les classes de génération du jeu (`RandomState`, `MultiNoiseBiomeSource`, `StructurePlacement` et les règles de viabilité des structures) avec la World Seed, sans générer de chunks. On n'utilise ni cubiomes ni une réimplémentation. Ce choix est exact par construction pour la version jouée, sans code natif ni problème de licence, et il suit automatiquement les mises à jour de Minecraft puisque le jeu n'est plus obfusqué.

Le prix est le CPU : l'échantillonnage se fait en basse résolution (1 échantillon par 4 à 16 blocs selon le zoom), hors du thread de rendu, et le résultat est mis en cache par tuiles. Un prototype mesure ce coût avant tout le reste. S'il est rédhibitoire, l'alternative de repli est le fork xpple/cubiomes via FFM, comme le fait SeedMapper.

La carte suppose la génération vanilla : un serveur à datapacks de worldgen ou à salts modifiés produira une carte fausse, et on le signale plutôt que de le masquer (voir ADR-0003).

## Prototype results (2026-12)

Prototype (ticket 02) : `fabric/src/gametest/java/.../prototype/WorldgenPrototypeGameTest.java`, source set gametest uniquement, jamais dans le jar du mod. Mesures : `SEEDATLAS_BENCH=1 ./gradlew :fabric:runGameTest`, lignes `[SeedAtlasProto]` dans `fabric/build/run/gameTest/logs/latest.log`. Machine : AMD Ryzen 7 9800X3D (8 cœurs / 16 threads), Windows 11, JDK 25.0.4. Un seul thread (le thread serveur), warm-up puis médiane / p95.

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
