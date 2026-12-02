# Seed Sources ordonnées, Crack intégré dès la v1, et toute World Seed est vérifiée avant usage

La World Seed d'un monde peut venir de plusieurs Seed Sources, essayées dans cet ordre :

1. **Monde solo** : lue directement depuis le serveur intégré.
2. **Seed Profile** déjà enregistré pour ce serveur.
3. **Crack intégré**.
4. **Saisie manuelle** par commande ou dans l'écran.

Le **Crack intégré fait partie de la v1** (décision de l'utilisateur, 2026-12-02). Il reprend la logique de SeedcrackerX (MIT, attribution conservée dans `THIRD_PARTY_NOTICES.md`), décrite dans ADR-0006 : relever des structures dans les chunks chargés, retrouver la Structure Seed de 48 bits, puis les 16 bits hauts grâce à la Hashed Seed. On ne fait **pas** de pont vers un SeedcrackerX installé à côté : deux crackers en parallèle feraient doublon, et le mod doit suffire seul.

**Éteint par défaut, piloté par le joueur (ticket 25).** Le Crack intégré est présent sur tout serveur mais ne relève aucune structure tant que le joueur ne l'a pas lancé (bouton « Start the seed cracker » de la Seed Map, `/chunkbasemod crack start`, ou le réglage « relevé automatique », éteint par défaut) ; le relevé lancé est retenu par serveur dans le Seed Profile. Il ne calcule jamais de lui-même : le joueur appuie sur « Crack the seed » (`crack compute`) une fois qu'une voie a ce qu'il lui faut, et peut annuler (`cancel`) ou arrêter (`stop`, qui garde les Observations). L'ancien interrupteur global `crack.enabled` est abandonné : un réglage resté à `true` ne rallume rien. Le relevé des Observed Features (ticket 21) n'en dépend pas.

Quelle que soit la Seed Source, une seed venue du multijoueur est confrontée aux Observations (Hashed Seed et biomes observés autour du joueur) avant d'être enregistrée dans un Seed Profile. Les serveurs équipés d'anti-seedcrack falsifient la Hashed Seed et les salts : on préfère afficher « seed non confirmée » plutôt qu'une carte fausse présentée comme vraie.

**Ce qu'« enregistrée » veut dire (ticket 20).** Seule une World Seed **Confirmed** est écrite dans le Seed Profile, quelle que soit sa Seed Source (saisie manuelle, mod tiers, Crack). Une Candidate, quelle qu'en soit la raison (en attente d'Observations, Hashed Seed falsifiée, génération non vanilla), ne vit qu'en mémoire pour la session : la Seed Map l'affiche avec l'avertissement « seed non confirmée ». La seed solo, lue sur le serveur intégré, est Confirmed d'office et enregistrée directement. Une seed enregistrée n'est jamais crue telle quelle : elle redevient la Seed Candidate de départ de la session suivante et est revérifiée. Si elle cesse d'être Confirmed (serveur réinitialisé, biomes d'une génération non vanilla), elle n'est ni effacée ni réécrite ; seul `/chunkbasemod seed forget` l'efface. Les Observations du Crack (structures, piliers de l'End) ne sont pas une World Seed : elles restent enregistrées.

Conséquence acceptée : sur un serveur qui falsifie la Hashed Seed, une seed n'est jamais Confirmed, donc jamais enregistrée. Le Crack la retrouve à chaque session à partir de ses Observations enregistrées et de nouveaux biomes ; une seed saisie à la main doit être ressaisie. Sur un serveur à génération non vanilla dont la Hashed Seed est vraie, la seed est Confirmed par la Hashed Seed avant que 16 biomes soient vus : elle est enregistrée à ce moment et reste enregistrée. Les profils d'une version précédente qui contiennent une seed « candidate » sont relus de la même façon : Seed Candidate de départ, revérifiée, réécrite « confirmed » si elle se confirme.

**Hashed Seed falsifiée ou absente (ticket 19).** Quand la Hashed Seed ne correspond à aucune des Structure Seeds restantes (au plus 1000), ou qu'aucune n'est reçue, le Crack teste les 2^16 World Seeds de chacune contre les biomes observés, avec la même règle que Seed Resolution (au moins 16 Observations, au plus 10 % d'écarts). Une seule World Seed retenue est proposée comme Seed Source « Crack ». Seed Resolution la classe alors selon sa table habituelle : Candidate « Hashed Seed falsifiée » si une Hashed Seed a été reçue, Confirmed si aucune ne l'a été. Une Hashed Seed fausse ne confirme donc jamais, même quand les biomes sont exacts : les salts du serveur peuvent l'être aussi.

## Considered Options

- Pont vers SeedcrackerX (API `pushWorldSeed`) : abandonné, voir le ticket 05 (`wontfix`).
