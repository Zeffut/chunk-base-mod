# 13: Features marquées Completed

**What to build:**
- Depuis la Seed Map, le joueur marque une Feature Completed (et peut la démarquer).
- Les Features Completed sont affichées atténuées, avec une option pour les masquer. La marque est persistée dans le Seed Profile.

**Blocked by:** 10, 14

**Status:** ready-for-agent

- [x] Test : la marque est persistée et rechargée pour la bonne Feature
- [ ] Vérification manuelle

## Comments

**Livré (branche `ticket-13-completed`) :**
- **Interaction (décidée seul)** : **Maj + clic droit** sur l'icône d'une Feature la marque Completed, ou la démarque si elle l'est. Le clic droit seul garde son sens (créer un Pin, ouvrir le panneau Pins sur un Pin), le clic gauche aussi (marquer un point, Mesurer). Maj + clic droit hors d'une Feature (ou sur le world spawn) fait comme un clic droit. Pas de menu contextuel : il aurait ajouté un clic à la création des Pins. Le changement est annoncé dans le chat (« Village en X −268  Z 349 marquée terminée »). L'infobulle d'une Feature dit « Terminée » et rappelle le geste (« Maj + clic droit : marquer terminée / retirer la marque »). **Au clavier** : une fois une Feature trouvée, le panneau **Plus proche** montre un bouton « Marquer terminée » / « Retirer la marque » (Tab, Entrée). C'est aussi le parcours naturel : trouver, y aller, marquer, chercher la suivante.
- **Modèle** (`common/map/CompletedFeatures`) : `open(PlayedWorld, SeedProfiles)`, `isCompleted(Feature)`, `setCompleted(Feature, boolean)`, sauvegardé tout de suite. Une Feature est connue par **dimension + Feature Kind + chunk de départ** (`SeedProfiles.CompletedMark.of(feature)`). La marque vaut donc pour l'estimée et pour la vérifiée, qui partagent le chunk mais pas le bloc affiché. Seulement les structures : le world spawn et les slime chunks ne se marquent pas. Ouvert avec les Pins à la connexion (`SeedSession.completed()`).
- **Seed Profiles, format 4** : liste optionnelle `"completed": [{"dimension": "minecraft:overworld", "kind": "village", "chunkX": -17, "chunkZ": 22}]` (kind en texte, pour qu'un kind d'une version future survive). Un champ inconnu d'une entrée reste sur l'entrée, une entrée illisible reste dans la liste, un numéro de format plus récent est gardé. L'écriture atomique ne change pas. Un profil de format 1 à 3 n'a simplement pas de Features Completed, et il passe au format 4 à la première écriture.
- **Réglage** `map.hide_completed` (faux par défaut, `Settings.HIDE_COMPLETED`, `hideCompleted()`), ligne « Masquer les structures terminées » dans la section Carte de l'onglet Réglages, avec une infobulle. Désactivé : les Features Completed sont dessinées atténuées (teinte 0x55) avec une pastille verte à coche blanche (8 × 8 px, coin bas droit de l'icône, dessin propre à Seed Atlas). Activé : elles ne sont plus dessinées, et **Plus proche les saute** : `SeedMap.nearest(kind, x, z, rayon, Predicate<Feature> skipped)`, sans toucher aux Features en cache de la carte.
- Langues en_us et fr_fr (« Completed » / « Terminée » côté joueur).

**Vérifié :**
- `./gradlew build` vert (6 min 34 s) : 190 tests JUnit, 0 échec ; 21 GameTests serveur passés. Nouveaux tests : `CompletedFeaturesTest` (marque relue par une nouvelle instance pour la bonne Feature seulement, pas pour une autre du même kind ni dans un autre monde ; l'estimée et la vérifiée partagent la marque ; démarquer est persisté ; même chunk mais autre dimension ou autre kind = autre Feature) ; `SeedProfilesTest` (JSON exact du format 4 à côté du seed et des Pins ; champ et entrée d'une version future conservés, format 7 gardé ; profil de format 3 sans Features Completed, Pins gardés, réécrit en format 4) ; `SettingsTest` (`map.hide_completed=false` par défaut dans le fichier, `true` écrit puis relu) ; `SeedMapFeaturesTest` (une recherche qui saute la Feature Completed trouve la suivante, (1048, 8) à 448 blocs ; sans filtre, la Completed est toujours trouvée).
- `./gradlew :fabric:runClientGameTest` vert (3 min 30 s, 11 classes). `CompletedFeaturesClientGameTest` (monde normal, seed 8675309), avant `PinsClientGameTest`, avec de vrais clics :
  - **Maj + clic droit** sur l'icône du village vérifié (−268, 349 ; chunk −17, 22) : il est marqué Completed, aucun Pin n'est créé, et il est dessiné comme Completed (124 pixels de pastille, 0 avant).
  - Clic sur l'onglet Réglages, puis sur « Masquer les structures terminées », puis retour à la Carte : le village n'est plus dessiné, les autres Features le sont, 0 pixel de pastille.
  - Plus proche (Trouver) trouve alors un autre village, (−321, −319) à 523 blocs.
  - **Monde fermé et rouvert** : la marque est toujours là, et le village est redessiné atténué avec sa pastille (124 pixels).
  - Plus proche (non masqué) retrouve ce village ; un clic sur « Retirer la marque » le démarque, et le bouton redevient « Marquer terminée ».
- Captures : `fabric/build/run/clientGameTest/screenshots/0028_completed_before.png`, `0029_completed_dimmed.png`, `0030_completed_hidden.png`, `0031_completed_after_reload.png` (numéros selon l'ordre de la suite).

**Limites :**
- Le réglage de masquage est persistant (onglet Réglages), pas une bascule de session dans la barre latérale.
- Une Feature masquée ne se démarque qu'après avoir désactivé le masquage.
- Le cadre jaune de Plus proche reste dessiné sur une Feature qu'on vient de marquer puis de masquer, jusqu'à la recherche suivante.
- Le chat annonce chaque marque (pas de réglage pour le couper).
- Les marques sont propres au Seed Profile (monde joué), pas à la World Seed. Si le seed d'un monde change, les marques restent attachées aux chunks.

**Reste manuel (case non cochée) :** en client de dev, marquer quelques structures à l'œil (lisibilité de la pastille à d'autres échelles d'interface), vérifier le message du chat en français, et utiliser le bouton du panneau Plus proche au clavier seul (Tab puis Entrée).

