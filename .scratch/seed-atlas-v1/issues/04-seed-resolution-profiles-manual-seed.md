# 04: Seed Resolution, Seed Profiles et saisie manuelle

**What to build:**
- Le module Seed Resolution reçoit les Seed Sources et Observations et tient un état par monde joué : `Unknown`, `Candidate`, `Confirmed` ou `Rejected`, avec la source.
- Les seeds possibles viennent du monde solo, de `/seedatlas seed <seed>` ou d'un mod tiers (port prévu pour le ticket 05).
- La Hashed Seed est lue dans les paquets Login et Respawn.
- Un candidat est vérifié contre la Hashed Seed et contre les biomes observés autour du joueur (via le World Model).
- Les Seed Profiles sont persistés en JSON, avec pour clé le serveur ou la sauvegarde.
- La Seed Map utilise la seed résolue et affiche un panneau de statut. Sans seed : écran explicatif ; seed non confirmée : avertissement visible.
- Commandes `/seedatlas seed forget` et `/seedatlas status`.

**Blocked by:** 03

**Status:** ready-for-agent

- [ ] Tests unitaires des scénarios de la spec (seed solo, seed valide, seed rejetée, Hashed Seed falsifiée mais biomes cohérents)
- [ ] Le calcul de la Hashed Seed est vérifié contre la fonction vanilla
- [ ] Le Seed Profile survit à une reconnexion (vérification manuelle sur un serveur local)
- [ ] Aucune requête réseau sortante
