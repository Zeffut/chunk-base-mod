# 01: Scaffold MultiLoader + Fabric 26.3

**What to build:**
- Un dépôt Gradle au layout MultiLoader-Template (branche `26.3`) : modules `common` et `fabric` ; NeoForge absent ou désactivé.
- Le mod `seedatlas` (package `dev.zeffut.seedatlas`, licence MIT) se charge dans un client Fabric 26.3 de dev et affiche une ligne de log au démarrage.
- JUnit 5 fonctionne dans `common`.
- Un harnais de test d'intégration avec génération vanilla réelle (Fabric GameTest ou équivalent) tourne avec une GameTest triviale. Il servira de prior art aux tests à réponse connue du World Model.
- README minimal : description, avertissement sur les règles des serveurs, absence d'affiliation à ChunkBase ; `LICENSE` MIT ; `THIRD_PARTY_NOTICES.md` vide prêt à l'emploi.

**Blocked by:** None (can start immediately).

**Status:** ready-for-agent

- [x] `./gradlew build` passe (Gradle wrapper 9.8.x, Java 25, Loom 1.19.x, Fabric Loader 0.20.x, Fabric API 0.168.x+26.3)
- [x] `./gradlew test` exécute au moins un test JUnit dans `common`
- [x] La GameTest triviale passe via la tâche Gradle documentée
- [x] `./gradlew :fabric:runClient` démarre le jeu avec le mod chargé (log visible)
- [x] Les commandes réelles sont reportées dans la section Commandes de `CLAUDE.md`

## Comments

Livré le 2026-12-02 (non commité). Versions vérifiées sur meta.fabricmc.net / maven.fabricmc.net / services.gradle.org : Minecraft 26.3, Gradle 9.8.2, Loom 1.19.7, Fabric Loader 0.20.1, Fabric API 0.168.0+26.3, NeoForm 26.3-1 (classes vanilla pour `common` via ModDevGradle 2.0.149), JUnit 5.14.5.

- Le module `neoforge` est absent (pas dans `settings.gradle`). Les exemples mixin et services plateforme du template n'ont pas été repris.
- Harnais : `fabricApi.configureTests` de Loom crée le source set `gametest` et la tâche `runGameTest`, qui est aussi branchée sur `check` (donc `build` la lance). Vérifié en négatif : un `helper.fail(...)` fait échouer `runGameTest`. Le log annonce « 2 game tests » : le nôtre (`seedatlas-gametest:smoke_game_test_harness_runs`) plus un test intégré à vanilla/Fabric.
- Le mod principal est `"environment": "client"`, il n'est donc pas chargé sur le serveur des GameTests. Ses classes restent sur le classpath. Si une GameTest doit charger le mod lui-même, il faudra passer à `"*"`.
- runClient vérifié en lançant puis en tuant le client : la ligne `Seed Atlas loaded on Fabric client` apparaît dans la sortie Gradle et dans `fabric/runs/client/logs/latest.log`.
