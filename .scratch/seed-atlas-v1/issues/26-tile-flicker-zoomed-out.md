# 26: Tuiles qui clignotent sur la Seed Map dézoomée

**What to build:**
- Rapport du jeu (Minecraft 26.3, échelle de GUI 2, carte d'environ 1030 × 890 pixels GUI) : la Seed Map dézoomée loin (biomes et des centaines d'icônes de Features) ne se stabilise jamais. Des blocs entiers de tuiles, surtout au centre (calculés en premier), deviennent le fond sombre (seules les icônes restent), réapparaissent, puis d'autres disparaissent. Pas d'erreur dans le log, icônes non touchées.
- Une fois remplie, la vue garde toutes ses tuiles, quelle que soit la taille de la fenêtre et le zoom, sans recalcul.
- Même vérification pour le cache des Features à ce zoom.
- Mémoire bornée et chiffrée.

**Blocked by:** aucun

**Status:** done

- [x] Cause trouvée avec une boucle de reproduction rouge (JUnit et GameTest client)
- [x] Les tuiles à l'écran ne sont jamais évincées ; la vue se remplit et reste remplie (tests)
- [x] Le cache des Features ne s'emballe pas non plus quand la vue demande plus que sa capacité (test)
- [x] Borne mémoire documentée
- [x] `./gradlew build` et `./gradlew :fabric:runClientGameTest` passent

## Comments

**Fait (branche `ticket-26-tile-flicker`).**

- **Cause** : le Tile Cache des biomes est un LRU de `TILE_CAPACITY = 256` tuiles. Une tuile fait 128 échantillons de côté et le pas d'échantillonnage est la plus grande puissance de deux sous les blocs par pixel réel : une tuile occupe donc entre 64 et 128 pixels réels. Dès que la vue en montre plus de 256, chaque tuile qui arrive évince la plus ancienne, c'est-à-dire une tuile à l'écran (le centre, calculé en premier). Elle redevient « pas prête » : `TileTextures` libère sa texture en fin de frame (non dessinée), la case est peinte sombre, la tuile est redemandée, recalculée, et évince à son tour une autre tuile visible. Le cycle ne s'arrête jamais.
- **Chiffres** (tuiles visibles, calculées comme `SeedMapScreen.drawTiles`) :
  - carte 1030 × 890 GUI à l'échelle 2 (le rapport) : 252 tuiles au dézoom maximal (512 blocs/pixel), mais jusqu'à **957** à 31,6 blocs/pixel, là où les icônes de Features sont encore dessinées (≤ 32 blocs/pixel) ;
  - 1920 × 1080 à l'échelle 1 : 558 au dézoom maximal, 558 au pire ;
  - 1920 × 1080 à l'échelle 2 (960 × 540 GUI) : 160 au dézoom maximal, 558 au pire ;
  - 3840 × 2160 à l'échelle 1 : 2 074 au dézoom maximal, 2 100 au pire.
- **Features** : la vue demande jusqu'à 1 024 régions × les Feature Kinds montrés. Pire cas mesuré : 16 384 paires (1080p, 11 blocs/pixel) et **17 408** en 4K (5,5 blocs/pixel), au-delà de `FEATURE_CAPACITY = 16384` : même emballement possible.
- **Hypothèses écartées** : pas d'échantillonnage changeant d'une frame à l'autre (`sampleStepFor` ne dépend que du zoom) ; budget d'upload de `TileTextures` (une tuile sautée n'a pas encore de texture, rien n'est libéré à tort) ; accès concurrent (`ready` toujours sous verrou) ; ordre d'accès (`get` touche bien l'entrée).
- **Boucles de reproduction (rouges avant, vertes après)** :
  - `SeedMapTest.everyTileOfALargeZoomedOutViewStaysReadyOnceDrawn` : la vue du rapport (1030 × 890, échelle 2, 31,6 blocs/pixel, 896 tuiles centrées sur 0, 0) par la façade `SeedMap`. Avant : jamais plus de **256/896** tuiles prêtes après 90 s. Après : 896/896 en 7,8 s, puis 30 frames sans perte ;
  - `SeedMapFeaturesTest.theFeaturesOfAViewWantingMoreThanTheCapacityStayOnceComputed` : plus de `FEATURE_CAPACITY` paires (source factice). Avant : jamais stabilisé en 30 s. Après : stabilisé en 0,5 s, aucun recalcul sur 5 frames ;
  - `TileCacheTest` (2 tests) : une vue de 20 tuiles pour une capacité de 8 se remplit et reste remplie sans recalcul (avant : 8/20) ; les tuiles qui ne sont plus voulues sont évincées en premier et le cache redescend à sa capacité ;
  - `ZoomedOutSeedMapClientGameTest` (vrai client, fenêtre 2060 × 1780, échelle 2, 12 crans de molette soit 29,1 blocs/pixel) : compte les pixels sombres (fond ou tuile en attente) de la zone de carte. Avant : 21 % de pixels de biome au bout de 30 s, trou sombre au centre entouré d'un anneau de tuiles (la capture du rapport). Après : rempli en 70 ticks, puis **0,000 %** de pixels sombres sur 10 captures consécutives.
- **Correction** : `TileCache.retainOnly(wanted)` nomme les tuiles voulues (celles de l'écran) ; elles ne sont jamais évincées. La capacité borne les tuiles gardées en plus d'elles : l'éviction LRU ne touche que les tuiles non voulues, les moins récemment utilisées d'abord. La Seed Map le passait déjà chaque frame pour les tuiles, les estimations, les vérifications et les slime chunks : les quatre caches en profitent sans autre changement. `SeedMapScreen.removed()` libère la vue (et annule le travail en file) à la fermeture de l'écran, pour que la mémoire redescende à la capacité.
- **Borne mémoire** : tuiles gardées ≤ max(256, tuiles à l'écran), environ 130 Ko chacune (64 Ko de biomes + 64 Ko de couleurs par palette). Soit environ 125 Mo au pire pour la fenêtre du rapport, 73 Mo en 1080p, 280 Mo en 4K à l'échelle 1, uniquement pendant que l'écran est ouvert. Features : ≤ max(16 384, paires de la vue) par étape, soit au plus 17 408 listes de quelques Features.
- **Vérifié** : `./gradlew build` (226 tests JUnit, 1 ignoré `SEEDATLAS_BENCHMARK`, 0 échec ; 21 GameTests serveur passés) et `./gradlew :fabric:runClientGameTest` (toute la suite, avec JourneyMap) passent ; dans cette suite, la vue dézoomée est remplie en 70 ticks puis 0,000 % de pixels sombres sur les 10 captures. Captures : `fabric/build/run/clientGameTest/screenshots/*zoomed_out_settled.png` (après correction) ; la capture rouge `*zoomed_out_filling.png` vient d'une exécution sans la correction.
- **Limites et risques** :
  - en 4K à l'échelle 1, la vue la plus large garde ~280 Mo de tuiles en mémoire tant que la carte est ouverte (le prix de ne pas clignoter ; un pas d'échantillonnage plus grossier diviserait le nombre de tuiles mais baisserait la résolution, hors périmètre) ;
  - au changement de zoom qui change le pas, les tuiles du nouveau pas arrivent progressivement (cases sombres le temps du calcul, comportement inchangé) ; le budget de 8 uploads par frame étale l'affichage de ~900 tuiles sur ~2 s après un changement de palette (inchangé) ;
  - l'éviction parcourt le LRU à chaque tuile calculée tant que la vue dépasse la capacité (≤ 17 408 entrées pour les Features), sous le verrou : négligeable mesuré dans les tests, à surveiller.
