# 37: Pins en masse dans une zone

**What to build:**
- Demande du joueur : « ajouter des pins en masse, par exemple un waypoint pour chaque ancienne cité entre 2500 2500 et -2500 -2500 ».
- **Précision du joueur : « faut qu'on puisse faire ça depuis l'interface de façon intuitive ».** L'interface est le chemin principal, la commande est secondaire : bouton visible avec infobulle et clic droit sur la carte, rectangle tracé à la souris avec le nombre en direct, types cochés par défaut = ceux affichés, bouton de confirmation explicite (« Épingler 12 anciennes cités »), Échap pour annuler, toast avec Annuler.
- Décisions (défauts retenus, à consigner dans le ticket) :
  - **Sur la carte** : une action « Épingler une zone » (barre d'outils ou panneau des Pins) : on choisit un ou plusieurs Feature Kinds de la dimension affichée (même liste cochable que « Plus proche »), une zone par deux coins X/Z (champs préremplis avec la vue visible ; on peut aussi tracer un rectangle à la souris), on voit le nombre trouvé avant de confirmer.
  - **En commande** : `/chunkbasemod pins area <kind> <x1> <z1> <x2> <z2>` (et `/cbm`), dans la dimension du joueur ; suggestions des kinds.
  - Les Features viennent de la même source que les icônes de la carte (vérifiées par biome comme pour l'affichage, ex. ancienne cité). Pas de doublon d'une Pin déjà au même endroit.
  - Plafond (ex. 256 par opération) : au-delà, rien n'est créé et le message dit combien et de réduire la zone.
  - Les Pins créées ensemble forment un groupe nommé (« Ancient City ×12 ») qu'on peut supprimer d'un coup dans le panneau des Pins ; elles s'exportent comme les autres Pins (Xaero's, JourneyMap).
  - Le calcul se fait en arrière-plan, sans figer le jeu ; message de fin dans le chat ou un toast.
- Vocabulaire du `GLOSSARY.md` (Pin, Feature Kind, Waypoint) ; anglais et français ; README et aide à jour.

**Blocked by:** —

**Status:** done (sauf vérification manuelle)

- [x] Test : Pins en masse via la façade (zone, kinds, doublons ignorés, plafond, groupe supprimable, coins dans n'importe quel ordre)
- [x] Test : la commande (groupe créé puis « rien de nouveau », erreurs, suggestions des kinds de la dimension)
- [x] GameTest : la commande sur un monde réel crée les Pins attendues
- [x] GameTest client : « Épingler une zone » sur la carte, compte affiché, Pins créées et exportées ; suppression du groupe ; captures
- [x] GameTest client : rectangle tracé à la souris (compte en direct), bouton de confirmation, toast et Annuler, menu clic droit, Échap ; captures anglais et français 854 × 480 et 1920 × 1080
- [ ] Vérification manuelle

## Comments

- **Décisions** (prises seul, mode autonome) :
  - **L'interface d'abord** (demande du joueur en cours de ticket) : bouton « Épingler une zone » dans la barre d'outils (infobulle) et entrée « Épingler les structures d'une zone… » du menu clic droit. Outil ouvert, **glisser sur la carte trace la zone** (au lieu de déplacer la vue ; flèches et molette restent) : contour et fond translucides, étiquette « 1 456 × 3 311 blocs · 12 Villages » et anneaux sur les structures trouvées, **compte en direct pendant le glissement** (recompté au plus toutes les 120 ms, cache par région). Les coins X/Z restent modifiables (préremplis avec la vue), « Toute la vue » prend la vue entière.
  - **Feature Kinds** : la liste cochable de « Plus proche » (icônes, recherche, Tous / Aucun) ; à chaque ouverture, cochés = ceux affichés sur la carte.
  - **Confirmer** : le bouton dit ce qu'il fait (« Épingler 12 Villages », « Épingler 3 structures » à plusieurs kinds ; « Épingler 12 » s'il ne tient pas avant la barre des calques) ; grisé sans rien à épingler ou au-delà du plafond. Annuler et Échap (la zone d'abord, puis l'outil) toujours. Après : l'outil se ferme, toast « Épinglé : 12 Villages, groupe « Village ×12 » · envoyé à … » avec **Annuler** (supprime le groupe).
  - **Source** : les mêmes Features vérifiées que les icônes (`FeatureSource.check`, génération exacte), régions couvrant la zone avec 256 blocs de marge ; une Feature compte si son bloc (milieu de la structure) est dans la zone, bords compris.
  - **Doublons** : pas de Pin là où une Pin de la même dimension a déjà ce X/Z de bloc (ni deux fois dans la même opération) ; le compte dit combien sont laissées de côté.
  - **Plafond** : 256 Pins par opération, comptées après les doublons ; au-delà rien n'est créé et le message donne le nombre et demande une zone plus petite. Zone de 10 000 blocs de côté au plus.
  - **Pins créées** : nom = nom du kind, Y = 64, une couleur pour tout le groupe ; **Pin Group** nommé « Village ×12 » (jusqu'à 3 kinds nommés, sinon « Structures ×N »), enregistré comme champ optionnel `group` de chaque Pin (pas de changement de format). Export comme les autres Pins (une sauvegarde, un envoi par Pin).
  - **Panneau Pins** : un groupe = une ligne (nombre de Pins, « Montrer », « × » qui supprime tout le groupe, toast avec Annuler).
  - **Commande** `/chunkbasemod pins area <kind> <x1> <z1> <x2> <z2>` (et `/cbm`) : dimension du joueur, carte de la Seed Map de cette dimension, kinds suggérés ; « Recherche… » tout de suite, réponse dans le chat à la fin (calcul en arrière-plan, Pins créées sur le thread du jeu).
  - **Disposition** : avec le sixième outil, la rangée d'outils passe à la ligne avant la barre des calques (à 854 × 480 en français, « Épingler une zone » passait dessous) ; l'étiquette de la zone se réduit au compte, puis se coupe, si elle ne tient pas ; pas d'infobulle de la carte pendant le tracé.
  - **Aide** : ligne « Épingler une zone : tracer un rectangle » dans l'aide des contrôles ; le panneau Pins vide cite l'outil ; README et `GLOSSARY.md` (Pin Group).
- **Captures** (regardées ; `fabric/build/run/clientGameTest/screenshots/`) : `area_tool_open_en_854x480`, `area_drag_live_en_854x480`, `area_confirm_en_854x480`, `area_pinned_toast_en_854x480`, `area_group_panel_en_854x480`, `area_group_deleted_en_854x480`, `area_drag_<en|fr>_<854x480|1920x1080>`, `area_confirm_<en|fr>_<854x480|1920x1080>`. Corrigé en les regardant : bouton de l'outil sous la barre des calques en français, étiquette trop large en français, bouton « Épingler » rogné, infobulle de biome sur la zone pendant le tracé, indication coupée.
- **Vérifié** (fenêtres cachées ; GameTests client sous le verrou) :
  - **26.3** : `./gradlew build` : 323 tests JUnit, 1 ignoré (benchmark), 0 échec ; « All 23 required tests passed » (dont `PinsAreaCommandGameTest` : 2 cités antiques générées par le serveur entre -2500 et 2500, 2 Pins, mineshafts au-delà du plafond) ; `:fabric:runClientGameTest` (suite complète, `AreaPinsClientGameTest` avant `PinsClientGameTest`), `:fabric:runXaeroClientGameTest` passent ; `:neoforge:runClientSmoke` : `CHUNKBASEMOD_SMOKE PASS`.
  - **26.2** : `./gradlew build -Pmc=26.2` (« All 22 required tests passed », la commande comprise) et `:fabric:runClientGameTest -Pmc=26.2` passent. 26.1.2 pas lancé (pas demandé).
- **Limites et risques** :
  - Une très grande zone dézoomée calcule beaucoup de régions (ex. 10 000 × 10 000 blocs ≈ 400 régions par kind) : quelques secondes, en arrière-plan.
  - Glisser sur la carte ne déplace plus la vue tant que l'outil est ouvert (flèches, molette, ou fermer l'outil).
  - Les Pins sont à Y = 64 (la hauteur réelle de la structure n'est pas calculée).
  - **Vérification manuelle** : pas faite par moi (aucune entrée OS).
