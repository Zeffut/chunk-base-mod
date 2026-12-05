# 31: Barre des Layers lisible

**What to build:**
- Suite de la revue UX (`.scratch/ux-review/review.md`, points **F3**, **F4** et **F18**, ticket proposé n° 1).
- **F3, noms coupés** : en français, les noms des Layers sont coupés net, sans « … » ni infobulle (« Temples de la jung », « Cabanes de sorciè », « Monuments océaniq ») ; en anglais, le « ▼ » de défilement est dessiné sur « Woodland mansions ». Captures : `ux_fr_map.png`, `ux_tooltip_sidebar.png`.
  - La barre prend la largeur du nom le plus long, dans la limite d'une part de l'écran ;
  - ce qui ne tient toujours pas finit par « … », et la ligne a une infobulle avec le nom complet ;
  - l'indicateur de défilement a sa propre place (une barre de défilement à droite), jamais sur un nom.
- **F4, trois états** : un Layer coché mais masqué à ce zoom est aujourd'hui plus sombre qu'un Layer décoché (capture `zoomed_out_settled.png`). Les trois états doivent se distinguer et se comprendre :
  - coché et visible ;
  - coché mais masqué à ce zoom (texte normal, en italique, avec une petite loupe, et l'infobulle « zoomez pour les voir ») ;
  - décoché (case vide, texte gris).
- **F18, grand écran** : en 1920 × 1080 (échelle auto), la barre défile alors qu'il y a de la place (17 lignes sur 21 en Overworld, capture `ux_map_1920x1080_gui0.png`). Elle utilise la hauteur disponible et ne défile que si c'est vraiment nécessaire, avec une barre de défilement visible et la molette.
- Garder « Tout / Aucun / » » en tête. Lisible en anglais et en français à 854 × 480 (échelle 2) et à 1920 × 1080 (échelles auto, 2 et 3).

**Blocked by:** aucun

**Status:** in progress

- [ ] Test : mise en page de la barre (largeur selon le nom le plus long et plafonnée, hauteur des lignes, défilement seulement si nécessaire, « … »)
- [ ] GameTest client : carte en français, aucun nom coupé sans « … » ni infobulle (par l'API de la barre), capture
- [ ] GameTest client : les trois états d'un Layer (visible, masqué à ce zoom, décoché), capture
- [ ] GameTest client : 1920 × 1080 sans défilement en Overworld ; 854 × 480 avec barre de défilement et molette
- [ ] 26.3 : `./gradlew build`, GameTests client, Xaero's, test de fumée NeoForge ; 26.2 et 26.1.2 : GameTests client
- [ ] Vérification manuelle

## Comments
