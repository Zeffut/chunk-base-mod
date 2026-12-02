# 21: Features Observed en jeu

**What to build:**
- Story 28 de la spec : les Features que le joueur a réellement vues en jeu sont marquées **Observed** sur la Seed Map ; les autres restent **Predicted** (GLOSSARY, « Predicted vs Observed »).
- Les structures reconnues dans les chunks reçus par le client (finders du Crack, ticket 16 et 17 : pyramides, huttes, igloos, épaves, trésors enfouis, monuments, trial chambers, end cities) deviennent des Observations de Feature, dans tous les mondes (solo et multijoueur), que la World Seed soit connue ou non.
- Une Feature Observed est connue comme une Feature Completed : dimension + Feature Kind + chunk de départ. Une Observation faite avant que le seed soit trouvé marque la Feature dès qu'elle est prédite.
- Les Observations sont persistées dans le Seed Profile (format 5, liste `observed`, compatibilité ascendante comme `completed`), écrites par lots hors du thread client.
- Sur la carte : une pastille « œil » propre à Seed Atlas sur l'icône (coin haut droit, distincte de la coche verte Completed), et « Observée » / « Prédite » dans l'infobulle de la Feature. Langues en_us et fr_fr.

**Blocked by:** 13, 16

**Status:** done

- [x] Test : une Observation marque Observed la bonne Feature (estimée et vérifiée), et seulement elle (kind, dimension, chunk)
- [x] Test : persistance relue par une nouvelle instance ; doublons ignorés ; écritures regroupées
- [x] Test : format 5, champs et entrées d'une version future conservés, profil de format 4 lu sans Observations
- [x] GameTest client : monde solo de seed connue, le joueur près d'une structure réelle, la Seed Map la montre Observed (pastille comptée sur capture), et l'Observation survit à la réouverture du monde
- [x] `./gradlew build` et `./gradlew :fabric:runClientGameTest` verts
- [ ] Vérification manuelle

## Comments

**Livré (branche `ticket-21-observed-features`) :**
- **Modèle** (`common/map/ObservedFeatures`) : `open(PlayedWorld, SeedProfiles, Executor)`, `observe(StructureObservation)` (vrai si nouvelle), `isObserved(Feature)`. Identité commune avec Completed : `SeedProfiles.FeatureMark` (ex-`CompletedMark`, renommé) = dimension + id du Feature Kind + chunk de départ. Les finders donnent déjà le chunk de départ exact de vanilla (`StructureStart#getChunkPos`, vérifié par `StructureFindersGameTest`), le même que celui des Features prédites (estimées comme vérifiées) : correspondance directe, sans tolérance de ±1 chunk (fausse pour les trésors enfouis, un par chunk). Kinds du Crack vers kinds de la carte : `JUNGLE_PYRAMID` devient `jungle_temple`, `END_CITY` est dans l'End, les autres ont le même id. Une Observation ne dépend pas de la World Seed : faite avant que le seed soit trouvé, elle marque la Feature dès qu'elle est prédite.
- **Persistance** : Seed Profile **format 5**, liste optionnelle `"observed"` de la même forme que `"completed"` (champ inconnu gardé sur l'entrée, entrée illisible gardée, format plus récent gardé, écriture atomique inchangée). Un profil de format 1 à 4 n'a pas d'Observations et passe au format 5 à la première écriture. Les listes Completed et Observed partagent le même code (`marks` / `saveMarks`).
- **Threading et écritures** : `observe` est appelé sur le thread des finders ; une nouvelle Observation met une écriture en file sur l'exécuteur du Seed Profile (`SeedSession.VERIFIER`, mono-thread, déjà utilisé pour les écritures du Crack) sauf si une écriture est déjà en attente : toutes les Observations arrivées avant qu'elle s'exécute partent en une seule écriture. Pas d'écriture par chunk (seulement à une structure nouvelle), jamais sur le thread client.
- **Relevé** (`SeedSession`) : le `StructureObserver` tourne maintenant dans **tout** monde (solo ou serveur, seed connu ou non, Overworld et End comme avant). Le Crack ne reçoit les structures (et les piliers) que tant qu'il en veut (non confirmé, non en pause), comme avant ; le rescan à la reprise du Crack ne change pas.
- **Carte** : pastille « œil » 8 × 8 dessinée par Seed Atlas (fond bleu `0xFF3C8CE6`, œil blanc, pupille sombre) au coin haut droit de l'icône, distincte de la coche verte Completed (coin bas droit) ; les deux peuvent coexister. Infobulle : « Observed: seen in game » / « Observée : vue en jeu » (aqua) ou « Predicted from the seed, not seen in game yet » / « Prédite par la seed, pas encore vue en jeu » (gris). `SeedMapScreen.drawnObservedFeatures()` pour les tests. Pas de ligne de légende dans la barre des Layers : l'infobulle suffit et la barre est déjà pleine.

**Vérifié :**
- `./gradlew build` vert (5 min 34 s) : 203 tests JUnit, 0 échec (1 ignoré, déjà présent) ; 21 GameTests serveur passés. Nouveaux tests : `ObservedFeaturesTest` (5 : Observation qui marque la bonne Feature, estimée et vérifiée, pas un autre chunk ni un autre kind ; jungle pyramid = jungle temple, end city dans l'End ; relue par une nouvelle instance et dans le bon monde seulement ; doublon ignoré ; trois Observations en une écriture, une suivante en remet une) ; `SeedProfilesTest` (+3 : JSON exact du format 5 à côté de completed ; champ et entrée d'une version future gardés, format 9 gardé ; profil de format 4 sans Observations, Completed gardées, réécrit en format 5).
- `./gradlew :fabric:runClientGameTest` vert (3 min 55 s, 13 classes). `ObservedFeaturesClientGameTest` (avant `PinsClientGameTest`) : monde solo normal de seed 8675309 (réglages non uniformes, sinon pas de structures), la première desert pyramid que le serveur intégré démarre (chunk −96, −77) ; joueur spectateur téléporté dessus : Observée 0,5 s après ; la Seed Map la dessine Observed (1 des 6 Features dessinées, les autres restent Predicted), 94 pixels de pastille ; monde fermé et rouvert : l'Observation est toujours là.
- Capture : `fabric/build/run/clientGameTest/screenshots/0049_observed_feature.png` (numéro selon l'ordre de la suite).

**Limites :**
- Seules les structures que les finders du Crack reconnaissent sont observables : desert pyramids, jungle temples, swamp huts, igloos, shipwrecks, buried treasures, ocean monuments, trial chambers (Overworld) et end cities (End). Villages, outposts, mansions, ancient cities, strongholds, structures du Nether… restent Predicted : pas de finder exact et bon marché pour eux.
- Le relevé tourne maintenant aussi en solo et une fois le seed confirmé (thread de priorité minimale, file bornée) : coût CPU léger en plus.
- Une Observation n'est jamais retirée (pas de commande ni de bouton) ; `/seedatlas crack reset` ne la touche pas.
- La pastille est un œil bleu, proche par l'idée de l'icône des strongholds (œil de l'Ender), mais plus petite et sur fond bleu.

**Reste manuel (case non cochée) :** en client de dev, explorer près de quelques structures et regarder la pastille à d'autres échelles d'interface, lire l'infobulle en français.
