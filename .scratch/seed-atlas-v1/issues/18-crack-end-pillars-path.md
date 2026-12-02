# 18: Crack par les End Pillars

**What to build:**
- Quand le joueur voit l'île centrale de l'End, la hauteur des 10 piliers d'obsidienne est relevée.
- Elle donne la pillar seed, puis la Structure Seed par la force brute 2^32 (chemin STRUCTURES de SeedcrackerX) dès qu'environ 32 bits de structures régionales sont connus.
- Ce chemin rapide s'ajoute au lifting.

**Blocked by:** 16

**Status:** done

- [x] Test à réponse connue : les hauteurs de piliers d'une seed fixe redonnent la pillar seed ; piliers plus structures redonnent la World Seed
- [x] Le calcul 2^32 est parallèle, annulable, et sa durée est mesurée et notée

## Comments

**Fait (branche `ticket-18-end-pillars`).**

- **Interface (`common`, `dev.zeffut.seedatlas.crack`)** :
  - `PillarObservation(heights)` : hauteurs du bedrock au sommet des 10 piliers, dans l'ordre des spikes vanilla. Seules les dix hauteurs 76, 79… 103, chacune une fois, sont acceptées. `pillarSeeds()` cherche sur 2^16.
  - `Crack.observe(PillarObservation)` (seuls les premiers piliers comptent) et `CrackSession.observe(PillarObservation)`, `pillarsSeen()`.
  - `CrackProgress` : `pillarsSeen`, `pillarSeeds`, `baseBits()` (lifting + filtres), `enoughBits()`, `PILLAR_BITS_NEEDED = 32`.
  - Nouvel indice `FIND_ANY_STRUCTURES` (piliers vus, moins de 32 bits) et nouveau jalon `PILLARS`. `ENOUGH_BITS` vaut aussi pour piliers + 32 bits. `FIND_STRUCTURES` mentionne l'île centrale de l'End.
- **Porté de SeedcrackerX** (`Pillars.java`, en-tête MIT, `THIRD_PARTY_NOTICES.md`) :
  - `PillarData` et `pokePillars` : pillar seed par force brute 2^16 ;
  - `timeMachine` : état du LCG après `nextLong()` = 32 bits essayés + pillar seed en bits 16-31, remonté de deux pas, puis XOR du multiplicateur ;
  - `pokeStructures` : 2^32 essais par pillar seed, chacun testé par `testStart` de toutes les Observations, filtres compris ;
  - comptage `getBaseBits` / `getWantedBits` (32) ;
  - filtre par pillar seed de `pokeStructureReduce`, appliqué aussi aux Structure Seeds venues du lifting.
  - Finder : `EndPillarsFinder` (fabric, MIT). Il lit les dix colonnes du sommet (bedrock entre 76 et 103) au lieu de fouiller chaque chunk de pilier.
- **Règle vanilla 26.3 vérifiée** :
  - `EndSpikeFeature` (renommée depuis `SpikeFeature`) met en cache les spikes sous la clé `RandomSource(seed).nextLong() & 0xFFFF`.
  - `Util.toShuffledList` fait un Fisher-Yates sur le même LCG que `Collections.shuffle`. La hauteur vaut `76 + 3·index` et le bedrock est posé sous le cristal, en (centre, hauteur).
  - Test JUnit `PillarObservationTest` : 5 seeds passées par le vrai `EndSpikeFeature.getSpikesForLevel`. On retrouve la clé vanilla, égale à `PillarSeed.fromStructureSeed`.
- **Course des chemins** :
  - Dès que piliers et 32 bits de base sont là, le chemin des piliers tourne sur un thread « pillars » du Crack.
  - Le lifting tourne sur le coordinateur dès ses 40 bits, et redémarre si d'autres structures de lifting arrivent.
  - Les deux partagent le pool borné, et le premier qui finit arrête l'autre.
  - Les 2^32 sont soumis par lots de 2^28 : les tâches d'un lifting concurrent ne font la queue que derrière un lot (< 1 s).
  - Annulation testée tous les 2^16 essais.
- **Persistance** :
  - Seed Profile : `crack.pillars` = tableau des 10 hauteurs.
  - Une forme illisible est ignorée à la lecture et conservée telle quelle à l'écriture. `reset` oublie les piliers.
- **Statut** : une ligne « Piliers de l'End : pillar seed N ; bits des structures X / 32 », « pas encore vus » ou « aucune pillar seed », plus un message de chat au relevé des piliers (en_us, fr_fr).
- **Mesures** (16 threads logiques) :
  - 2^32 pour une pillar seed : 6,8 à 7,5 s avec 8 workers ; 20,8 s avec un seul worker (`SEEDATLAS_BENCHMARK=1`).
  - GameTest à réponse connue, avec quatre Cracks en parallèle sur la machine : 33 s par seed.
  - Avec 4 structures (35,6 à 36,7 bits), il reste 10 à 122 Structure Seeds ; la Hashed Seed donne la World Seed exacte.
- **Tests** :
  - `PillarObservationTest` ;
  - `CrackTest` : piliers + 4 structures sous 40 bits → seed exacte ; piliers faux → FAILED ; annulation pendant les 2^32 (plus aucun thread actif 500 ms après) ; le lifting gagne la course quand il finit avant ;
  - `CrackSessionTest` (relevé unique, persistance, reconnexion, indices, jalons, reset et pause) ;
  - `SeedProfilesTest` ;
  - GameTests `EndPillarsFinderGameTest` (îles bâties par `EndSpikeFeature#place` pour 2 seeds, aucun faux positif : bedrock manquant, sol nu, finders Overworld sur les piliers) et `CrackKnownAnswerGameTest` (piliers + vrais starts ProtoChunk → World Seed exacte, 2 seeds).
  - `CrackPillarsClientGameTest` : serveur dédié, seed 8675309.
    - Le joueur va sur l'île centrale de l'End : piliers relevés en 1,4 s, pillar seed 29792. Ils sont gardés à la reconnexion.
    - Quatre structures de lifting (36,7 bits < 40) suffisent : seed Confirmed, source CRACK, 9,7 s après la dernière visite. Test en 30 s.
- **Vérifié** : `./gradlew build` (JUnit + GameTests) et `./gradlew :fabric:runClientGameTest` (6 tests client, 1 min 43 s) passent.
- **Limites et risques** :
  - Il faut les dix sommets dans des chunks chargés. Le joueur doit être sur ou près de l'île centrale, avec une distance de vue d'au moins 3 chunks autour de l'origine.
  - Un bedrock retiré par un serveur moddé ou en créatif empêche le relevé, sans fausse Observation.
  - Seuls les premiers piliers sont gardés : `reset` est la sortie si un serveur moddé falsifie les hauteurs.
  - Les bits « nominaux » surestiment l'information : avec ~36 bits, 10 à 122 Structure Seeds restent avant la Hashed Seed (le plafond de 1000 n'est pas atteint).
  - Une course piliers / lifting partage les workers : sur un seul worker, compter environ 20 s par pillar seed.
  - Sans Hashed Seed, le Crack s'arrête à la Structure Seed (ticket 19).
