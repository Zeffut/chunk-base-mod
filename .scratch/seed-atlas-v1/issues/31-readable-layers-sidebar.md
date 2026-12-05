# 31: Barre des Layers lisible

**What to build:**
- Suite de la revue UX (`.scratch/ux-review/review.md`, points **F3**, **F4** et **F18**, ticket proposé n° 1).
- **F3, noms coupés** : en français, les noms des Layers sont coupés net, sans « ... » ni infobulle (« Temples de la jung », « Cabanes de sorciè », « Monuments océaniq ») ; en anglais, le « ▼ » de défilement est dessiné sur « Woodland mansions ». Captures : `ux_fr_map.png`, `ux_tooltip_sidebar.png`.
  - La barre prend la largeur du nom le plus long, dans la limite d'une part de l'écran ;
  - ce qui ne tient toujours pas finit par « ... », et la ligne a une infobulle avec le nom complet ;
  - l'indicateur de défilement a sa propre place (une barre de défilement à droite), jamais sur un nom.
- **F4, trois états** : un Layer coché mais masqué à ce zoom est aujourd'hui plus sombre qu'un Layer décoché (capture `zoomed_out_settled.png`). Les trois états doivent se distinguer et se comprendre :
  - coché et visible ;
  - coché mais masqué à ce zoom (texte normal, en italique, avec une petite loupe, et l'infobulle « zoomez pour les voir ») ;
  - décoché (case vide, texte gris).
- **F18, grand écran** : en 1920 × 1080 (échelle auto), la barre défile alors qu'il y a de la place (17 lignes sur 21 en Overworld, capture `ux_map_1920x1080_gui0.png`). Elle utilise la hauteur disponible et ne défile que si c'est vraiment nécessaire, avec une barre de défilement visible et la molette.
- Garder « Tout / Aucun / » » en tête. Lisible en anglais et en français à 854 × 480 (échelle 2) et à 1920 × 1080 (échelles auto, 2 et 3).

**Blocked by:** aucun

**Status:** done

- [x] Test : mise en page de la barre (largeur selon le nom le plus long et plafonnée, hauteur des lignes, défilement seulement si nécessaire, « ... »)
- [x] GameTest client : carte en français, aucun nom coupé sans « ... » ni infobulle (par l'API de la barre), capture
- [x] GameTest client : les trois états d'un Layer (visible, masqué à ce zoom, décoché), capture
- [x] GameTest client : 1920 × 1080 sans défilement en Overworld ; 854 × 480 avec barre de défilement et molette
- [x] 26.3 : `./gradlew build`, GameTests client, Xaero's, test de fumée NeoForge ; 26.2 et 26.1.2 : GameTests client
- [ ] Vérification manuelle

## Comments
- **Décisions** (prises seul, au défaut recommandé) :
  - **Mise en page** dans `SidebarLayout` (`client/map`, testée sans Minecraft) :
    - largeur = nom le plus long + case et icône (29 px) + place de la loupe (9 px) + marge (2 px) + gouttière de la barre de défilement (6 px) quand la liste défile ;
    - au moins 128 px (l'ancienne largeur), au plus 40 % de la largeur de l'écran et 200 px ;
    - lignes de 13 px, qui descendent jusqu'à 10 px quand la hauteur manque ; la liste ne défile que si même les lignes de 10 px ne tiennent pas ;
    - ce qui ne tient toujours pas finit par « ... » (trois points, comme le vanilla ; pas « … », dont le glyphe n'est pas sûr dans la police).
  - **Infobulle sur chaque ligne**, pas seulement les noms coupés : nom complet, puis ce que veut dire l'état (« Affiché sur la carte. Cliquez pour le masquer. », « Activé, mais masqué à ce zoom : zoomez pour les voir. », « Masqué. Cliquez pour l'afficher. »). Infobulle vanilla du widget, recréée seulement quand l'état ou le nom change.
  - **Trois états** :
    - affiché : case verte, nom blanc, icône pleine ;
    - activé mais masqué à ce zoom : case verte, nom blanc en italique, petite loupe dorée après le nom ;
    - désactivé : case vide, nom gris, icône atténuée.
    L'ancien gris plus sombre pour « masqué à ce zoom » disparaît.
  - **Défilement** : par lignes entières. Barre de 5 px dans sa propre gouttière à droite (même style que `SearchablePicker`), cliquable et glissable ; molette sur la barre des Layers. Les flèches « ▲ / ▼ » dessinées sur les noms sont retirées.
  - **Changement de langue** : la barre se remet en page au tick suivant si les noms ont changé (`needsLayout`).
  - **API de test** : `SeedMapScreen.layerRows()` (record public `LayerRow` : Layer, état, nom, nom dessiné, infobulle, visible, position) et `layerSidebarScrolls()`.
  - **En-tête** « Tout / Aucun / » » inchangé, à la largeur de la barre.
- **Mesures** (GameTest, monde de test, Overworld, 21 Layers) :
  - 854 × 480 (427 × 240 GUI) : anglais 140 px de large, français 170 px (plafond de 40 %) ; 19 lignes de 10 px visibles sur 21, barre de défilement ; aucun nom coupé.
  - 1920 × 1080 échelle auto (480 × 270 GUI) : 21 lignes de 10 px, sans défilement ; anglais 135 px, français 164 px ; aucun nom coupé.
  - 1920 × 1080 échelles 2 et 3 : lignes de 13 px, sans défilement, aucun nom coupé (anglais ; français vérifié à l'échelle 3).
- **Livré** :
  - `SidebarLayout` et `SidebarLayoutTest` (11 tests) ;
  - réécriture de `LayerSidebar`, record `LayerRow`, branchement dans `SeedMapScreen` (clic, glisser, relâcher, tick, barre de défilement) ;
  - 3 clés de langue en_us et fr_fr (`chunkbasemod.sidebar.state.*`) ;
  - GameTest client `LayerSidebarClientGameTest`, avant `PinsClientGameTest` (toujours dernier) ;
  - `SeedMapScreenClientGameTest` : seuil de couverture de biomes à 65 % au lieu de 70 %. La barre plus large laisse une zone de carte plus étroite, où le panneau d'état et l'infobulle pèsent plus (66 % mesurés en 26.2 et 26.1.2 au dézoom, 70 % en 26.3 ; 70 % aussi avant ce ticket).
- **Tests** :
  - JUnit `SidebarLayoutTest` : largeur minimale, largeur du nom le plus long, plafond de 40 % et de 200 px, lignes pleines, lignes compactes à 480 × 270 sans défilement, défilement à 427 × 240, gouttière qui ne mange pas la place des noms, « ... ».
  - GameTest client `LayerSidebarClientGameTest` :
    - anglais 854 × 480 : chaque nom visible est entier, ou finit par « ... » avec le nom complet en première ligne de l'infobulle, et ne déborde pas de sa ligne ;
    - molette sur la barre : la liste défile, le zoom de la carte ne bouge pas ; clic en bas de la barre de défilement : dernière ligne visible ; molette vers le haut : retour en tête ;
    - dézoom de 12 crans : lignes affichées, masquées à ce zoom (épaves, trésors enfouis, cités antiques) et désactivées toutes présentes ; l'infobulle dit de zoomer ; revenu au zoom, plus aucune ligne masquée ;
    - 1920 × 1080 aux échelles auto, 2 et 3 : pas de défilement, toutes les lignes visibles ;
    - français (langue changée et ressources rechargées) : 1920 × 1080 échelles 3 et auto, puis 854 × 480 ; mêmes vérifications, retour en anglais à la fin.
- **Vérifié** (fenêtres cachées ; GameTests client sous le verrou) :
  - **26.3** :
    - `./gradlew build` : 261 tests JUnit, 1 ignoré (benchmark), 0 échec ; « All 22 required tests passed » (GameTests serveur).
    - `:fabric:runClientGameTest` passe.
    - `:fabric:runXaeroClientGameTest` passe.
    - `:neoforge:runClientSmoke` : `CHUNKBASEMOD_SMOKE PASS`.
  - **26.2** et **26.1.2** : `:fabric:runClientGameTest` passe (le `build` de ces versions n'a pas été relancé).
  - **Captures** (26.3, `fabric/build/run/clientGameTest/screenshots/`) : `layers_en_854x480`, `layers_en_854x480_scrolled`, `layers_en_854x480_three_states` (avec l'infobulle), `layers_en_1920x1080_gui{auto,2,3}`, `layers_fr_1920x1080_gui{auto,3}`, `layers_fr_854x480`, `layers_fr_854x480_tooltip`. Avant : `.scratch/ux-review/screenshots/ux_fr_map.png`, `ux_map_1920x1080_gui0.png`, `zoomed_out_settled.png`.
- **Limites et risques** :
  - **Carte plus étroite** : en français à 854 × 480, la barre prend 170 px sur 427 (40 %) au lieu de 128. La barre d'outils et les panneaux s'arrêtent avant elle et gardent assez de place dans les GameTests, mais la carte visible est plus petite.
  - **Lignes de 10 px** à l'échelle 4 : icônes réduites à 9 px, case à 8 px ; lisible sur les captures, mais plus serré.
  - **Barre de défilement discrète** à 854 × 480 : 19 lignes sur 21, donc le curseur occupe presque toute la gouttière.
  - **Infobulle de la carte** : quand la souris est sur la carte juste à gauche de la barre, l'infobulle du biome peut passer sur la barre (comportement antérieur, non traité ici).
  - **Vérification manuelle** : pas faite par moi (aucune entrée OS).
