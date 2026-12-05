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

**Status:** done (sauf vérification manuelle)

- [x] Test : réglage « détails du panneau d'état dépliés » dans le fichier
- [x] Test : ce que montre le panneau d'état replié et déplié (ligne principale, point, avertissements comptés, détails)
- [x] Test : budget des structures au dézoom (types gardés en entier ou laissés de côté, ordre, couverture de la vue)
- [x] GameTest client : panneau replié et déplié avec un avertissement, clic pour basculer, retenu à la réouverture ; captures
- [x] GameTest client : résultat de Plus proche à côté de l'outil, jamais sous un panneau ; panneau d'état au-dessus des outils
- [x] GameTest client : point marqué effacé par Échap, par le « × » et par un clic sur la croix
- [x] GameTest client : Réglages — « Terminé », calques par dimension, cracker grisé en solo ; captures anglais et français 854 × 480, une en 1920 × 1080
- [x] GameTest client : onglet et dimension courants surlignés, pas grisés
- [x] GameTest client : dézoom, couverture des icônes sur la zone visible (avant / après), temps de frame et mémoire
- [x] 26.3 : `./gradlew build`, GameTests client, Xaero's, test de fumée NeoForge ; 26.2 et 26.1.2 : GameTests client
- [ ] Vérification manuelle

## Comments

- **Décisions** (prises seul, mode autonome) :
  - **Panneau d'état** (`StatusPanel`, logique pure testée) : lignes par sorte, dans l'ordre ligne de la seed, point marqué (et lien de portail), avertissements, détails. Replié (par défaut), il montre la ligne de la seed (« Seed 1 · confirmée ✔ », l'état en couleur) avec « ⚠ N avertissements » et le point marqué ; un clic sur la ligne de la seed déplie ou replie (réglage `map.status_expanded`, retenu). Il ne descend jamais sous le haut des outils : les lignes en trop sont remplacées par « + N lignes : fermez l'outil pour les voir ». Les lignes trop longues sont coupées par « ... », texte entier en infobulle. Les avertissements repliés sont dans l'infobulle de la ligne de la seed.
  - **Résultats d'outils** : le résultat de l'outil ouvert (Plus proche, Biome, Mesure) s'écrit au-dessus de sa ligne de boutons, sur un fond, et la liste de l'outil remonte d'autant ; celui d'un outil fermé passe dans les détails du panneau d'état.
  - **Point marqué** : effacé par Échap (après la fermeture de l'aide et de l'outil ouvert, avant la fermeture de la carte), par le « × » de sa ligne ou par un clic sur la croix (ou de nouveau sur la structure sélectionnée). La touche de la Seed Map ferme toujours la carte sans passer par le point. Les GameTests qui ferment la carte par Échap passent par `escapeToGame` (Échap jusqu'au jeu).
  - **Onglet et dimension courants** : boutons actifs, libellé jaune souligné (comme l'outil ouvert) au lieu d'un bouton grisé.
  - **Réglages** : titres de section soulignés ; calques en quatre groupes (toutes les dimensions, Overworld, Nether, End) ; « Terminé » fixe en bas (retour à la carte, ou à l'écran parent depuis Mod Menu) ; en solo une note et le relevé automatique du cracker grisé (infobulle). Barre de défilement quand le contenu dépasse. La touche de la carte dans l'aide reste sur une ligne (« Échap, ² : Fermer l'outil, le point, la carte ») : deux lignes de plus ne tenaient pas en français à 854 × 480.
  - **Dézoom** (`FeatureBudget`, testé) : toutes les régions de la vue sont demandées pour les types gardés ; un type est gardé si ses icônes sont à au moins 16 px GUI (et au plus 32 blocs/px), les plus rares d'abord, tant que types × régions ≤ 16 384 (`SeedMap.FEATURE_CAPACITY`, le pire cas du ticket 26) ; une fois calculé, si la vue dépasse 3 000 icônes, les types les plus denses sont retirés en entier. Les types laissés de côté sont « masqués à ce zoom » dans la barre des calques et comptés dans les détails du panneau d'état.
- **Mesures du dézoom** (`ZoomedOutSeedMapClientGameTest`, fenêtre de la revue 1030 × 890 px GUI, 29,1 blocs/px, 3 120 régions dans la vue) :
  - 26.3 : régions demandées 100 % de la vue (ancien plafond de 1 024 régions : 35 %) ; icônes sur 100 % d'une grille 8 × 8 (ancien plafond : 55 %) ; 1 031 icônes, 15 600 paires ; types dessinés : forteresses, manoirs, avant-postes, villages, ruines de sentier ; structures 5,64 ms par frame en moyenne, 8,77 ms au pire ; 1 161 Mo utilisés.
  - 26.2 : 100 % (ancien 52 %), 1 050 icônes, 5,76 / 9,64 ms, 764 Mo. 26.1.2 : 100 % (ancien 52 %), 1 049 icônes, 5,68 / 9,07 ms, 1 194 Mo.
- **Captures** (regardées ; `fabric/build/run/clientGameTest/screenshots/`) : `status_compact_en_854x480`, `status_expanded_en_854x480`, `status_nearest_en_854x480`, `status_expanded_nearest_en_854x480`, `status_tabs_en_854x480`, `status_point_en_854x480`, `settings_en_854x480`, `settings_layers_en_854x480`, les mêmes en `_fr_` (sauf onglets et point), `status_en_1920x1080`, `settings_en_1920x1080`, `zoomed_out_settled`. Corrigé en les regardant et en lançant les GameTests : aide des contrôles trop haute en français, Tab qui n'atteignait plus les couleurs une fois la liste défilée (le test ramène la ligne dans la vue), compte des avertissements absent des lignes lues par les tests.
- **Vérifié** (fenêtres cachées ; GameTests client sous le verrou) :
  - **26.3** : `./gradlew build` : 314 tests JUnit, 1 ignoré (benchmark), 0 échec ; « All 22 required tests passed » ; `:fabric:runClientGameTest`, `:fabric:runXaeroClientGameTest` passent ; `:neoforge:runClientSmoke` : `CHUNKBASEMOD_SMOKE PASS`.
  - **26.2** et **26.1.2** : `:fabric:runClientGameTest` passe.
- **Limites et risques** :
  - **Grande fenêtre très dézoomée** : moins de types dessinés qu'avant près du centre (villages et avant-postes restent, temples et épaves passent en « masqués à ce zoom ») ; en échange, plus de disque.
  - **Échap** efface maintenant le point marqué avant de fermer la carte : un Échap de plus quand un point est marqué.
  - **Tab** ne va pas aux réglages défilés hors de la vue (déjà le cas avant ; plus visible avec les calques regroupés).
  - **Glyphes** ▶ ▼ ⚠ ✔ × : ceux de la police du jeu ; un pack de ressources qui les retire les montrerait en carré.
  - **Relayout** quand le nombre de lignes de résultat change (au tick) : les widgets de l'outil sont recréés ; le focus d'un champ peut se perdre à ce moment.
  - **Vérification manuelle** : pas faite par moi (aucune entrée OS).
