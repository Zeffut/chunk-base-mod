# Seed Sources ordonnées, et toute World Seed est vérifiée avant usage

La World Seed d'un monde peut venir de plusieurs Seed Sources, essayées dans cet ordre :

1. **Monde solo** : lue directement depuis le serveur intégré.
2. **Seed Profile** déjà enregistré pour ce serveur.
3. **Mod tiers de crack** : SeedcrackerX, via son API `pushWorldSeed`, en dépendance optionnelle.
4. **Crack intégré**.
5. **Saisie manuelle** par commande ou dans l'écran.

Le Crack intégré arrive dans un second jalon. Il réutilisera le code de SeedcrackerX (MIT, attribution conservée), adapté à notre modèle d'Observations : réécrire un cracker de zéro coûterait des mois, et SeedcrackerX est maintenu jusqu'en 26.3. En attendant, le pont SeedcrackerX donne déjà le crack automatique à qui l'installe.

Quelle que soit la Seed Source, une seed venue du multijoueur est confrontée aux Observations (Hashed Seed et biomes observés autour du joueur) avant d'être enregistrée dans un Seed Profile. Les serveurs équipés d'anti-seedcrack falsifient la Hashed Seed et les salts : on préfère afficher « seed non confirmée » plutôt qu'une carte fausse présentée comme vraie.
