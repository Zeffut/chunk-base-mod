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

**Status:** in progress

- [ ] Test : la façade `Pins` supprime la Pin dont le Waypoint a été supprimé dans un Map Mod, et seulement elle (groupe, autres mondes, autres exportateurs) ; Annuler la restaure
- [ ] Test : aucun effacement quand l'exportateur n'est pas prêt, coupé, désactivé, ou pendant un changement de monde/dimension
- [ ] GameTest client Xaero's (vrai Xaero's) : supprimer un waypoint exporté via les internes de Xaero's comme le ferait son interface → Pin supprimée, toast ; changer de dimension et revenir → aucune Pin perdue
- [ ] GameTest client JourneyMap : supprimer le Waypoint par l'API → Pin supprimée
