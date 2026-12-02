# 19: Crack sans Hashed Seed fiable (optionnel)

**What to build:**
- Pour les serveurs qui falsifient la Hashed Seed, les 16 bits hauts sont retrouvés autrement :
  - d'abord par la vérification des biomes observés avec le World Model (Seed Resolution) sur les 2^16 extensions de la Structure Seed ;
  - en option par un filtre de décorateurs 1.18+ (dungeons, avec un portage de Xoroshiro).
- Le panneau de statut explique ce cas.

**Blocked by:** 16

**Status:** done

- [x] Test : Structure Seed connue, Hashed Seed fausse et biomes observés → la World Seed exacte est retrouvée
- [x] Mesure du temps de la vérification 2^16 avec le World Model

## Comments

2026-12-02, triage : passé en `ready-for-agent`. Périmètre retenu : la vérification par les biomes observés (World Model) sur les 2^16 extensions de chaque Structure Seed restante. Le filtre de décorateurs (dungeons, portage de Xoroshiro) est hors périmètre : coût élevé pour un gain marginal. Si besoin, il fera l'objet d'un ticket séparé.

**Fait (branche `ticket-19-crack-without-hashed-seed`).**

- **Interface** :
  - `world.OverworldBiomes.of(worldSeed).biomeAt(x, y, z)` : les biomes de l'Overworld seuls. `RandomState` vanilla, dont seul le climate sampler est compilé, sur les registres partagés de `VanillaWorldgen`. Mêmes biomes que `WorldModel.biomeAt` (test sur 8 seeds × 40 points, construit sur 4 threads).
  - `crack.BiomeCheck` (`snapshot()` → `Snapshot.observations()`, `fits(worldSeed)`) : sans type Minecraft. Fourni par `SeedResolution.biomeCheck()`, qui reprend les mêmes Observations et la même règle que son verdict (au moins 16, au plus 10 % d'écarts).
  - `Crack.start(listener, workers, biomeCheck)`, `Crack.biomesChanged()`, `CrackSession.open(..., workers, biomeCheck)`, `CrackSession.biomesChanged()`.
  - `CrackProgress.biomeChecked` / `biomeToCheck` / `biomeCheckRunning()`. Indices `FIND_BIOMES` et `BIOME_CHECK`. Ligne de statut « Vérification des biomes : x / 65536 × n » (en_us, fr_fr).
- **Comportement du Crack** : la Structure Seed connue, au plus 1000 restantes :
  - une Hashed Seed qui donne une World Seed : FOUND, comme avant ;
  - une Hashed Seed qui n'en donne aucune (falsifiée), ou pas de Hashed Seed : vérification des biomes ;
  - sans `BiomeCheck`, l'ancien comportement reste : FAILED, ou attente de la Hashed Seed.
- **Vérification des biomes** (`UpperBits`) :
  - les 2^16 extensions de chaque Structure Seed, par tâches de 1024 sur le pool borné du Crack, annulation testée à chaque seed ;
  - par seed, `OverworldBiomes` puis les Observations, la plus rare d'abord puis un biome après l'autre ; arrêt dès que les écarts dépassent 10 % (rejet précoce) ;
  - une seule survivante : FOUND, proposée par `SeedSource.CRACK` ; aucune : FAILED ; plusieurs : NEED_MORE_DATA, indice « biomes à relever » ;
  - à chaque nouvelle Observation de biome, seules les survivantes sont revérifiées, ce qui est quasi gratuit. Une vérification en cours repart quand des structures arrivent, car elles réduisent les Structure Seeds pour presque rien. Sinon, un démarrage à 492 Structure Seeds coûtait plusieurs minutes (vu dans le GameTest client) ;
  - la Hashed Seed n'est essayée qu'une fois par couple (Hashed Seed, Structure Seeds).
- **Seed Resolution, sémantique (ADR-0003 complété)** : la table existante s'applique telle quelle au résultat. La World Seed est **Candidate « Hashed Seed falsifiée »** si une Hashed Seed a été reçue, et **Confirmed** si aucune ne l'a été. Une Hashed Seed fausse ne confirme jamais : les salts du serveur peuvent être faux aussi. Comme le Crack et Seed Resolution partagent Observations et tolérance, le verdict des biomes concorde.
- **Observations de biomes** : `observeBiome` renvoie si l'Observation est gardée. Au-delà de 64, une Observation d'un biome moins vu que le plus fréquent remplace la plus ancienne de ce dernier (diversité). `BiomeObserver` continue au-delà de 64 tant que la seed n'est pas Confirmed (ensemble « échantillonnés » borné à 16 384) et prévient le Crack (`SeedSession.biomeObserved`).
- **Choix mesuré du coût par seed** (un thread) :
  - `WorldModel.create` : 1,4 ms ;
  - `RandomState.create` + climate sampler : 95 µs (retenu) ;
  - compilateur de density functions câblé à la main, sans les bruits de surface : 73 µs. Écarté : il recopie le câblage privé de `RandomState` pour un quart de gain ;
  - un biome : environ 5 µs.
- **Mesures** (Ryzen 7 9800X3D, 16 threads, 32 Observations) :
  - 2^16 World Seeds d'une Structure Seed, médiane de 5 : **1,31 à 1,38 s avec 8 workers**, **6,9 s avec 1 worker** (`SEEDATLAS_BENCHMARK=1`), soit environ 0,1 ms par seed ;
  - GameTest serveur, en parallèle des autres Cracks et lifting compris : 3 Structure Seeds en 39 à 51 s, 13 en 44 à 48 s. Les ticks n'y sont pas limités : un budget de 720 000 ticks a été épuisé sous la charge de `build`. Le test ajoute donc les filtres de l'Overworld, qui laissent 1 Structure Seed (33 à 34 s), et son budget passe à 7,2 M ticks ;
  - GameTest client : seed trouvée pendant les visites, test complet en 27,5 s.
- **Tests** :
  - `OverworldBiomesTest` ;
  - `CrackBiomeCheckTest` : Hashed Seed fausse → seed exacte ; sans Hashed Seed → seed exacte ; trop peu de biomes → attente puis vérification ; annulation (plus aucun thread actif 500 ms après, rien de proposé) ; Seed Resolution → Candidate HASHED_SEED_SPOOFED ou Confirmed ; mesure ; reprise avec les structures arrivées pendant la vérification (78 → 1 Structure Seed) ;
  - `CrackSessionTest` : indices FIND_BIOMES → BIOME_CHECK → DONE ;
  - `SeedResolutionTest` : diversité des Observations une fois pleines ;
  - GameTests `CrackKnownAnswerGameTest.biomesCrack*` : vrais starts ProtoChunk (lifting et filtres) et 32 biomes de la vraie étape BIOMES du serveur. Seed 8675309 avec une Hashed Seed fausse → Candidate falsifiée ; seed −4530634556500121041 sans Hashed Seed → Confirmed ; World Seed exacte dans les deux cas ;
  - `CrackSpoofedHashedSeedClientGameTest` : serveur dédié, seed 8675309. Un mixin du source set gametest (`SpoofedHashedSeedMixin`, jamais dans le jar) altère la Hashed Seed des paquets Login et Respawn avant Seed Atlas. Après 8 visites, Candidate « Hashed Seed falsifiée », source CRACK, 48 biomes et 0 écart, Seed Map dessinée.
- **Vérifié** : `./gradlew build` (JUnit + GameTests) et `./gradlew :fabric:runClientGameTest` (7 tests client) passent.
- **Limites et risques** :
  - coût linéaire en Structure Seeds : jusqu'à 1000 × 1,3 s, soit environ 22 min sur 8 workers dans le pire cas ; en jeu, de nouvelles structures relancent la vérification sur moins de seeds ;
  - des biomes très uniformes (16 Observations dans une même plaine) peuvent laisser plusieurs survivantes : le Crack attend des biomes plus variés ;
  - les Observations sont prises à y = 64, au centre du chunk ; un serveur à génération moddée fait échouer la vérification (FAILED, `/seedatlas crack reset`) ;
  - le seuil de couverture de la carte est abaissé à 15 % dans le GameTest client : le panneau de statut, avec l'avertissement et les lignes du Crack, en masque une grande partie (capture vérifiée à l'œil).

