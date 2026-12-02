# 15: Cœur du Crack — chemin lifting et Hashed Seed

**What to build:**
- Le module Crack dans `common`, porté de SeedcrackerX (ADR-0006), sans Minecraft côté interface.
- En entrée : des Observations de structures (Feature Kind, position du chunk) et la Hashed Seed.
- En sortie :
  - la progression : bits collectés vers le seuil de 40 bits du lifting, nombre de candidats ;
  - des Seed Candidates poussées dans Seed Resolution par le port générique des Seed Sources.
- Le chemin couvert dans ce ticket :
  - lifting avec desert pyramid, jungle pyramid, swamp hut, igloo et shipwreck ;
  - réduction des candidats ;
  - 16 bits hauts via la Hashed Seed.
- Le calcul tourne sur un pool de threads de fond borné et peut être annulé.
- Dépendances : `mc_math`, `mc_seed`, `mc_core` et `mc_feature` (MIT, commits identiques à SeedcrackerX), en Jar-in-Jar dans `fabric`. En-têtes de licence et attribution dans `THIRD_PARTY_NOTICES.md`.
- Aucun code de base de données ni aucune requête réseau.

**Blocked by:** 04

**Status:** done

- [x] Test à réponse connue : pour 2 World Seeds fixes, les positions des 5 types de structures générées par le serveur vanilla 26.3 (harnais GameTest) sont données au Crack, qui retrouve exactement la World Seed avec la Hashed Seed calculée par la fonction vanilla
- [x] Test : les salts et paramètres de placement des libs SeedFinding sont identiques à ceux de vanilla 26.3 pour chaque structure utilisée ; tout écart est corrigé localement
- [x] Test : avec trop peu d'Observations, le Crack signale « données insuffisantes » sans boucler ni bloquer
- [x] Le calcul complet tourne hors du thread client et respecte une annulation

## Comments

**Interface (`common`, package `dev.zeffut.seedatlas.crack`, sans type Minecraft) :**
- `Crack.start(Consumer<List<Long>> seedCandidates)` (ou `start(listener, workerThreads)`) ; `observe(StructureObservation)`, `hashedSeed(long)`, `progress()`, `cancel()`, `close()`.
- `StructureObservation(Kind, chunkX, chunkZ)` : `Kind` = desert pyramid, jungle pyramid, swamp hut, igloo, shipwreck ; le chunk est le chunk de départ de la structure. `Kind#placement()` expose le `RegionPlacement` (spacing, separation, salt) supposé.
- `CrackProgress(state, liftingBits, observations, structureSeedCandidates, worldSeedCandidates)`, seuil `LIFTING_BITS_NEEDED = 40` ; `CrackState` : `NEED_MORE_DATA`, `RUNNING`, `FOUND`, `FAILED`, `CANCELLED`.
- Branchement prévu pour le ticket 16 : `Crack.start(seeds -> resolution.propose(SeedSource.CRACK, seeds))` (testé dans `CrackTest`).

**Porté de SeedcrackerX (`Lifting.java`, en-tête MIT) :** `pokeLifting` (19 bits bas filtrés par les offsets modulo 4, puis 2^29 bits hauts par survivant), `pokeStructureReduce` sans piliers (les structures arrivées après le lifting réduisent les Structure Seeds au lieu de relancer le lifting), la branche Hashed Seed de `pokeBiomes` (`WorldSeed.fromHash`), le comptage de bits de `DataStorage` et le plafond de 1000 Structure Seeds avant d'essayer la Hashed Seed. **Abandonné :** chat, config, GUI, `Database` et soumissions, finders, piliers, biomes, décorateurs, `ScheduledSet` (un ensemble d'Observations sous verrou suffit). Les streams parallèles deviennent des tâches par plages sur un pool borné, qui testent un drapeau d'annulation tous les 2^16 seeds.

**Threads :** un coordinateur et un pool fixe de `processeurs / 2` threads démons de priorité minimale par Crack. Les entrées rendent la main tout de suite (moins de 100 ms mesurés par le test). `cancel()` arrête le calcul en quelques ms (test : plus aucun thread du Crack actif 500 ms après) ; l'entrée suivante relance, et un lifting annulé repart de zéro.

**Dépendances :** `maven.seedfinding.com` répond 502 et JitPack n'a aucun build de ces commits. Les libs sont donc compilées depuis leurs sources GitHub aux commits exacts de SeedcrackerX (`seedfinding/`, empreinte SHA-256 des sources vérifiée), en `implementation` dans `common` et `include` dans `fabric`. Le jar du mod contient bien `META-INF/jars/mc_{math,seed,core,feature}-<commit>.jar` (vérifié). `mc_noise`, `mc_biome` et `mc_terrain` ne servent qu'à compiler `mc_feature` et ne sont pas livrées ; les classes utilisées par le Crack se chargent sans elles (tests).

**Salts :** les placements de `mc_feature` (`MCVersion.latest()`, soit 1.21.3) sont identiques au registre `structure_set` de vanilla 26.3 pour les 5 structures : spacing 32, separation 8, salts 14357617 à 14357620 ; shipwreck 24/4, salt 165745295 ; spread linéaire, fréquence 1, sans zone d'exclusion. Aucune correction locale n'a été nécessaire.

**Mesures (16 threads logiques, 8 workers) :** filtre des 19 bits bas en moins de 0,1 s, puis environ 0,7 s par survivant pour les 2^29 bits hauts. 10 structures donnent la World Seed en 1,2 s environ. Dans la GameTest, 15 structures réellement générées et deux Cracks en parallèle la donnent en 3,6 à 4,4 s. Avec un seul worker, compter environ 5 s par survivant.

**Limites :**
- Les 40 bits « nominaux » surestiment l'information : 5 structures (45 bits) laissent environ 5000 Structure Seeds (test), et 15 structures proches de l'origine en laissent 3 à 13. Au-delà de 1000, le Crack reste en `NEED_MORE_DATA` et attend d'autres structures, qui réduisent à bas coût. Le ticket 16 devra inviter le joueur à en relever davantage.
- `FAILED` est définitif tant que les Observations restent les mêmes : une Observation fausse empoisonne le lifting, et le reset du ticket 16 devra repartir de zéro.
- Sans Hashed Seed, le Crack s'arrête à la Structure Seed (ticket 19).
