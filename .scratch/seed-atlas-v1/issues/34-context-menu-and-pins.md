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

**Status:** in progress

- [ ] Test : couleur choisie gardée dans le Seed Profile, modifiée, relue après un redémarrage ; anciens profils lus
- [ ] Test : modifier (nom et couleur), supprimer puis restaurer à sa place, par la façade Pins
- [ ] Test : bilan d'export (mods de cartes atteints, ou raison : aucun mod, export coupé, mod pas prêt)
- [ ] GameTest client : menu contextuel sur la carte vide, sur une structure, sur un Pin (vrais clics)
- [ ] GameTest client : fenêtre de nom (saisie, couleur, Échap), suppression et annulation, Plus proche « Épingler », bandeau d'export (JourneyMap)
- [ ] GameTest client : « Oublier la seed » en deux temps
- [ ] GameTest client Xaero's : couleur changée exportée
- [ ] Captures anglais et français 854 × 480, regardées
- [ ] 26.3 : `./gradlew build`, GameTests client, Xaero's, test de fumée NeoForge ; 26.2 et 26.1.2 : GameTests client
- [ ] Vérification manuelle

## Comments
