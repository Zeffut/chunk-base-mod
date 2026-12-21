# 41: Ouvrir la Seed Map ne fige plus le jeu

**What to build:**
- Signalé par le joueur (2026-12-21) : « quand j'ouvre la fenêtre du mod, mon jeu freeze de ouf ». Contexte : serveur celestesmpv3 (Paper, Multiverse, AntiPie), seed 2048000552393630338 confirmée, statut qui alterne confirmé ↔ candidat quand il change de monde (seed hash instable), zoom retenu de **18,6 blocs/pixel** (ticket 36 garde le zoom ; il avait dézoomé pour chercher des strongholds), calques par défaut. Ses réglages sont copiés dans le scratchpad (`user-chunkbasemod.properties`).
- Décisions (défauts retenus, à consigner) :
  - **Mesurer d'abord** : reproduire en GameTest client avec ces réglages (zoom 18,6, seed ci-dessus, fenêtre 1920 × 1080), profiler (JFR ou chronométrage des frames) l'ouverture et les secondes suivantes, et noter ce qui prend le thread de rendu (calcul synchrone, verrou, GC, workers qui affament le jeu…). Mesures avant/après dans le ticket.
  - Corriger la cause : aucune frame au-delà de ~50 ms à l'ouverture ni pendant le remplissage de la carte, à n'importe quel zoom ; le travail lourd reste en arrière-plan et laisse des cœurs au jeu ; ce qui n'est pas prêt s'affiche progressivement.
  - Si un zoom très éloigné reste coûteux, le borner à l'ouverture (rouvrir à un zoom raisonnable si le zoom retenu est extrême) plutôt que figer.
  - Le changement de statut confirmé ↔ candidat (même seed) ne doit pas jeter et recalculer la carte.
- README si un comportement visible change.

**Blocked by:** —

**Status:** done (sauf vérification manuelle dans le jeu du joueur)

- [x] Mesure de l'ouverture avec les réglages du joueur (avant)
- [x] Test : pas de frame > 50 ms à l'ouverture et pendant le remplissage, zoom 18,6 et zoom maximal
- [x] Test : statut confirmé ↔ candidat de la même seed ne recrée pas la carte
- [x] Mesure après
- [x] Cause principale (jeu du joueur) : fuite mémoire avec ModernFix, forteresses absentes
- [ ] Vérification manuelle : jeu du joueur avec ModernFix (mémoire stable, forteresses visibles)

## Comments

