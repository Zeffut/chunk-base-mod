# 29: Build NeoForge 26.3

**What to build:**
- Un module `neoforge/` (ModDevGradle `net.neoforged.moddev`, NeoForge 26.3) à côté de `fabric/`, dans le layout MultiLoader existant (ADR-0001). `./gradlew build` produit aussi `neoforge/build/libs/chunkbasemod-neoforge-26.3-<version>.jar`.
- Le mod NeoForge est client seulement et fait la même chose que la version Fabric : touche de la Seed Map, commandes client `/chunkbasemod` et `/cbm`, Seed Resolution (join, déconnexion, Hashed Seed des paquets Login et Respawn, chunks reçus pour le Crack et les Features Observées), observations de biomes, config dans `config/chunkbasemod/`, écran de configuration (bouton « Config » de la liste des mods, onglet Réglages de la Seed Map), export des Pins vers Xaero's Minimap et JourneyMap quand ils sont installés (ADR-0004).
- Les libs SeedFinding du Crack sont embarquées en Jar-in-Jar (`jarJar` de NeoForge, ADR-0006). Les Map Mods restent en `compileOnly`.
- Le code client sans dépendance à un loader (Seed Map, Crack, Seed Session, commandes, adaptateurs de Map Mods, mixin des paquets) passe de `fabric/` à `common/`. Les modules de loader ne gardent que le branchement (entrypoint, touche, tick, événements de connexion, enregistrement des commandes, intégration de l'écran de config). Le comportement Fabric ne change pas.
- Icône partagée par les deux loaders, sans copie.
- Un lancement client NeoForge de dev automatisable, qui ouvre un monde solo, ouvre la Seed Map, prend une capture et quitte.

**Blocked by:** aucun

**Status:** done

- [x] Module `neoforge/` (MDG), `neoforge.mods.toml` client seulement, jar `chunkbasemod-neoforge-26.3-<version>.jar` construit par `./gradlew build`
- [x] Code client neutre déplacé dans `common/`, hooks de loader minces dans `fabric/` et `neoforge/`
- [x] Touche, commandes client, tick, événements de connexion, mixin des paquets sur NeoForge
- [x] Écran de configuration NeoForge (`IConfigScreenFactory`)
- [x] Jar-in-Jar des libs SeedFinding sur NeoForge
- [x] Xaero's Minimap et JourneyMap branchés sur NeoForge (API identiques), pas encore lancés avec eux
- [x] Lancement client NeoForge automatisé (monde solo, Seed Map, capture)
- [x] `./gradlew build`, `:fabric:runClientGameTest` et `:fabric:runXaeroClientGameTest` passent
- [x] README, CLAUDE.md et ADR à jour

## Comments

**Fait (branche `ticket-29-neoforge`).**

- **Versions** : NeoForge `26.3.0.119` (dernière 26.3 sur maven.neoforged.net au 2026-12-03), FML 12.0.17, ModDevGradle `2.0.149` (déjà utilisé par `common`), Gradle 9.8.2. NeoForge charge Mixin lui-même (Fabric `sponge-mixin` 0.17.5, MixinExtras 0.5.5) par `[[mixins]]` dans `neoforge.mods.toml`.
- **Code déplacé dans `common`** (ADR-0007), en trois commits :
  1. isolement des hooks Fabric : `ChunkBaseModClient` (start, touche, tick), `SeedSession.register(configDir)`/`join`/`disconnect` publics, `SeedCommands<S>` générique (feedback et erreur fournis par le loader), `XaeroCompat`/`JourneyMapCompat.registerIfLoaded(isModLoaded)`, `WaypointCatchUps.tick()` ;
  2. `git mv` pur vers `common` ;
  3. renommage mécanique du paquet `dev.zeffut.chunkbasemod.fabric.{map,crack,seed,mixin,compat,ChunkBaseModClient}` en `dev.zeffut.chunkbasemod.client.*` (sed sur `common` et `fabric`, y compris GameTests et `fabric.mod.json`).
  `fabric/src/main` ne garde que `ChunkBaseModFabricClient`, `ModMenuIntegration` et `fabric.mod.json`. Le mixin des paquets et `chunkbasemod.mixins.json` sont partagés. L'icône est dans `common/src/main/resources` (et `tools/icon/draw_icon.py` y écrit).
- **Touche** : `common` ne donne que l'id de catégorie ; Fabric garde `KeyMapping.Category.register`, NeoForge passe par `RegisterKeyMappingsEvent#registerCategory` (la méthode vanilla y est dépréciée).
- **NeoForge** (`neoforge/`) : `@Mod(dist = CLIENT)` `ChunkBaseModNeoForgeClient`. Branchés :
  - touche ;
  - `FMLClientSetupEvent` → `start` (config `FMLPaths.CONFIGDIR`, `ModList::isLoaded`) ;
  - `ClientPlayerNetworkEvent.LoggingIn`/`LoggingOut` ;
  - `RegisterClientCommandsEvent` (`/chunkbasemod`, `/cbm`) ;
  - `ClientTickEvent.Post` ;
  - `IConfigScreenFactory` (onglet Réglages) ;
  - `jarJar` des 4 libs SeedFinding ;
  - Xaero's (`neoforge-26.3-26.6.2`, mêmes signatures que le jar Fabric, vérifié par `javap`) et `journeymap-api-neoforge 26.3-2.0.0` en `compileOnly` et dépendances `optional`. Le plugin JourneyMap est trouvé par son annotation `@JourneyMapPlugin` sur NeoForge.
  `displayTest = "IGNORE_ALL_VERSION"`, `iconFile`.
- **Vérifications NeoForge** :
  - `:neoforge:runJarServer` : serveur dédié headless avec le seul jar livré dans `mods/`. Il charge le mod, ses 4 jars imbriqués et la config mixin, sans problème de chargement. Le JVM a été arrêté après `Done` : seuls les processus lancés par moi ont été tués.
  - `:neoforge:runClientSmoke` : client caché, sous le verrou.
- **Test de fumée** : mod de dev `chunkbasemod_smoketest` (`neoforge/src/smoketest/`, jamais dans le jar). La fenêtre reste cachée : mixin sur le `SDL_ShowWindow` de `EarlyWindowHandoff`, NeoForge créant déjà la fenêtre cachée, et `earlyWindowControl = false` dans `config/fml.toml`. Le son est coupé. Le test :
  - crée un monde solo (seed 20261203) ;
  - vérifie la seed (Confirmed, singleplayer), la touche, les Pins et les commandes `/chunkbasemod status` et `/cbm status` ;
  - ouvre la Seed Map et fait `neoforge/runs/clientSmoke/screenshots/neoforge_seed_map.png` (carte rendue, panneau de couches, outils) ;
  - quitte ; `CHUNKBASEMOD_SMOKE PASS`.
- **Rebase sur le ticket 25** (`935e50a`) :
  - commits rejoués sur `main` ; déplacement et renommage refaits par commande, `CrackPanel` compris ;
  - changements de `SeedSession` et `SeedCommands` du ticket 25 (`seed set`, `seed <number>`, `crack start|stop|compute|cancel|status|reset`, `startCrack`) portés dans le découpage : commandes génériques `SeedCommands<S>`, `register(configDir)`, `join` et `disconnect` publics ;
  - l'instance Fabric des commandes est `ChunkBaseModFabricClient.COMMANDS`, que `MultiplayerSeedClientGameTest` utilise pour son contrôle des ambiguïtés de Brigadier.
- **Vérifié après rebase** :
  - `./gradlew build` : 239 tests JUnit, 1 ignoré (benchmark), 0 échec ; 22 GameTests serveur passés. Jars `fabric/build/libs/chunkbasemod-fabric-26.3-0.1.0.jar` et `neoforge/build/libs/chunkbasemod-neoforge-26.3-0.1.0.jar`.
  - Sous le verrou, fenêtres cachées : `./gradlew :fabric:runClientGameTest :fabric:runXaeroClientGameTest :neoforge:runClientSmoke` passent. Il y a 67 captures client Fabric, les 2 de Xaero's, et `CHUNKBASEMOD_SMOKE PASS` avec `neoforge_seed_map.png`.
  - `:neoforge:runJarServer` vérifié avant le rebase (jar et libs imbriquées chargés).
- **Limites et risques** :
  - Xaero's et JourneyMap ne sont pas encore lancés avec le build NeoForge : seule la compilation contre leurs jars NeoForge est vérifiée.
  - Le mixin des paquets n'est vérifié sur NeoForge que par son application sans erreur (`defaultRequire 1`) et un monde solo. Le Crack multijoueur n'a pas été lancé sur NeoForge.
  - Les GameTests restent sur Fabric.
  - `LoggingIn` remplace le `JOIN` de Fabric : même place (fin de `handleLogin`), mais il n'a pas été mesuré en multijoueur.
  - Prochain rebase : le commit de renommage est mécanique. Le plus simple est de le refaire, comme pour le ticket 25 : `git mv common/src/main/java/dev/zeffut/chunkbasemod/fabric common/src/main/java/dev/zeffut/chunkbasemod/client`, puis remplacer `chunkbasemod\.fabric\.(map|crack|seed|mixin|compat\.xaero|compat\.journeymap|compat\.WaypointCatchUps|ChunkBaseModClient)` par `chunkbasemod.client.` dans `common` et `fabric`, et les lignes `package` déplacées.
  - Les fichiers déplacés gardent l'ordre d'imports d'origine, désormais non trié : c'est voulu, pour garder le diff minimal.
