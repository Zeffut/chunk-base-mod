# 38: Supprimer un Waypoint dans le Map Mod supprime sa Pin

**What to build:**
- Demande du joueur : « quand on supprime les waypoints dans Xaero's, ça doit supprimer les pins liées ». Aujourd'hui la Pin reste, et Xaero's la redonne au prochain monde ouvert (`Pins.reexport`, ADR-0004) : le waypoint supprimé revient.
- Décisions (défauts retenus, à consigner dans le ticket et dans un avenant à l'ADR-0004) :
  - **Xaero's** : les Waypoints exportés sont des « third-party waypoints » gardés en mémoire. Quand un Waypoint exporté par Chunk Base Mod disparaît de Xaero's par une action du joueur (suppression dans l'interface de Xaero's), la Pin liée est supprimée. Détection par un crochet sur la suppression si les internes s'y prêtent (mixin dans `compat.xaero`, `remap = false`, optionnel `require = 0`), sinon en comparant à chaque tick client (bon marché) les Waypoints exportés encore présents dans le même monde/ensemble Xaero's.
  - **Jamais de faux positif** : changement de monde, de dimension ou de sous-monde Xaero's, Xaero's pas encore prêt, réexport en cours, Xaero's coupé après une erreur, export désactivé dans les Réglages → aucune Pin supprimée. Dans le doute, on garde la Pin.
  - **JourneyMap** : même règle, par l'événement de suppression de Waypoint de son API (si le Waypoint supprimé est un des nôtres, par son guid) ; l'ADR disait « ne recrée pas un Waypoint que le joueur a supprimé », désormais la Pin suit.
  - Une Pin d'un groupe (ticket 37) : seule cette Pin est supprimée, le groupe garde les autres.
  - Le joueur est prévenu par un toast « Pin … supprimée avec son waypoint » avec **Annuler** (restaure la Pin et son Waypoint).
  - Supprimer la Pin dans Chunk Base Mod supprime déjà le Waypoint ; vérifier que ça marche toujours et qu'il n'y a pas de boucle.
- Anglais et français ; README à jour.

**Blocked by:** —

**Status:** done (sauf vérification manuelle)

- [x] Test : la façade `Pins` supprime la Pin dont le Waypoint a été supprimé dans un Map Mod, et seulement elle (groupe, autres mondes, autres exportateurs) ; Annuler la restaure
- [x] Test : aucun effacement quand l'exportateur n'est pas prêt, coupé, désactivé, ou pendant un changement de monde/dimension
- [x] GameTest client Xaero's (vrai Xaero's) : supprimer un waypoint exporté via les internes de Xaero's comme le ferait son interface → Pin supprimée, toast ; changer de dimension et revenir → aucune Pin perdue
- [x] GameTest client JourneyMap : supprimer le Waypoint par l'API → Pin supprimée

## Comments

