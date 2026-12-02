# Seed Atlas (dossier `ChunkBase`)

Mod client Minecraft Java : retrouve la World Seed en jouant, affiche une Seed Map en jeu (biomes et structures, façon ChunkBase) et exporte des Pins comme Waypoints vers les Map Mods (Xaero's, JourneyMap…). Le vocabulaire est défini dans `GLOSSARY.md` et les décisions dans `docs/adr/`.

## Stack

- Minecraft **26.3** (non obfusqué), **Java 25**, Gradle 9.8 (wrapper), Fabric Loader 0.20 + Fabric API, Fabric Loom 1.19 (`net.fabricmc.fabric-loom`, pas de mappings).
- Layout MultiLoader : `common/` (toute la logique, sans dépendance à un loader), `fabric/` (hooks Fabric), `neoforge/` plus tard.
- Mods de cartes en `compileOnly` uniquement, jamais embarqués (ADR-0004).
- Libs SeedFinding du Crack compilées depuis GitHub aux commits de SeedcrackerX (`seedfinding/`, empreinte des sources épinglée), Jar-in-Jar dans `fabric` (ADR-0006).

## Commandes

Versions exactes dans `gradle.properties`, `build.gradle` (plugins) et `gradle/wrapper/gradle-wrapper.properties`.

- Build complet (compile, tests JUnit **et** GameTests) : `./gradlew build`
- Tests unitaires JUnit 5 (`common/src/test`) : `./gradlew test`. Minecraft vanilla est sur leur classpath : `SharedConstants.tryDetectVersion(); Bootstrap.bootStrap();` suffit pour tester le World Model ou la Seed Map.
- GameTests seuls (serveur headless, génération vanilla réelle) : `./gradlew :fabric:runGameTest`. Sources dans `fabric/src/gametest/` (mod `seedatlas-gametest`, entrypoint `fabric-gametest`, méthodes `@GameTest public void x(GameTestHelper)`). Logs : `fabric/build/run/gameTest/logs/latest.log`.
- GameTests client (hors `build`, ouvre une fenêtre de jeu, pilote la Seed Map : monde solo, touche, pan, zoom, multijoueur) : `./gradlew :fabric:runClientGameTest`. Entrypoint `fabric-client-gametest`, captures dans `fabric/build/run/clientGameTest/screenshots/`.
- Client de dev : `./gradlew :fabric:runClient` (logs : `fabric/runs/client/logs/latest.log`).

## Règles

- Logique testable dans `common`. Les tests passent par la façade publique (Seed Map, Seed Sources, Pins), pas par les internes.
- Ne jamais reprendre le nom, la marque ou le visuel de ChunkBase (ADR-0005).
- Le code repris de SeedcrackerX (MIT) garde son en-tête de licence et son attribution dans `THIRD_PARTY_NOTICES.md`.
- Toute World Seed venue du multijoueur est vérifiée avant d'être enregistrée (ADR-0003).

## Agent skills

### Issue tracker

Tickets et specs en markdown local sous `.scratch/<feature>/`. See `docs/agents/issue-tracker.md`.

### Triage labels

Les cinq labels par défaut (`needs-triage`, `needs-info`, `ready-for-agent`, `ready-for-human`, `wontfix`). See `docs/agents/triage-labels.md`.

### Domain docs

Single-context : `GLOSSARY.md` et `docs/adr/` à la racine. See `docs/agents/domain.md`.
