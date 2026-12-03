# Chunk Base Mod (dossier `ChunkBase`)

Mod client Minecraft Java (mod id `chunkbasemod`, package `dev.zeffut.chunkbasemod`, commandes `/chunkbasemod` et son alias `/cbm`, config dans `config/chunkbasemod/`) : retrouve la World Seed en jouant, affiche une Seed Map en jeu (biomes et structures, façon ChunkBase) et exporte des Pins comme Waypoints vers les Map Mods (Xaero's, JourneyMap…). Le vocabulaire est défini dans `GLOSSARY.md` et les décisions dans `docs/adr/`.

## Stack

- Minecraft **26.3** (non obfusqué), plus Fabric en **26.2** et **26.1.2** (ADR-0008), **Java 25**, Gradle 9.8 (wrapper), Fabric Loader 0.20 + Fabric API, Fabric Loom 1.19 (`net.fabricmc.fabric-loom`, pas de mappings), NeoForge 26.3 par ModDevGradle 2 (`net.neoforged.moddev`).
- Layout MultiLoader : `common/` (toute la logique, y compris le code client et le mixin des paquets, sous `dev.zeffut.chunkbasemod.client`), `fabric/` et `neoforge/` (branchement seulement : entrypoint, touche, tick, connexion, commandes, écran de config). ADR-0007.
- Multi-versions (ADR-0008) : un build = une version, `-Pmc=<mc>` (défaut `mc=26.3` dans `gradle.properties`) ; versions propres à chaque Minecraft dans `versions/<mc>.properties` ; code propre à des versions dans `<module>/src/mc/<versions>/<source set>/java` (`26.3`, `26.1.2-26.2`…), regroupé dans des classes `Versioned*`. Hors 26.3, sorties dans `<module>/build/mc/<mc>/` ; NeoForge seulement en 26.3.
- Mods de cartes en `compileOnly` uniquement, jamais embarqués (ADR-0004).
- Libs SeedFinding du Crack compilées depuis GitHub aux commits de SeedcrackerX (`seedfinding/`, empreinte des sources épinglée), Jar-in-Jar dans `fabric` et `neoforge` (ADR-0006).

## Commandes

Versions exactes dans `versions/<mc>.properties`, `gradle.properties`, `build.gradle` (plugins) et `gradle/wrapper/gradle-wrapper.properties`. Toute commande ci-dessous vise la 26.3 ; `-Pmc=26.2` ou `-Pmc=26.1.2` la fait sur une autre version (Fabric seulement, chemins sous `fabric/build/mc/<mc>/`).

- Jars de toutes les versions : `./gradlew buildAllVersions` (build et tests de chaque version, un Gradle par version) ou `assembleAllVersions` (jars seuls), copiés dans `build/allVersions/`.

- Build complet (compile, tests JUnit **et** GameTests) : `./gradlew build`
- Tests unitaires JUnit 5 (`common/src/test`) : `./gradlew test`. Minecraft vanilla est sur leur classpath : `SharedConstants.tryDetectVersion(); Bootstrap.bootStrap();` suffit pour tester le World Model ou la Seed Map.
- GameTests seuls (serveur headless, génération vanilla réelle) : `./gradlew :fabric:runGameTest`. Sources dans `fabric/src/gametest/` (mod `chunkbasemod-gametest`, entrypoint `fabric-gametest`, méthodes `@GameTest public void x(GameTestHelper)`). Logs : `fabric/build/run/gameTest/logs/latest.log`. Chaque lancement repart d'un monde neuf (`fabric/build/run/gameTest/world` supprimé avant : un monde gardé empilait les structures posées par les tests). `-PgametestFilter=<motif>` n'en lance qu'une partie (ex. `-PgametestFilter='chunkbasemod-gametest:crack_known_answer*'`). Les ticks y sont débridés (des milliers par seconde) : un test qui attend un travail en arrière-plan (Crack) prend une échéance en temps réel (`WallClock.succeedWithin`, `maxTicks = WallClock.NO_TICK_LIMIT`), jamais un budget de ticks. La JVM des GameTests ignore les priorités de threads (`-XX:-UseThreadPriorities`) : sinon les workers de la Seed Map (tuiles, vérifications, recherches), en priorité minimale, s'arrêtent presque derrière n'importe quel autre processus chargé. Les threads du Crack sont en priorité normale (ticket 23) et n'en dépendent plus.
- GameTests client (hors `build`, fenêtre de jeu cachée sauf `-PshowTestWindow`, pilote la Seed Map : monde solo, touche, pan, zoom, multijoueur) : `./gradlew :fabric:runClientGameTest`. Entrypoint `fabric-client-gametest`, captures dans `fabric/build/run/clientGameTest/screenshots/`. JourneyMap (Modrinth) n'est chargé que dans ces GameTests client ; `-PwithoutJourneyMap` les lance sans lui.
- GameTest client avec le vrai Xaero's Minimap et World Map (hors `build`) : `./gradlew :fabric:runXaeroClientGameTest`. Ajoute leurs jars par `fabric.addMods` à cette seule exécution, qui ne lance que `XaeroClientGameTest` (mod `chunkbasemod-gametest-xaero`, `fabric/src/gametestXaero/`) ; les autres GameTests restent sans Xaero's.
- Client de dev : `./gradlew :fabric:runClient` (logs : `fabric/runs/client/logs/latest.log`) ou `./gradlew :neoforge:runClient` (`neoforge/runs/client/`).
- NeoForge, test de fumée client (hors `build`, fenêtre cachée sauf `-PshowTestWindow`, early window coupée) : `./gradlew :neoforge:runClientSmoke`. Le mod de dev `chunkbasemod_smoketest` (`neoforge/src/smoketest/`, jamais livré) crée un monde solo, vérifie seed, touche et commandes, ouvre la Seed Map, fait `neoforge/runs/clientSmoke/screenshots/neoforge_seed_map.png` et quitte ; la tâche échoue sans la ligne `CHUNKBASEMOD_SMOKE PASS`.
- NeoForge, jar livré sur un serveur dédié headless (Jar-in-Jar, mods.toml, mixins) : `./gradlew :neoforge:runJarServer`. Le serveur ne s'arrête pas seul : arrêter son JVM après `Done`.

## Règles

- Logique testable dans `common`. Les tests passent par la façade publique (Seed Map, Seed Sources, Pins), pas par les internes.
- Le mod s'appelle Chunk Base Mod (décision du propriétaire) ; il ne reprend ni le logo ni le visuel de ChunkBase et ne se dit pas affilié (ADR-0005).
- Le code repris de SeedcrackerX (MIT) garde son en-tête de licence et son attribution dans `THIRD_PARTY_NOTICES.md`.
- Toute World Seed venue du multijoueur est vérifiée avant d'être enregistrée (ADR-0003).

## Agent skills

### Issue tracker

Tickets et specs en markdown local sous `.scratch/<feature>/`. See `docs/agents/issue-tracker.md`.

### Triage labels

Les cinq labels par défaut (`needs-triage`, `needs-info`, `ready-for-agent`, `ready-for-human`, `wontfix`). See `docs/agents/triage-labels.md`.

### Domain docs

Single-context : `GLOSSARY.md` et `docs/adr/` à la racine. See `docs/agents/domain.md`.