- **Décisions** (prises seul, mode autonome) :
  - **Xaero's, lu avec javap** (Minimap 26.6.2, World Map 1.47.2) : sa liste des waypoints (`GuiWaypoints`) et sa World Map (`SupportXaeroMinimap.deleteWaypoint`) ne retirent pas un waypoint tiers : elles le marquent supprimé (`Waypoint#setThirdPartyDeleted(true)`, gardé dans la config Xaero's du monde) et le cachent. Ce marqueur est le seul signe retenu (`XaeroWaypointExporter.deletedByPlayer`), lu à chaque tick, **sans mixin** ; jamais l'absence d'un waypoint. Supprimer la Pin retire le waypoint marqué (`ThirdPartyWaypoints.remove`), donc Annuler le redonne visible.
  - **JourneyMap** : `WaypointEvent` `DELETED` de son API (abonné dans le plugin), pour un Waypoint du mod `chunkbasemod`. JourneyMap le lance aussi quand il retire nos Waypoints de lui-même (`pruneAddonSelfEntries` quand un serveur n'autorise que ses Waypoints, rechargement des Waypoints du serveur) et quand l'adaptateur remplace un Waypoint (mise à jour = retrait + ajout) : ne compte qu'une suppression faite **pendant qu'un écran de JourneyMap est ouvert**, hors des retraits de l'adaptateur, puis confirmée au tick suivant (même monde cartographié, Waypoint absent). Un Waypoint retiré autrement laisse sa Pin (sans Waypoint, pas refait).
  - **Façade** : `WaypointExporter.deletedByPlayer` (défaut : jamais), `Pins.followDeletions(exporterId)` (supprime chaque Pin signalée, seule, avec ses Waypoints des autres Map Mods, une sauvegarde), lancée par `WaypointCatchUp` à chaque tick stable : jamais le tick d'un rattrapage (nouveau monde, nouvelles Pins, export rallumé), ni sans monde cartographié, export désactivé ou adaptateur coupé.
  - **Prévenir et Annuler** : le joueur est dans l'écran du Map Mod, où le toast de la Seed Map ne se voit pas : **toast du jeu** (« Pin « Ruin » supprimé avec son waypoint » / « Annuler : /cbm pins undo ») et **ligne de chat** avec **[Annuler]** qui tape `/cbm pins undo` (nouvelle commande, dans l'aide) ; elle remet les Pins de la dernière suppression (`Pins.restoreAll`, déjà utilisé par le ticket 37), une fois, si ce sont les Pins ouvertes.
  - Pas de boucle : supprimer une Pin dans Chunk Base Mod lui retire ses Waypoints, plus rien à suivre (testé).
  - Avenant à l'ADR-0004, README (Map mods, commande), `GLOSSARY.md` (Waypoint), anglais et français.
- **Captures** (regardées) : `fabric/build/run/xaeroClientGameTest/screenshots/0000_xaero_waypoint_deleted.png` (ligne de chat avec [Undo]), `fabric/build/run/clientGameTest/screenshots/0085_journeymap_waypoint_deleted.png` (toast du jeu par-dessus l'écran de JourneyMap ; sa touche ouvre ici l'écran « About JourneyMap », un écran de JourneyMap aussi).
- **Vérifié** (fenêtres cachées ; GameTests client sous le verrou) :
  - **26.3** : `./gradlew build` : 342 tests JUnit, 1 ignoré, 0 échec ; « All 23 required tests passed » ; `:fabric:runClientGameTest` (suite complète, `PinsClientGameTest` toujours dernier) et `:fabric:runXaeroClientGameTest` passent ; `:neoforge:runClientSmoke` : `CHUNKBASEMOD_SMOKE PASS`.
  - **26.2** : `./gradlew build -Pmc=26.2` (« All 22 required tests passed »), `:fabric:runClientGameTest -Pmc=26.2` et `:fabric:runXaeroClientGameTest -Pmc=26.2` passent. 26.1.2 pas lancé (pas demandé).
- **Limites et risques** :
  - Internes de Xaero's (ARR) : si le marqueur change de nom, l'erreur coupe l'adaptateur pour la session (rien n'est supprimé).
  - Un waypoint déjà marqué supprimé avant ce ticket (config Xaero's gardée) supprime sa Pin au premier monde ouvert, avec toast et Annuler : c'était bien une suppression du joueur.
  - Waypoint supprimé dans Xaero's pendant que son export est désactivé : la Pin reste, et part quand l'export est rallumé (le marqueur est toujours là).
  - « Effacer les waypoints tiers » des options de Xaero's les retire sans marqueur : les Pins restent (redonnées au prochain monde).
  - JourneyMap : une suppression hors de ses écrans (commande, autre mod) ne supprime pas la Pin ; le GameTest supprime par l'API pendant qu'un écran de JourneyMap est ouvert, il ne clique pas son bouton.
  - `/cbm pins undo` ne remet que la dernière suppression, pas après un changement de monde.
  - **Vérification manuelle** : pas faite par moi (aucune entrée OS).