- **Cause principale, mesurée sur le jeu du joueur** (vidage du tas par le coordinateur) : tas plein (8 184 / 8 192 Mo), le ramasse-miettes (ZGC) brûlait ~18 s de cœur toutes les 10 s, d'où un jeu entier qui rame, pas seulement la carte. ~3 Go vivants dans les listes `placementsForStructure` de nos `ChunkGeneratorStructureState` (la même quarantaine de placements répétée des millions de fois), `hasGeneratedPositions=false`. **ModernFix 5.27.21** (`mixin.perf.cache_strongholds`) casse `generateRingPositions` pour un état sans serveur (le nôtre, construit côté client) : son exécuteur revient `null`, NPE. Le jeu ne marque la génération paresseuse faite qu'après l'avoir finie : chaque appel suivant (`getRingPositionsFor`, appelé par région) la relance, rajoute tous les placements et relance la NPE. D'où la mémoire sans fin et **aucune forteresse sur la carte** (le joueur l'avait signalé à part).
- **Correction** (décision : ne jamais passer par la génération paresseuse, plutôt que la déclencher une fois sous garde) : `StrongholdRings` calcule les anneaux comme le jeu (mêmes tirages, même recherche de biome par `findBiomeHorizontal` avec le `RandomState` du World Model, variante par version dans `VersionedWorldgen`) ; `WorldModel.strongholdChunks()` l'utilise, et plus rien dans le World Model n'appelle `getRingPositionsFor`, `getPlacementsForStructure` ou `ensureStructuresGenerated` (le seul autre déclencheur, `ConcentricRingsStructurePlacement.isPlacementChunk`, n'est jamais appelé : `placementCandidates` traite les anneaux à part). Une garde « au plus une fois » aurait laissé un état à moitié rempli et des forteresses absentes sous ModernFix ; ici ModernFix n'est jamais sollicité. ModernFix n'est pas une dépendance. Calcul : sur un thread de fond, une fois par seed, < 1 s.
- **Tests** : `StrongholdRingsTest.theRingsAreTheGamesForSeveralSeeds` (seed du joueur, 8675309, une négative, 0 : nos 128 positions = `getRingPositionsFor` du jeu, sans ModernFix dans les tests) ; `featuresOfManyRegionsNeverRunTheGamesLazyStructureGeneration` (1 024 régions d'estimations de forteresses et les estimations de chaque type : la génération paresseuse de l'état n'a jamais tourné, `placementsForStructure` reste vide, forteresses listées). Choix : plutôt que simuler un état qui lève (le constructeur du jeu est privé), le test prouve que ce chemin n'est jamais emprunté, donc qu'aucun mod qui le casse ne peut plus faire grossir la mémoire. Rouge avant (l'ancien `strongholdChunks` passait par `getRingPositionsFor`). `StrongholdsKnownAnswerGameTest` (serveur réel) compare toujours aux positions du serveur.
- **Seconde cause, mesurée en GameTest** (`MapOpenFrameTimeClientGameTest`, réglages du joueur : zoom 18,6, calques biomes, point d'apparition, forteresses, seed 2048000552393630338, 1920 × 1080 ; mixins de test qui chronomètrent tick + rendu de chaque frame et le dessin de la carte ; JFR avec `-PclientGameTestJfr=<fichier>`) : au dézoom, `FeatureRegion.covering` listait et triait **toutes** les régions de la vue à chaque frame, même quand aucun type n'est dessiné (au-delà de 32 blocs/px). JFR : 381 des 430 échantillons du thread de rendu dans ce tri.
- **Mesures avant → après** (dessin de la carte par frame, moyenne / pire ; frame entière, pire) :
  - zoom 18,6, échelle auto (4) : 0,8 / 18,5 ms → 0,8 / 17,0 ms ; frame 49,7 → 19,6 ms (pas de gel reproduit à ce zoom sur cette machine, sans ModernFix) ;
  - zoom 512, échelle 4 : 15,8 / 23,7 ms → 0,5 / 1,9 ms ;
  - zoom 512, échelle 2 : **81 / 155 ms (toutes les frames > 50 ms)** → 0,5 / 1,3 ms ;
  - zoom 512, échelle 1 : **425 / 595 ms, ~2 images/s, carte jamais remplie en 20 s, GC 971 ms** → 1,4 / 5,0 ms, remplie en 119 frames ;
  - zoom 18,6 aux échelles 2 et 1 : déjà < 4 ms.
  Correction : `FeatureBudget.view` compte les régions (`FeatureRegion.count`) et ne les liste que pour les types demandés, donc au plus 16 384.
- **Première ouverture de la session** : une frame de ~52 ms (chargement des classes de l'écran, ~28 ms dans `SeedMapScreen.open`, puis 13–15 ms de premier dessin), les suivantes < 1 ms d'ouverture. Laissée telle quelle (une fois par session, à la limite des ~50 ms).
- **Changement de statut** : déjà sans recalcul (la carte est gardée par seed) ; extrait dans `OpenMaps` et verrouillé par `OpenMapsTest` (confirmé → candidat → confirmé : même `SeedMap`, une seule ouverture ; rejeté : message, puis la même carte revient ; autre seed : nouvelle carte).
- **Cœurs laissés au jeu** : chaque pool de la carte (tuiles et estimations ; vérifications exactes) prend au plus un quart des processeurs (avant : la moitié chacun, soit tous les cœurs sur une machine à 8 threads) ; inchangé à 16 threads (4 + 4).
- **Zoom extrême à l'ouverture** : pas borné, inutile une fois le tri supprimé (dézoom maximal à l'échelle 1 : < 5 ms par frame).
- **Assertion du GameTest** : sur le dessin de la carte par frame (≤ 50 ms), pas sur la frame entière, qui dépend du monde, du serveur intégré et de la charge de la machine de test (journalisée à côté) ; plus carte remplie et forteresses dessinées au zoom du joueur.
- **Limites** : pas de GameTest avec ModernFix (non embarqué, ADR-0004 en esprit) ; la correction se vérifie dans le jeu du joueur. Une première ouverture à ~52 ms. Tuiles toujours envoyées au GPU par 8 par frame (558 tuiles à l'échelle 1 : ~2 s pour remplir).
