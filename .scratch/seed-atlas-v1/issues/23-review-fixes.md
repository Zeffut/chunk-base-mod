# 23: Corrections de la revue de code

**What to build:**
- Story 18 : « Tout » et « Aucun » de la barre des Layers n'agissent que sur les Layers des Feature Kinds. Les biomes, les slime chunks et le spawn du monde gardent leur état.
- Le test `CrackTest.theLiftingStillWinsWhenItFinishesBeforeThePillars` ne dépend plus du temps écoulé : il vérifie que c'est le lifting qui a trouvé les Structure Seeds.
- Les threads du Crack ne sont plus affamés sur une machine chargée : priorité choisie et justifiée, mesure avant et après. Le drapeau `-XX:-UseThreadPriorities` des GameTests serveur est retiré s'il n'est plus nécessaire.
- Le rattrapage des Waypoints commun à Xaero's et JourneyMap (enregistrement si le Map Mod est chargé, tick, rattrapage au changement de monde ou de Pins, drapeau de réexport, réactivation dans les réglages) est extrait dans un seul helper. Les spécificités de chaque Map Mod restent dans leur paquet. Comportement inchangé.

**Blocked by:** aucun

**Status:** done

- [x] « Tout » et « Aucun » laissent les biomes, les slime chunks et le spawn du monde inchangés (test)
- [x] Le test de course lifting contre piliers vérifie le chemin gagnant, sans seuil de temps
- [x] Priorité des threads du Crack choisie, justifiée et mesurée sous charge ; drapeau JVM des GameTests retiré ou gardé avec sa raison
- [x] Rattrapage des Waypoints factorisé, comportement inchangé (tests JUnit et GameTests client avec JourneyMap, sans JourneyMap, avec Xaero's)
- [x] `./gradlew build`, `:fabric:runClientGameTest`, `:fabric:runClientGameTest -PwithoutJourneyMap` et `:fabric:runXaeroClientGameTest` passent

## Comments

**Fait (branche `ticket-23-review-polish`).**

- **Story 18, Tout / Aucun** : `Layer.featureKindsIn(dimension)` (les Layers des Feature Kinds, ordre de la barre). `LayerSidebar.setAll` n'agit que sur eux : les biomes, les slime chunks et le spawn du monde gardent leur état. Infobulles en_us et fr_fr ajustées. Tests : `LayerTest.selectAllActsOnTheFeatureKindsOfTheDimensionOnly` (rouge à la compilation, puis vert) et `SeedMapScreenClientGameTest` : l'état de ces trois Layers est le même avant, après « Aucun » et après « Tout », et « Tout » affiche chaque Feature Kind.
- **Test de course lifting contre piliers** : `CrackProgress.path()` (`NONE`, `LIFTING`, `PILLARS`) dit quel chemin a trouvé les Structure Seeds. Le test vérifie `LIFTING` au lieu de « moins de 5 s » ; le test des piliers vérifie `PILLARS`, celui du lifting seul `LIFTING`. Le contrôle « le chemin perdant ne calcule plus » reste.
- **Priorité des threads du Crack** (diagnostic) :
  - boucle de mesure : `CrackTest.structuresAndTheHashedSeedGiveExactlyTheWorldSeed` (lifting) avec 16 threads occupés en priorité normale, 16 processeurs logiques ;
  - `MIN_PRIORITY` : délai de 120 s dépassé (3 essais, 16 et 32 threads de charge) ; `NORM_PRIORITY - 1` : 120 s dépassé aussi ; `NORM_PRIORITY` : 2,5 s ; sans charge 1,4 à 1,6 s ;
  - cause : sous Windows, une priorité sous la normale (lowest, below normal) ne passe qu'une fois les threads normaux servis. Linux et macOS ignorent les priorités Java par défaut ;
  - choix : priorité normale, le jeu étant épargné par le nombre borné de workers (la moitié des processeurs, inchangé) ;
  - `-XX:-UseThreadPriorities` reste dans `runGameTest` : les workers de la Seed Map (tuiles, vérifications, recherches du plus proche) sont toujours en priorité minimale et les GameTests de temps s'en servent. Commentaire de `fabric/build.gradle` et CLAUDE.md mis à jour.
- **Rattrapage des Waypoints** : `pin.WaypointCatchUp` (common) porte la logique commune ; `compat.WaypointCatchUps` (fabric) l'enregistre au tick et aux réglages. `XaeroCompat` ne dit que son conteneur de monde, `JourneyMapCompat` que son chemin de données. Comparaison par `equals` : `MinimapWorldRootContainer` n'en redéfinit pas (vérifié avec `javap`), donc l'identité de Xaero's est gardée. `WaypointCatchUpTest` (5 tests : nouveau monde, autres Pins, réactivation, Map Mod injoignable, Map Mod désactivé) ; une mutation (oubli de la réactivation) le fait échouer.
- **En plus** : `CrackTest.theSeedCandidatesFeedSeedResolutionAsTheCrackSeedSource` a échoué une fois dans `build` (`DirectoryNotEmptyException` au nettoyage de `@TempDir`) : le statut CONFIRMED est publié avant que le thread du Crack écrive le Seed Profile. Le test attend maintenant l'enregistrement.
- **Vérifié** : `./gradlew build` (201 tests JUnit, 1 ignoré `SEEDATLAS_BENCHMARK`, 0 échec ; 21 GameTests serveur passés), `./gradlew :fabric:runClientGameTest` (avec JourneyMap), `./gradlew :fabric:runClientGameTest -PwithoutJourneyMap` et `./gradlew :fabric:runXaeroClientGameTest` passent.
- **Limites et risques** :
  - en jeu, le Crack prend désormais sa part de CPU même quand la machine est chargée : la moitié des processeurs au plus, à priorité égale avec le jeu ;
  - les workers de la Seed Map restent en priorité minimale : sur une machine très chargée, les tuiles peuvent tarder (hors périmètre).
