# 06: Layers des structures de l'Overworld

**What to build:**
- La Seed Map affiche, sous forme d'icônes, les Features prédites des Feature Kinds de l'Overworld listés dans la spec (village… trial chamber, sans stronghold).
- La viabilité de chaque structure est vérifiée par son biome, comme en vanilla.
- Une barre latérale permet de basculer chaque Layer, avec tout cocher / tout décocher. Le survol d'une icône indique son type et ses coordonnées.
- Le World Model expose « Features d'un Kind dans une région ».

**Blocked by:** 03

**Status:** ready-for-agent

- [x] Test à réponse connue : pour 2 seeds fixes, les villages, ancient cities, trial chambers et monuments prédits dans une région correspondent aux structures réellement générées
- [x] Les Layers désactivés ne sont pas calculés
- [ ] Vérification manuelle en jeu : ≥ 3 structures prédites visitées et présentes

## Comments

**Livré (branche `ticket-06-overworld-structures`) :**
- World Model (`common/world`) : `FeatureKind` (16 kinds de l'Overworld, un par structure set vanilla, sans stronghold), `Feature(kind, structure, chunkX, chunkZ, blockX, blockZ, checked)` avec `variant()` (ex. `village_desert`), `FeatureRegion` (32 × 32 chunks, `ofChunk`, `covering`). `WorldModel.predictFeatures(kind, region)` estime (placement + biome à la hauteur de départ habituelle, ordre pondéré du set comme le jeu) ; `WorldModel.features(kind, region)` vérifie avec `Structure#generate`. Une Feature appartient à la région de son chunk de départ.
- Vérification côté client : `VanillaWorldgen.templates()` construit un `StructureTemplateManager` sur le data pack vanilla du jar (détails et chiffres dans ADR-0002, section « Structures côté client »).
- Seed Map (`common/map`) : `SeedMap.features(régions, kinds)` → `FeatureView(features, waiting, unchecked)`, sans jamais calculer sur le thread appelant ; estimations sur le pool des tuiles, vérifications sur un pool à part de même taille ; cache LRU par (kind, région) pour chaque étape ; le travail en file d'un kind ou d'une région qui n'est plus demandé est abandonné. `TileCache` devient `TileCache<K, T>` et gagne `peek`.
- Layers : un `Layer` par Feature Kind après `BIOMES`. Affichés par défaut : biomes, villages, avant-postes, temples (désert, jungle), cabanes, igloos, épaves, trésors, monuments, manoirs, ancient cities, trail ruins, trial chambers. Masqués par défaut : mines, ruines sous-marines, portails en ruine (si denses qu'ils couvriraient le reste). Chacun a son réglage `layer.<id>.default`.
- Interface (`fabric/map`) : barre latérale à droite de l'onglet Carte (`LayerSidebar`) : une ligne par Layer (case, icône, nom ; widget atteignable au clavier, lu « Villages : ON »), Tout / Aucun (Feature Kinds seulement), bouton » pour la replier (« Layers » la rouvre), défilement à la molette avec flèches ▲▼. Ce sont des bascules de session ; l'onglet Réglages garde les défauts, sur deux colonnes dans une section « Layers affichés à l'ouverture » placée après Commandes, et défile à la molette.
- Icônes 16 × 16 dessinées pour Seed Atlas (`assets/seedatlas/textures/feature/<id>.png`), rien de repris d'un autre outil (ADR-0005). Une Feature estimée est dessinée en transparence, pleine une fois vérifiée ; celles que la vérification rejette disparaissent. Survol : type (et variante quand elle a un nom : « Village (désert) »), coordonnées, « Estimée, vérification en cours… » tant qu'elle ne l'est pas. Le panneau d'état indique l'avancement (« Structures : estimation / vérification, N restantes… »).
- Désencombrement : aucune Feature au-delà de 32 blocs par pixel d'interface (« Zoomez pour voir les structures. ») ; un kind n'est dessiné que si ses Features sont d'habitude à 16 px ou plus les unes des autres (`FeatureKind.typicalSpacing()`), sa ligne est alors grisée ; au plus 1 024 régions demandées (les plus proches du centre) et 1 500 icônes par image ; pas d'icône sous la barre latérale.
- Traductions en_us et fr_fr.

**Vérifié :**
- Test à réponse connue `FeaturesKnownAnswerGameTest` (dans `./gradlew build`) : seeds 8675309 et −4530634556500121041, 4 096 × 4 096 blocs, les 16 kinds, contre l'étape STRUCTURE_STARTS du serveur (ProtoChunk, preset normal, templates du serveur) : 501 et 412 starts, 0 manquant, 0 en trop, villages, ancient cities, trial chambers et monuments compris. Estimation seule (kind et chunk) : 4 manquants / 9 en trop, puis 4 / 10, soit environ 97 % de justes.
- JUnit : `FeatureRegionTest` (calcul des régions), `SeedMapFeaturesTest` (un Layer masqué n'est jamais calculé, estimation affichée puis remplacée par la vérification qui retire les rejetées, une région calculée une fois puis servie du cache, masquer un Layer abandonne son travail en file), `SettingsTest` (défauts de chaque Layer, une ligne par Feature Kind dans le fichier).
- `./gradlew :fabric:runClientGameTest` vert. `SeedMapScreenClientGameTest` mesure les temps à l'ouverture, puis clique Aucun (plus rien de demandé, biomes intacts), Mines (seules des mines), Tout (au moins 3 kinds, contours d'icônes sur la carte). Capture : `fabric/build/run/clientGameTest/screenshots/0004_seed_map_features.png`. Les mesures de couverture des biomes des tests existants excluent la barre latérale.
- Temps sur la machine de l'ADR-0002 : en jeu, premières icônes 0,3 à 0,4 s après la touche, tout vérifié en 0,55 à 0,75 s sur trois exécutions (vue 427 × 240 px d'interface, fenêtre de test). `FeatureViewTimingGameTest` (fenêtre 640 × 360 px d'interface) : à 2 blocs/px, 9 ms et 0,34 s ; à 8, 12 ms et 1,2 s ; à 16, 13 ms et 4,0 s.

**Reste manuel :**
- Visiter en jeu au moins 3 structures prédites : pas fait (critère non coché). À faire dans un monde solo normal : ouvrir la carte, survoler une icône pleine (vérifiée), aller aux coordonnées, constater la structure ; le test à réponse connue couvre déjà la même chose contre la génération du serveur.
- Relecture visuelle à d'autres échelles d'interface : la barre latérale fait 128 px de large, ce qui laisse peu de carte à l'échelle 4 dans une petite fenêtre (on peut la replier).
