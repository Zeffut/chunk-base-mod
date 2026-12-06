# 36: La carte retient les choix du joueur

**What to build:**
- Signalé par le joueur : « quand on ferme et qu'on réouvre, ça n'enregistre pas nos choix ». Aujourd'hui plusieurs choix ne vivent que le temps de la session de jeu :
  - les biomes surlignés (ticket 30) et les types cochés dans « Plus proche », par dimension (`MapToolbar.HIGHLIGHTED`, `NEAREST_KINDS`, statiques) ;
  - les calques affichés ou cachés depuis la barre des calques (`SeedMapScreen`, « for this session only »), alors que les Réglages ont leur propre défaut `layer.<id>.default` ;
  - la barre des calques repliée ou non (`LayerSidebar`) ;
  - le zoom.
- Décisions (défauts retenus, à consigner dans le ticket) :
  - stockage global dans `config/chunkbasemod/chunkbasemod.properties` via `Settings` (ce sont des préférences d'affichage, pas des données d'un monde) ; clés par dimension pour les biomes et types (`map.highlighted.<dimension>`, `map.nearest.<dimension>`, listes d'identifiants, les inconnus ignorés à la lecture) ;
  - cocher/décocher un calque dans la barre change son défaut `layer.<id>.default` : un seul état, celui qu'on voit, retenu partout (Réglages et carte d'accord) ;
  - `map.sidebar_folded`, `map.zoom` (borné aux limites du zoom) ; la carte s'ouvre toujours centrée sur le joueur ;
  - écrit sur le disque au changement (ou à la fermeture de l'écran), jamais à chaque frame.
- Vérifier aussi que les réglages déjà persistés (palette, masquer complétées, détails du panneau) survivent vraiment à un redémarrage dans un jeu réel (fichier écrit et relu) ; corriger si non.
- README, spec et aide à jour si besoin ; anglais et français.

**Blocked by:** —

**Status:** in progress

- [ ] Test : lecture/écriture des nouvelles clés (listes par dimension, identifiants inconnus, zoom borné, valeurs absentes = défauts)
- [ ] Test : un calque basculé dans la barre change son défaut
- [ ] GameTest client : choisir biomes, types de Plus proche, calques, barre repliée, zoom ; fermer et rouvrir la carte ; puis recharger les réglages depuis le fichier (redémarrage simulé) ; tout est revenu
