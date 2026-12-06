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

**Status:** done (sauf vérification manuelle)

- [x] Test : lecture/écriture des nouvelles clés (listes par dimension, identifiants inconnus, zoom borné, valeurs absentes = défauts)
- [x] Test : un calque basculé dans la barre change son défaut
- [x] GameTest client : choisir biomes, types de Plus proche, calques, barre repliée, zoom ; fermer et rouvrir la carte ; puis recharger les réglages depuis le fichier (redémarrage simulé) ; tout est revenu
- [x] 26.3 : `./gradlew build`, GameTests client, test de fumée NeoForge ; 26.2 : `build` et GameTests client
- [ ] Vérification manuelle

## Comments

- **Décisions** (prises seul, mode autonome) :
  - **Stockage** : tout dans `config/chunkbasemod/chunkbasemod.properties` via `Settings` (préférences d'affichage globales, pas par monde). Nouvelles clés : `map.zoom` (blocs par pixel, défaut 2, ramené dans [0.125, 512], illisible = défaut), `map.sidebar_folded`, `map.highlighted.<overworld|the_nether|the_end>` et `map.nearest.<...>` (identifiants séparés par des virgules ; vide = aucun ; absent = défaut : aucun biome, le premier type de la dimension). Nouveaux types de réglage `Setting.number` et `Setting.list` (une entrée illisible est ignorée, les autres gardées, sans doublon).
  - **Identifiants inconnus** : biome mal formé, type inconnu ou d'une autre dimension ignorés à la lecture ; un biome bien formé mais inconnu de la carte est écarté par l'outil Biome une fois la carte prête (pas avant, pour ne pas effacer le choix pendant le chargement).
  - **Calques** : un seul état, `layer.<id>.default`, lu et écrit par `ShownLayers` (nouvelle classe, testée) ; cocher dans la barre change le défaut des Réglages et l'inverse. « Tous » / « Aucun » font une seule écriture.
  - **Écriture** : biomes, types, calques et barre au changement (un clic = une écriture) ; zoom à la fermeture de l'écran (`removed`), jamais à chaque cran de molette. La carte s'ouvre toujours centrée sur le joueur.
  - **Réglages déjà persistés** : vérifiés écrits et relus (palette, masquer complétées, détails du panneau, aide vue) en JUnit par un nouveau `SettingsStore` et dans le GameTest client ; le fichier réel de l'instance OneClient contenait bien `map.controls_help_seen=true` : rien à corriger.
  - **GameTests** : ces choix survivant maintenant d'un test et d'un lancement à l'autre, chaque GameTest client commence par `MapChoices.reset` (défauts des choix de la carte). Info-bulle des calques dans les Réglages mise à jour (anglais, français).
- **Vérifié** (fenêtres cachées, GameTests client sous le verrou) : 26.3 `./gradlew build` (324 tests JUnit, 1 ignoré, 0 échec ; « All 22 required tests passed »), `:fabric:runClientGameTest` passe (dont `MapChoicesClientGameTest`), `:neoforge:runClientSmoke` : `CHUNKBASEMOD_SMOKE PASS` ; 26.2 `build -Pmc=26.2` (« All 21 required tests passed ») et `:fabric:runClientGameTest -Pmc=26.2` passent. Non lancés : 26.1.2 et `runXaeroClientGameTest`.
- **Limites et risques** : un jeu fermé brutalement (crash) perd le zoom de la session (écrit à la fermeture de l'écran) ; les clés des dimensions moddées ne sont pas retenues (pas de carte pour elles) ; les `:` des identifiants sont échappés (`minecraft\:plains`) par le format properties, lus aussi sans échappement à la main.
- **Vérification manuelle** : pas faite par moi (aucune entrée OS).

