# 21: Features Observed en jeu

**What to build:**
- Story 28 de la spec : les Features que le joueur a réellement vues en jeu sont marquées **Observed** sur la Seed Map ; les autres restent **Predicted** (GLOSSARY, « Predicted vs Observed »).
- Les structures reconnues dans les chunks reçus par le client (finders du Crack, ticket 16 et 17 : pyramides, huttes, igloos, épaves, trésors enfouis, monuments, trial chambers, end cities) deviennent des Observations de Feature, dans tous les mondes (solo et multijoueur), que la World Seed soit connue ou non.
- Une Feature Observed est connue comme une Feature Completed : dimension + Feature Kind + chunk de départ. Une Observation faite avant que le seed soit trouvé marque la Feature dès qu'elle est prédite.
- Les Observations sont persistées dans le Seed Profile (format 5, liste `observed`, compatibilité ascendante comme `completed`), écrites par lots hors du thread client.
- Sur la carte : une pastille « œil » propre à Seed Atlas sur l'icône (coin haut droit, distincte de la coche verte Completed), et « Observée » / « Prédite » dans l'infobulle de la Feature. Langues en_us et fr_fr.

**Blocked by:** 13, 16

**Status:** ready-for-agent

- [ ] Test : une Observation marque Observed la bonne Feature (estimée et vérifiée), et seulement elle (kind, dimension, chunk)
- [ ] Test : persistance relue par une nouvelle instance ; doublons ignorés ; écritures regroupées
- [ ] Test : format 5, champs et entrées d'une version future conservés, profil de format 4 lu sans Observations
- [ ] GameTest client : monde solo de seed connue, le joueur près d'une structure réelle, la Seed Map la montre Observed (pastille comptée sur capture), et l'Observation survit à la réouverture du monde
- [ ] `./gradlew build` et `./gradlew :fabric:runClientGameTest` verts
- [ ] Vérification manuelle
