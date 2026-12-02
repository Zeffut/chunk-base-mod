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

- [ ] Tests JUnit par la façade : éteint par défaut ; le relevé ne lance pas le calcul ; calcul refusé avec une raison tant que les conditions manquent ; transitions start / stop / compute / annuler ; migration du réglage
- [ ] GameTests client du Crack passés au nouveau flux, dont au moins un qui lance le cracker par le vrai bouton (vrais clics) et presse « Cracker la seed » ; captures de la liste des conditions et de la barre de progression
- [ ] `PinsClientGameTest` reste la dernière classe des GameTests client
- [ ] Corrections a, b, c
- [ ] spec, ADR-0003 / 0006 si la sémantique change, README
- [ ] `./gradlew build`, `:fabric:runClientGameTest`, `:fabric:runClientGameTest -PwithoutJourneyMap`, `:fabric:runXaeroClientGameTest`
- [ ] Vérification manuelle
