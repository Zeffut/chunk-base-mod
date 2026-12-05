# 35: Panneau d'état et réglages

**What to build:**
- Suite de la revue UX (`.scratch/ux-review/review.md`, points **F6**, **F19**, **F13**, **F17** et **F5**, ticket proposé n° 5).
- **F6, panneau d'état compact** : le panneau en haut à gauche empile jusqu'à 7 lignes (titre « Seed Map » redondant, seed, état sur deux lignes, avertissements, point marqué, portail, résultats d'outils, progression des structures). Il cache les icônes dessous, et les sélecteurs le recouvrent (le résultat de « Plus proche » disparaît sous le sélecteur). Captures : `seed_map_features.png`, `map_tools_nearest.png`.
  - une seule ligne principale : la seed et son état en court et en couleur ;
  - le reste (avertissements comme « génération non standard », progression des structures, détails de l'état, résultat d'un outil fermé) seulement quand c'est utile, dans des détails repliables (clic pour déplier ou replier, choix retenu) ;
  - jamais recouvert par un panneau d'outil : le résultat d'un outil s'affiche à côté de l'outil (au-dessus de sa ligne de boutons), et le panneau d'état ne descend pas sous le haut des outils ;
  - les infos du curseur restent dans l'infobulle.
- **F19, point marqué effaçable** : la croix du point marqué (et la structure sélectionnée) restent pour toute la session. Un moyen clair de l'effacer, cohérent avec l'effacement de la mesure : Échap, un « × » sur sa ligne, un clic sur la croix.
- **F13, onglet Réglages** :
  - un bouton « Terminé » qui ramène à la carte (ou à la liste de Mod Menu quand on vient de là) ;
  - en solo, les réglages du cracker de seed (multijoueur seulement) grisés, avec l'explication ;
  - les calques regroupés par dimension (Overworld, Nether, End) sous des sous-titres, au lieu de 26 boutons mêlés ;
  - des titres de section nets ; lisible à 854 × 480 et à 1920 × 1080.
- **F17, onglet courant** : l'onglet affiché (Carte ou Réglages) a l'air désactivé (grisé). Il doit avoir l'air sélectionné (surligné, souligné), comme l'outil ouvert. Même chose pour le bouton de la dimension affichée.
- **F5, dézoom sans disque** : au dézoom, les icônes s'arrêtent à un disque central (au plus 1 024 régions, les plus proches du centre ; `SeedMapScreen`, `MAX_FEATURE_REGIONS`). Les icônes couvrent toute la zone visible pour les types dessinés ; ce qui ne tient pas dans le budget de calcul n'est pas dessiné à moitié mais signalé « zoomez » dans la barre des calques. Temps de frame et mémoire mesurés, comme au ticket 26.
- Anglais et français (lexique du glossaire) ; `LanguageFilesTest` passe ; README, aide des contrôles et spec à jour.

**Blocked by:** 34

**Status:** in progress

- [ ] Test : réglage « détails du panneau d'état dépliés » dans le fichier
- [ ] Test : ce que montre le panneau d'état replié et déplié (ligne principale, point, avertissements comptés, détails)
- [ ] Test : budget des structures au dézoom (types gardés en entier ou laissés de côté, ordre, couverture de la vue)
- [ ] GameTest client : panneau replié et déplié avec un avertissement, clic pour basculer, retenu à la réouverture ; captures
- [ ] GameTest client : résultat de Plus proche à côté de l'outil, jamais sous un panneau ; panneau d'état au-dessus des outils
- [ ] GameTest client : point marqué effacé par Échap, par le « × » et par un clic sur la croix
- [ ] GameTest client : Réglages — « Terminé », calques par dimension, cracker grisé en solo ; captures anglais et français 854 × 480, une en 1920 × 1080
- [ ] GameTest client : onglet et dimension courants surlignés, pas grisés
- [ ] GameTest client : dézoom, couverture des icônes sur la zone visible (avant / après), temps de frame et mémoire
- [ ] 26.3 : `./gradlew build`, GameTests client, Xaero's, test de fumée NeoForge ; 26.2 et 26.1.2 : GameTests client
- [ ] Vérification manuelle

## Comments
