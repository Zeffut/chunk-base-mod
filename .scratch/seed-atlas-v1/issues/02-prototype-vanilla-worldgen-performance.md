# 02: Prototype — coût de la génération vanilla côté client

**What to build:**
- Un prototype jetable qui répond à la question de l'ADR-0002 : peut-on échantillonner les biomes et placer les structures avec les classes vanilla (`RandomState`, `MultiNoiseBiomeSource`, `StructurePlacement`) à partir d'une World Seed, dans le client et sans monde chargé, assez vite pour une carte fluide ?
- Il mesure :
  - le temps de calcul d'une tuile de 256×256 blocs aux pas d'échantillonnage 4, 8 et 16 ;
  - le coût d'une recherche de structures sur une région de 4096×4096 ;
  - la faisabilité hors monde (registres et noise settings disponibles côté client).
- Le résultat (chiffres, verdict, extrait de code décisif) est consigné dans l'ADR-0002. Si c'est trop lent, l'ADR documente le basculement vers cubiomes/FFM.

**Blocked by:** 01

**Status:** done

- [x] Mesures reproductibles notées dans l'ADR-0002 (machine, chiffres)
- [x] Verdict explicite : vanilla retenu ou repli cubiomes
- [x] Le code de prototype est supprimé ou isolé hors du build principal

## Comments

- Prototype isolé dans le source set `gametest` (`fabric/src/gametest/java/dev/zeffut/seedatlas/fabric/gametest/prototype/`), absent du jar du mod. Le recoupement d'exactitude tourne à chaque `./gradlew build` (environ 5 s). Le benchmark ne tourne qu'avec `SEEDATLAS_BENCH=1`.
- Non vérifié : l'exécution dans un vrai client. Il n'y a pas de client GameTest, les mesures sont prises sur le serveur headless. Tout le code utilisé (`ServerPacksSource`, `RegistryDataLoader`, `TagLoader`, `data/minecraft/worldgen/**`) est présent dans le jar client 26.3, mais ce n'est vérifié que par lecture du jar.
- Non vérifié : un `StructureTemplateManager` construit côté client. Le prototype utilise celui du serveur pour `Structure#generate`.
- Le recoupement compare aux étapes de génération réelles du serveur (`createBiomes` et `createStructures` sur des `ProtoChunk`, registres JSON du serveur, preset `normal`). Il ne compare pas à un `ServerLevel` en jeu, car le monde GameTest est plat (`FLAT_ALL_DIMENSIONS`) et ignore les dimensions de datapack.
- Strongholds : seul le temps de calcul des anneaux est mesuré (91 ms). Leur placement n'est pas recoupé, car le premier anneau tombe au-delà de 1 280 blocs, hors de la zone de recoupement 2048×2048.

