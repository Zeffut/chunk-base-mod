# 24: Renommer le mod en « Chunk Base Mod »

**What to build:**
- Le propriétaire choisit le nom public **Chunk Base Mod**, pour être trouvé sur Modrinth. Le mod id devient `chunkbasemod`, le package `dev.zeffut.chunkbasemod`, le jar `chunkbasemod-fabric-26.3-0.1.0.jar`.
- Ressources, clés de langue, identifiants de textures, catégorie de touche, mods de GameTests, configs de mixins, entrypoints, noms de threads et préfixes de logs suivent le nouveau nom. Texte visible : « Chunk Base Mod » (préfixe de chat `[Chunk Base Mod]`).
- Commandes `/chunkbasemod ...`, avec l'alias court `/cbm` (même arbre).
- Config dans `config/chunkbasemod/` (`chunkbasemod.properties`, `profiles/`). Un `config/seedatlas/` laissé par l'ancien nom est repris une fois.
- Export des Waypoints : origine Xaero's `chunkbasemod:pins`, mod et groupe JourneyMap `chunkbasemod` / « Chunk Base Mod ». Les ids d'exporteurs `xaero` et `journeymap` ne changent pas.
- ADR-0005 réécrite : nom choisi, ni logo, ni visuel, ni affiliation revendiquée ; ligne de non-affiliation dans le README, la description Modrinth et le `fabric.mod.json` ; risque de plainte accepté.
- Les termes du domaine (Seed Map, Pin, World Seed...) ne changent pas, seul le nom du produit change.

**Blocked by:** aucun

**Status:** done

- [x] Mod id, package, ressources, mixins, entrypoints, mods de GameTests et jar renommés
- [x] Texte visible, threads et logs au nouveau nom
- [x] `/chunkbasemod` et l'alias `/cbm` (documenté, couvert par un GameTest client)
- [x] `config/chunkbasemod/`, reprise unique de `config/seedatlas/` (tests JUnit)
- [x] Origine Xaero's et groupe JourneyMap au nouveau nom
- [x] README, CLAUDE.md, GLOSSARY, THIRD_PARTY_NOTICES, ADR et spec à jour ; ADR-0005 réécrite
- [x] `./gradlew build`, `:fabric:runClientGameTest`, `:fabric:runClientGameTest -PwithoutJourneyMap` et `:fabric:runXaeroClientGameTest` passent

## Comments

**Fait (branche `ticket-24-rename-chunk-base-mod`).**

- **Renommage** : dossiers déplacés avec `git mv`, puis remplacements scriptés (`SeedAtlas` → `ChunkBaseMod`, `SEEDATLAS` → `CHUNKBASEMOD`, `seedatlas` → `chunkbasemod`, `Seed Atlas` → `Chunk Base Mod`) sur le code, les ressources, les fichiers Gradle et la doc courante. Classes `ChunkBaseModFabricClient` et `ChunkBaseModJourneyMapPlugin`. Mods de GameTests `chunkbasemod-gametest` et `chunkbasemod-gametest-xaero`. Variables d'environnement `CHUNKBASEMOD_BENCH` et `CHUNKBASEMOD_BENCHMARK`. Le `rootProject.name` reste `ChunkBase`, le nom du dossier.
- **Alias `/cbm`** : `SeedCommands` enregistre le même arbre sous `chunkbasemod` et `cbm`, sans `redirect` de Brigadier. `MultiplayerSeedClientGameTest` tape la mauvaise seed avec `/cbm seed 1`.
- **Dossier de config** : `ConfigFolder.in(configDir)` (common) donne `settingsFile()` et `profiles()`. Si `config/chunkbasemod` n'existe pas et que `config/seedatlas` existe, il déplace le dossier et renomme `seedatlas.properties` en `chunkbasemod.properties`. Un dossier neuf existant n'est jamais écrasé. En cas d'échec, l'erreur est journalisée et le mod repart d'un dossier neuf. `ConfigFolderTest` couvre 3 cas : chemins, reprise avec réglages et Seed Profile gardés, ancien dossier ignoré quand le nouveau existe.
- **ADR-0005** : fichier renommé en `0005-mod-named-chunk-base-mod.md` et réécrit comme décision qui remplace l'ancienne.
- **Historique** : les tickets 01 à 23 et leurs comptes rendus gardent l'ancien nom (`seedatlas`, `/seedatlas`, `SEEDATLAS_BENCHMARK`). Ils décrivent l'état d'alors. Le dossier `.scratch/seed-atlas-v1/` garde son nom.
- **Vérifié** : `./gradlew build` (225 tests JUnit, 1 ignoré `CHUNKBASEMOD_BENCHMARK`, 0 échec ; 21 GameTests serveur passés). `./gradlew :fabric:runClientGameTest` (avec JourneyMap), `./gradlew :fabric:runClientGameTest -PwithoutJourneyMap` et `./gradlew :fabric:runXaeroClientGameTest` passent. Le jar `fabric/build/libs/chunkbasemod-fabric-26.3-0.1.0.jar` ne contient plus aucun chemin `seedatlas`, et son `fabric.mod.json` porte l'id, le nom et la mention de non-affiliation.
- **Restes voulus de l'ancien nom** : `ConfigFolder` (ancien id, pour la reprise) et son test, l'ADR-0005 et le README (qui expliquent la reprise), les tickets 01 à 23.
- **Limites et risques** :
  - un nom aussi proche de la marque ChunkBase peut valoir une plainte ou un retrait sur Modrinth (risque accepté, ADR-0005) ;
  - les Waypoints JourneyMap déjà exportés sous l'ancien id ne sont pas repris. Ils restent dans le groupe « Seed Atlas » du mod `seedatlas` de JourneyMap. Le Pin repris garde son handle, et le nouvel id ne trouve pas ce Waypoint : il est traité comme supprimé par le joueur, ni recréé ni mis à jour. Xaero's n'est pas touché : il reçoit de nouveau les Pins à chaque monde, sous l'origine `chunkbasemod:pins`. Seules les instances de dev sont concernées, rien n'a été publié ;
  - la reprise du dossier se fait par un déplacement (`Files.move`) : si l'ancien dossier est verrouillé (Windows), elle échoue proprement et le mod repart d'un dossier vide.
