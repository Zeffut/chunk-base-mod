# 25: Crack à la demande, piloté depuis la Seed Map

**What to build:**
- Demande du propriétaire : aujourd'hui le Crack est actif par défaut et entièrement automatique (en multijoueur sans seed connue, il relève les structures dès la connexion et calcule dès qu'il a assez de données). Il doit être **éteint par défaut** et piloté depuis la Seed Map.
- **Éteint par défaut** : aucune structure relevée pour le Crack et aucun calcul tant que le joueur ne l'a pas lancé. Les installations qui ont écrit `crack.enabled=true` (simple valeur par défaut) se retrouvent éteintes aussi : nouvelle clé de réglage, l'ancienne est abandonnée. Le relevé des Features Observed (ticket 21) ne change pas (affichage seul).
- **Seed Map, page « World Seed inconnue / rejetée »** (multijoueur, là où est la saisie du ticket 22) : un bouton « Lancer le cracker de seed » qui démarre le relevé (structures croisées, piliers de l'End dans l'End, Observations déjà gardées dans le Seed Profile reprises).
- **Pendant le relevé, une liste des conditions en direct**, par chemin :
  - lifting : structures par type (pyramides du désert et de la jungle, huttes de sorcière, igloos, épaves) et bits x/40, « environ N structures de plus » ; filtres (trésor enfoui, monument, trial chambers, end city) comptés à part ; Hashed Seed reçue du serveur ou non ;
  - piliers de l'End : vus ou non, bits de structures de tout type x/32 ;
  - une courte indication d'où chercher.
- **Bouton « Cracker la seed »**, grisé avec la raison tant qu'aucun chemin n'a ses conditions ; une fois pressé, le calcul tourne avec une barre de progression (pourcentage de l'espace de recherche parcouru, temps écoulé / restant estimé) et un bouton « Annuler ». Puis la vérification comme aujourd'hui, et la carte s'affiche. Le Crack ne lance plus jamais le calcul seul : seulement par ce bouton (ou la commande).
- **« Arrêter »** : arrête le relevé (les Observations restent dans le Seed Profile).
- **Commandes** : `/chunkbasemod crack start|compute|stop|status` (et `/cbm`), en gardant pause/resume/reset cohérents (décision documentée).
- **Réglages** : l'ancienne ligne Crack on/off devient « Relever les structures automatiquement en rejoignant un serveur dont la seed est inconnue », éteinte par défaut ; le calcul demande toujours le bouton.
- **Petites corrections** :
  - a. L'infobulle « Nether : X … Z … » est lue comme un biome : « Portail du Nether : X … Z … » (en_us, fr_fr).
  - b. Brigadier signale à chaque connexion une ambiguïté entre `seed forget` et `seed <seed>` : arbre de commandes sans chevauchement, `/cbm seed <nombre>` gardé si possible, aide, langues et README à jour.
  - c. « Missing structure template: minecraft:ancient_city/walls/intact_horizontal_wall_stairs_5 » dans l'instance moddée du propriétaire, et des avertissements sur les namespaces du jar d'Essential depuis le thread « seed verifier » : `VanillaWorldgen` ne doit lire que le data pack vanilla (ADR-0002), et un template manquant ne doit pas inonder le journal.

**Blocked by:** none

**Status:** in-progress

- [x] Tests JUnit par la façade : éteint par défaut ; le relevé ne lance pas le calcul ; calcul refusé avec une raison tant que les conditions manquent ; transitions start / stop / compute / annuler ; migration du réglage
- [x] GameTests client du Crack passés au nouveau flux, dont au moins un qui lance le cracker par le vrai bouton (vrais clics) et presse « Cracker la seed » ; captures de la liste des conditions et de la barre de progression
- [x] `PinsClientGameTest` reste la dernière classe des GameTests client
- [x] Corrections a, b, c
- [x] spec, ADR-0003 / 0006 si la sémantique change, README
- [x] `./gradlew build`, `:fabric:runClientGameTest`, `:fabric:runClientGameTest -PwithoutJourneyMap`, `:fabric:runXaeroClientGameTest`
- [ ] Vérification manuelle

## Comments

**Décisions (agent, 2026-12-02).**
- Le relevé lancé est retenu par serveur dans le Seed Profile (`"collecting"` ; l'ancien `"paused"` est ignoré, donc un Crack d'avant le ticket repart éteint). Le relevé automatique est un réglage global (`crack.auto_collect`, éteint) ; « Arrêter » l'emporte sur lui jusqu'à la fin de la session.
- Le calcul est demandé pour la session : il suit les nouvelles Observations jusqu'à « Annuler », « Arrêter », `reset` ou la World Seed confirmée ; il ne repart jamais seul.
- `crack.enabled` est abandonné (retiré du fichier à la relecture) : un `true` écrit comme simple défaut ne rallume rien. `crack enable|disable` disparaissent ; `pause`/`resume` restent comme alias de `stop`/`start`.
- Brigadier : `seed forget`, `seed set <texte>` et `seed <nombre>` (argument long) ne se chevauchent plus ; `/cbm seed 1` marche toujours. Un GameTest client vérifie `findAmbiguities` sur l'arbre réel.
- Correction c : `VanillaWorldgen` lit `ServerPacksSource.createVanillaPackSource()` directement, sans PackRepository (Fabric et d'autres mods y ajoutent leurs packs) ; GameTest serveur `VanillaDataPackGameTest` (namespaces lus = `minecraft` seul ; le template `intact_horizontal_wall_stairs_5`, absent du jar vanilla lui-même, reste vide et n'est cherché qu'une fois par id). Ce test passait déjà avant le changement dans l'environnement de test (sans Essential) : le cas de l'instance du propriétaire n'est pas reproduit ici.
- La page « World Seed inconnue » se compacte quand le panneau ne tient pas (fenêtre 854x480) : seul le titre reste au-dessus de la saisie, l'indication disparaît pendant le calcul, et les lignes redondantes (raison du bouton grisé, Structure Seeds restantes) sautent faute de place. Les GameTests vérifient que les boutons et la barre restent à l'écran.

**Vérifications (agent, 2026-12-03, après rebase sur main 6a8371a, fenêtre cachée).** `./gradlew build` : JUnit 239 tests après rebase (0 échec, 0 erreur, 1 ignoré), GameTests serveur 22/22. `:fabric:runClientGameTest`, `-PwithoutJourneyMap` et `:fabric:runXaeroClientGameTest` : BUILD SUCCESSFUL. Les captures à 854x480 montrent la liste des conditions, les boutons et la barre de progression à l'écran (`crack_checklist_collecting`, `crack_checklist_ready`, `crack_progress_bar`). Reste la vérification manuelle par le propriétaire (case laissée ouverte).
