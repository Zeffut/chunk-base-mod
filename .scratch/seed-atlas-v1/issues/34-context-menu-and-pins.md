# 34: Clic droit contextuel et Pins

**What to build:**
- Suite de la revue UX (`.scratch/ux-review/review.md`, points **F8**, **F9**, **F10**, **F14** et **F21**, ticket proposé n° 4).
- **F8, menu contextuel** : un clic droit sur la carte ne crée plus tout de suite un Pin sans nom ; il ouvre un petit menu dont les entrées dépendent de ce qui est sous le curseur :
  - toujours : « Ajouter un Pin ici… » (ouvre la fenêtre de nom : nom pré-rempli avec le biome ou la structure, choix de couleur, Entrée confirme, Échap annule), « Copier les coordonnées » (presse-papiers du jeu), « Centrer la carte ici » ;
  - sur une structure : « Marquer terminée » / « Marquer non terminée », « Épingler cette structure… » ;
  - sur un Pin : « Modifier… », « Supprimer » (avec annulation) ;
  - Maj + clic droit garde son basculement rapide « terminée » ;
  - un clic gauche sur une structure la sélectionne et donne son nom, ses coordonnées et sa distance dans le panneau d'état.
- **Couleurs des Pins** (spec, histoire 34) : une palette de 8 couleurs choisie dans la fenêtre de nom ou de modification ; couleur sur la carte, dans le panneau Pins et exportée vers Xaero's et JourneyMap.
- **F9, panneau Pins** : un vrai fond, aucun message coupé, des lignes « pastille de couleur, nom, coordonnées, distance », renommage dans la ligne, « × » avec annulation pendant quelques secondes.
- **F10** : un bouton « Épingler » dans le résultat de l'outil Plus proche, comme dans l'outil Biome.
- **F14** : « Oublier la seed du monde » demande une confirmation.
- **F21** : après un Pin, un bandeau dit vers quels mods de cartes il est parti (et combien), ou pourquoi il n'est parti nulle part.
- Anglais et français (lexique du glossaire) ; README (Pins, contrôles) ; aide des contrôles ; histoires de la spec.

**Blocked by:** 33

**Status:** done (sauf vérification manuelle)

- [x] Test : couleur choisie gardée dans le Seed Profile, modifiée, relue après un redémarrage ; anciens profils lus
- [x] Test : modifier (nom et couleur), supprimer puis restaurer à sa place, par la façade Pins
- [x] Test : bilan d'export (mods de cartes atteints, ou raison : aucun mod, export coupé, mod pas prêt)
- [x] GameTest client : menu contextuel sur la carte vide, sur une structure, sur un Pin (vrais clics)
- [x] GameTest client : fenêtre de nom (saisie, couleur, Échap), suppression et annulation, Plus proche « Épingler », bandeau d'export (JourneyMap)
- [x] GameTest client : « Oublier la seed » en deux temps
- [x] GameTest client Xaero's : couleur changée exportée
- [x] Captures anglais et français 854 × 480, regardées
- [x] 26.3 : `./gradlew build`, GameTests client, Xaero's, test de fumée NeoForge ; 26.2 et 26.1.2 : GameTests client
- [ ] Vérification manuelle

## Comments

