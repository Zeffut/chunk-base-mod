# 23: Corrections de la revue de code

**What to build:**
- Story 18 : « Tout » et « Aucun » de la barre des Layers n'agissent que sur les Layers des Feature Kinds. Les biomes, les slime chunks et le spawn du monde gardent leur état.
- Le test `CrackTest.theLiftingStillWinsWhenItFinishesBeforeThePillars` ne dépend plus du temps écoulé : il vérifie que c'est le lifting qui a trouvé les Structure Seeds.
- Les threads du Crack ne sont plus affamés sur une machine chargée : priorité choisie et justifiée, mesure avant et après. Le drapeau `-XX:-UseThreadPriorities` des GameTests serveur est retiré s'il n'est plus nécessaire.
- Le rattrapage des Waypoints commun à Xaero's et JourneyMap (enregistrement si le Map Mod est chargé, tick, rattrapage au changement de monde ou de Pins, drapeau de réexport, réactivation dans les réglages) est extrait dans un seul helper. Les spécificités de chaque Map Mod restent dans leur paquet. Comportement inchangé.

**Blocked by:** aucun

**Status:** ready-for-agent

- [ ] « Tout » et « Aucun » laissent les biomes, les slime chunks et le spawn du monde inchangés (test)
- [ ] Le test de course lifting contre piliers vérifie le chemin gagnant, sans seuil de temps
- [ ] Priorité des threads du Crack choisie, justifiée et mesurée sous charge ; drapeau JVM des GameTests retiré ou gardé avec sa raison
- [ ] Rattrapage des Waypoints factorisé, comportement inchangé (tests JUnit et GameTests client avec JourneyMap, sans JourneyMap, avec Xaero's)
- [ ] `./gradlew build`, `:fabric:runClientGameTest`, `:fabric:runClientGameTest -PwithoutJourneyMap` et `:fabric:runXaeroClientGameTest` passent

## Comments
