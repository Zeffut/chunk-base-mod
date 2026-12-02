# Seed Sources ordonnées, Crack intégré dès la v1, et toute World Seed est vérifiée avant usage

La World Seed d'un monde peut venir de plusieurs Seed Sources, essayées dans cet ordre :

1. **Monde solo** : lue directement depuis le serveur intégré.
2. **Seed Profile** déjà enregistré pour ce serveur.
3. **Crack intégré**.
4. **Saisie manuelle** par commande ou dans l'écran.

Le **Crack intégré fait partie de la v1** (décision de l'utilisateur, 2026-12-02). Il reprend la logique de SeedcrackerX (MIT, attribution conservée dans `THIRD_PARTY_NOTICES.md`), décrite dans ADR-0006 : relever des structures dans les chunks chargés, retrouver la Structure Seed de 48 bits, puis les 16 bits hauts grâce à la Hashed Seed. On ne fait **pas** de pont vers un SeedcrackerX installé à côté : deux crackers en parallèle feraient doublon, et le mod doit suffire seul.

Quelle que soit la Seed Source, une seed venue du multijoueur est confrontée aux Observations (Hashed Seed et biomes observés autour du joueur) avant d'être enregistrée dans un Seed Profile. Les serveurs équipés d'anti-seedcrack falsifient la Hashed Seed et les salts : on préfère afficher « seed non confirmée » plutôt qu'une carte fausse présentée comme vraie.

**Hashed Seed falsifiée ou absente (ticket 19).** Quand la Hashed Seed ne correspond à aucune des Structure Seeds restantes (au plus 1000), ou qu'aucune n'est reçue, le Crack teste les 2^16 World Seeds de chacune contre les biomes observés, avec la même règle que Seed Resolution (au moins 16 Observations, au plus 10 % d'écarts). Une seule World Seed retenue est proposée comme Seed Source « Crack ». Seed Resolution la classe alors selon sa table habituelle : Candidate « Hashed Seed falsifiée » si une Hashed Seed a été reçue, Confirmed si aucune ne l'a été. Une Hashed Seed fausse ne confirme donc jamais, même quand les biomes sont exacts : les salts du serveur peuvent l'être aussi.

## Considered Options

- Pont vers SeedcrackerX (API `pushWorldSeed`) : abandonné, voir le ticket 05 (`wontfix`).