- **Décisions** (prises seul, mode autonome) :
  - **Pas de nouveau format de Seed Profile** : la couleur d'un Pin est enregistrée (`"colour": "#rrggbb"`) depuis le format 3 ; les anciens profils se lisent tels quels.
  - **Palette** : huit couleurs (`Pin.COLOURS` : rouge, bleu, jaune, vert, violet, orange, turquoise, rose, clés `chunkbasemod.pin.colour.<i>`) ; la couleur proposée suit celle du dernier Pin (`Pins.suggestedColour`), pour que deux Pins voisins diffèrent. Xaero's reçoit sa couleur la plus proche (`WaypointStyle.closestColour`), JourneyMap la couleur exacte.
  - **Façade Pins** : `create(nom, couleur, …)`, `edit(id, nom, couleur)` (événement `PinChange.Edited`, qui remplace `Renamed`), `restore(pin)` (remis à sa place, waypoints refaits, événement `Created`), `exportReport(id)` (`WaypointExport.Report` : mods atteints, sinon `NO_MAP_MOD`, `TURNED_OFF` ou `NOT_READY`).
  - **Menu** (`ContextMenu`) et **bandeau** (`MapToast`) dessinés à la main, sans widget : ils ne prennent jamais le focus. Le menu se ferme par Échap, un clic ailleurs ; flèches + Entrée au clavier. Un clic droit ailleurs le rouvre là.
  - **Fenêtre de Pin** (`PinEditor`) modale : la carte est assombrie, seuls ses widgets existent ; nom tout sélectionné (taper le remplace), Entrée confirme depuis le nom ou une pastille, Échap annule, nom vide = nom proposé.
  - **« Épingler »** (Biome et Plus proche) ouvre aussi la fenêtre, nommée d'après le biome ou la structure.
  - **Bandeau** : 6 s, en bas de la carte ; « Annuler » (ou Ctrl + Z) après un ajout ou une suppression ; il dit où le Pin est parti (« envoyé à JourneyMap », « envoyé à 2 mods de cartes : … ») ou pourquoi nulle part. Un clic sur le bandeau hors « Annuler » passe à la carte (il ne bloque rien). La ligne du chat reste, avec le même bilan.
  - **Copier** : « x y z » si la hauteur est connue (Pin, structure), sinon « x ~ z » ; par le presse-papiers du jeu.
  - **Clic gauche sur une structure** : la sélectionne (cadre, ligne « Village (plaines) : X … Z …, N blocs de vous » et lien de portail dans le panneau d'état) ; le point marqué est son bloc.
  - **Panneau Pins** : fond, pastille (clic = fenêtre de modification), nom modifiable, « X … Z … · N blocs » (la distance seule si la ligne manque de place, coordonnées en infobulle), « Voir », « × » avec annulation ; message vide replié dans la largeur de la carte.
  - **Oublier la seed** : deux clics en 5 s (le bouton passe en rouge « Cliquez encore pour oublier ») ; les commandes `/cbm seed forget` et `/cbm crack reset` ne changent pas.
- **Captures** (854 × 480, regardées ; `fabric/build/run/clientGameTest/screenshots/`) : `pins_menu_empty_en`, `pins_editor_en`, `pins_toast_added_en`, `pins_menu_structure_en`, `pins_selected_en`, `pins_menu_pin_en`, `pins_edited_en`, `pins_toast_deleted_en`, `pins_panel_en`, `pins_panel_empty_en`, `pins_menu_structure_fr`, `pins_editor_fr`, `pins_menu_pin_fr`, `pins_toast_copied_fr`, `pins_panel_fr`, `pins_toast_deleted_fr`, `pins_panel_empty_fr`, plus `map_tools_nearest_pin_dialog` et `seed_entry_forget_confirm`. Corrigé après les avoir regardées : bandeau qui bloquait un clic sur la carte, distance coupée dans le panneau Pins (nom plus étroit, repli sur la distance seule).
- **Vérifié** (fenêtres cachées ; GameTests client sous le verrou) :
  - **26.3** : `./gradlew build` : 300 tests JUnit, 1 ignoré (benchmark), 0 échec ; « All 22 required tests passed » ; `:fabric:runClientGameTest`, `:fabric:runXaeroClientGameTest` (couleur changée → waypoint vert, bilan d'export « Xaero's ») passent ; `:neoforge:runClientSmoke` : `CHUNKBASEMOD_SMOKE PASS`.
  - **26.2** et **26.1.2** : `:fabric:runClientGameTest` passe (lancé avant le dernier commit, qui ne touche que le texte d'une ligne du panneau Pins ; leur `build` n'a pas été relancé).
- **Limites et risques** :
  - **Écran de 854 × 480** : le menu et le bandeau peuvent couvrir le panneau d'un outil ; le bandeau part après 6 s.
  - **Ctrl + Z** n'annule que la dernière action annoncée par le bandeau, tant qu'il est affiché.
  - **Xaero's** n'a que 21 couleurs : turquoise et bleu clair peuvent tomber sur la même.
  - **Vérification manuelle** : pas faite par moi (aucune entrée OS).
