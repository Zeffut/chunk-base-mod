# 30: Sélecteurs à recherche et à choix multiple (biomes, structures)

**What to build:**
- Retour du propriétaire : « si je cherche un biome, je peux en chercher que 1 à la fois et je suis obligé de cliquer jusqu'à ce que je trouve le bon biome, c'est vraiment pas pratique ». Aujourd'hui l'outil Biome est un `CycleButton` à faire défiler sur une soixantaine de biomes, qui n'en met qu'un en évidence ; l'outil Plus proche est aussi un `CycleButton` sur les Feature Kinds.
- Un **sélecteur à recherche et à choix multiple**, une seule classe réutilisée par les deux outils :
  - un champ de filtre (focus à l'ouverture du panneau ; filtre par nom traduit, sans tenir compte de la casse ni des accents, et par id) ;
  - une liste à cocher qui défile (molette, barre de défilement), avec la couleur de carte du biome ou l'icône de la Feature Kind sur chaque ligne ;
  - « Tous » / « Aucun » (sur les lignes filtrées), le nombre de cochés ;
  - tient dans la fenêtre par défaut (854 × 480) et aux petites échelles d'interface ; Échap vide d'abord le filtre, puis ferme le panneau, puis la carte.
- **Biome** : tous les biomes cochés gardent leur couleur, les autres sont atténués. « Trouver le plus proche » : recherche en fond du bloc le plus proche dont le biome est coché, depuis le joueur (ou le centre de la carte), dans un rayon de 10 000 blocs ; la carte s'y centre, un repère est dessiné, la ligne d'état donne le biome, la distance et les coordonnées. « Suivant » : la zone distincte suivante, plus loin. « Épingler » : un Pin à cet endroit.
- **Maj+clic** sur la carte : ajoute ou retire le biome sous la souris de la sélection (outil ouvert ou non).
- **Plus proche** : même sélecteur sur les Feature Kinds de la dimension ; « Trouver » donne la Feature la plus proche parmi tous les types cochés (les Completed restent sautées quand elles sont masquées).
- Les sélections sont gardées par dimension pour la session de jeu (fermer et rouvrir la carte les garde).
- Modèle dans `common`, derrière la façade Seed Map ; langues en_us et fr_fr ; README et spec.

**Blocked by:** aucun (suite des tickets 09, 21, 22)

**Status:** done

- [x] Test (façade Seed Map) : biome le plus proche d'un ensemble, vérifié contre la source de biomes vanilla ; « Suivant » donne une zone distincte plus loin ; rien dans le rayon ; annulation
- [x] Test (façade Seed Map) : la Feature la plus proche parmi plusieurs Feature Kinds
- [x] Test : surbrillance de plusieurs biomes (tuiles recolorées sans rééchantillonner)
- [x] Test : filtre du sélecteur (casse, accents, id)
- [x] GameTest client : outil Biome avec vraies frappes et vrais clics (filtre, deux biomes cochés, capture), Trouver + Suivant, Maj+clic ; Plus proche sur plusieurs types
- [x] 26.3 : `./gradlew build`, GameTests client, Xaero's, test de fumée NeoForge ; 26.2 et 26.1.2 : `build` et GameTests client
- [x] README, spec
- [ ] Vérification manuelle

## Comments
- **Décisions** (prises seul, au défaut recommandé) :
  - **Un seul sélecteur** : `SearchablePicker<T>` (`client/map`), utilisé par les outils Biome et Plus proche. Il se compose :
    - d'un `EditBox` de filtre, focalisé à l'ouverture (focus différé par `SeedMapScreen.pendingFocus`, sinon le clic sur le bouton d'outil reprenait le focus) ;
    - de « Tous » et « Aucun », qui agissent sur les lignes filtrées ;
    - d'une liste (`Rows`) qui défile à la molette ou par la barre (5 px, glissable), avec la pastille de couleur du biome ou l'icône de la Feature Kind, et une ligne « %s sur %s cochés » (ou « Rien ne correspond au filtre »).
  - **Filtre** (`PickerFilter`) : chaque mot doit apparaître dans le nom traduit, dans le chemin de l'id ou dans ce chemin avec `_` remplacé par une espace. La casse et les accents sont ignorés (NFD, marques retirées, `Locale.ROOT`) ; l'espace de noms ne compte pas.
  - **Taille** : en haut à gauche, au-dessus des boutons de l'outil, à partir de max(30 px, 30 % de la hauteur), 12 lignes au plus, largeur min(210, place avant la barre des couches). À 854 × 480 (échelle auto, 427 × 240), 7 lignes sont visibles.
  - **Échap** : efface d'abord la mesure en cours, puis le filtre s'il n'est pas vide, puis ferme l'outil, puis la carte.
  - **Clavier** : haut et bas, page haut et page bas déplacent la ligne active ; espace ou entrée la cochent.
  - **Biome le plus proche** : `SeedMap.nearestBiome(biomes, x, z, maxRadius, exclusions)` en fond (pool `SEARCHES`, une nouvelle recherche annule la précédente). Les biomes sont échantillonnés à y 64 (`SAMPLE_Y` de la carte), sur une grille de 16 blocs, par anneaux de cellules de 256 blocs. La recherche s'arrête quand aucune cellule plus loin ne peut être plus proche ; à distance égale, x puis z départagent. Le point est ensuite affiné au quart (4 blocs) dans le carré de 16 autour. Rayon : `NEAREST_RADIUS` = 10 000 blocs, depuis le joueur ou, hors du monde du joueur, depuis le centre de la carte.
  - **« Distinct » pour « Suivant »** : une zone est l'ensemble des échantillons de la grille de 16 blocs, dans l'un des biomes cochés, reliés au point trouvé par des pas de 16 blocs en X ou en Z, à 1 024 blocs au plus (Chebyshev) du point. Un très grand biome compte donc pour plusieurs zones. « Suivant » exclut toutes les zones déjà trouvées et cherche de nouveau depuis le même point de départ. Le résultat est donc de plus en plus loin, et le compteur « n° n » s'affiche. Il faut garder les mêmes biomes cochés : changer la sélection remet à zéro.
  - **Épingler** : crée un Pin nommé d'après le biome au point trouvé.
  - **Repère** : croix jaune dans un cadre qui pulse. La vue se décale pour que le résultat tombe entre le sélecteur et la barre des couches (`showBesidePanel`), sinon le panneau le cachait.
  - **Surbrillance** : tous les biomes cochés gardent leur couleur, les autres sont atténués. `BiomeTile.argb(palette, Set)` recolore sans rééchantillonner, avec un cache LRU de 4 colorations par tuile.
  - **Maj+clic** sur la carte, outil ouvert ou non, coche ou décoche le biome sous la souris. Le texte d'aide de la carte le rappelle en gris.
  - **Plus proche** : `SeedMap.nearest(Set<FeatureKind>, x, z, maxRadius, skipped)` prend la plus proche des Features vérifiées de tous les types cochés. Les Completed sont toujours sautées quand elles sont masquées. Par défaut, le premier type de la dimension est coché.
  - **Sélections** : gardées par dimension pour la session de jeu (maps statiques de `MapToolbar`) ; changer de dimension garde les sélections et oublie les résultats.
  - **Multi-versions** : aucune classe `Versioned*` de plus. `EditBox`, `AbstractWidget`, `MouseButtonEvent`, `KeyEvent` et `GuiGraphicsExtractor` ont les mêmes signatures en 26.1.2, 26.2 et 26.3 (vérifié avec `javap`).
- **Livré** (commits `0c725eb`..) :
  - `NearestBiome` (`world`) ;
  - `SeedMap.nearestBiome` et `SeedMap.nearest(Set<FeatureKind>…)`, l'ancien `nearest(FeatureKind…)` y délègue ;
  - surbrillance multiple dans `BiomeTile` et `TileTextures` ;
  - `PickerFilter` et `SearchablePicker` ;
  - réécriture des panneaux de `MapToolbar` (fin de `CycleButton`) ;
  - Maj+clic, molette sur le sélecteur et focus dans `SeedMapScreen` ;
  - langues en_us et fr_fr (anciennes clés `tool.nearest.kind` et `tool.biome.choice` retirées) ;
  - section « Map tools » du README et histoires 25, 26, 26b et 26c de la spec.
- **Tests** :
  - JUnit (façade) :
    - `SeedMapBiomeSearchTest` (4 tests) : biome le plus proche comparé à une recherche exhaustive sur `WorldModel.biomeAt` ; zones de désert 1, 2 et 3 comparées à un remplissage de référence ; rien dans le rayon ; annulation. Le mutant « premier trouvé » est tué.
    - `SeedMapNearestOfKindsTest` : plusieurs types comparés au minimum de chacun.
    - `SeedMapTest` : surbrillance de plusieurs biomes.
    - `PickerFilterTest` (4 tests).
  - GameTest client `MapToolsClientGameTest`, réécrit avec de vraies frappes et de vrais clics :
    - filtre tapé, lignes cliquées, Échap qui vide le filtre ;
    - plains et dripstone_caves cochés ; leurs pixels passent de 53,5 % à 50,3 % et ceux des autres biomes de 17,6 % à 0,1 % ;
    - fermer et rouvrir la carte garde la sélection ;
    - Trouver donne plains à 141 blocs en environ 195 ms ; Suivant une autre zone à 147 blocs ; Épingler crée un Pin, supprimé ensuite ;
    - Maj+clic coche puis décoche meadow ;
    - Aucun ;
    - Plus proche : village par défaut ; village et avant-poste par le filtre ; ancient city ; retour aux villages seuls.
  - `CompletedFeaturesClientGameTest` est adapté.
- **Vérifié** (fenêtres cachées ; GameTests client sous le verrou) :
  - **26.3** :
    - `./gradlew build` : 250 tests JUnit, 1 ignoré (benchmark), 0 échec ; « All 22 required tests passed » (GameTests serveur).
    - `:fabric:runClientGameTest` passe.
    - `:fabric:runXaeroClientGameTest` passe.
    - `:neoforge:runClientSmoke` : `CHUNKBASEMOD_SMOKE PASS`.
  - **26.2** :
    - `-Pmc=26.2 build` : 250 JUnit, 1 ignoré, 0 échec ; « All 21 required tests passed ».
    - `-Pmc=26.2 :fabric:runClientGameTest` passe.
  - **26.1.2** :
    - `-Pmc=26.1.2 build` : 250 JUnit, 1 ignoré, 0 échec ; « All 21 required tests passed ».
    - `-Pmc=26.1.2 :fabric:runClientGameTest` passe.
  - **Captures** (854 × 480, échelle 2), dans `fabric/build/mc/26.2/run/clientGameTest/screenshots/` et la même chose sous `26.1.2` :
    - `0052_map_tools_biome_picker.png` : le sélecteur, 2 sur 54 cochés ;
    - `0053_map_tools_biome.png` : la surbrillance multiple ;
    - `0055_map_tools_biome_find.png` : le résultat de Trouver ;
    - `0056_map_tools_biome_next.png` : Suivant ;
    - `0059_map_tools_nearest_picker.png` : Plus proche sur plusieurs types.
- **Limites et risques** :
  - **Échantillonnage à y 64**, comme la carte : la surbrillance et la recherche voient les biomes de grotte (dripstone_caves, lush_caves, deep_dark) là où la carte les montre, pas partout où ils existent sous terre.
  - **Taille minimale** : une zone de biome plus étroite que 16 blocs peut être manquée.
  - **« Suivant » peut rester proche** : dans le GameTest, Suivant a donné une autre zone de plaines à 147 blocs, juste de l'autre côté d'une rivière. C'est correct par définition, puisque les zones ne sont pas reliées, mais l'écart peut surprendre. Il faudra peut-être un écart minimal entre deux résultats.
  - **Sélections non persistées** : elles disparaissent en quittant le jeu, comme prévu.
  - **Vérification manuelle** : pas faite par moi (aucune entrée OS). Le propriétaire doit essayer l'outil en jeu.
