# 20: Une seed du multijoueur n'est enregistrée qu'une fois confirmée

**What to build:**
- Règle de `CLAUDE.md` et ADR-0003 : toute World Seed venue du multijoueur est vérifiée avant d'être enregistrée. Aujourd'hui, Seed Resolution enregistre dans le Seed Profile toute seed qui n'est ni Rejected ni Unknown, y compris une Candidate « en attente d'Observations » (seed saisie sans Hashed Seed ni biomes : rien n'a été vérifié), « génération non vanilla » ou « Hashed Seed falsifiée ».
- Seule une World Seed **Confirmed** est enregistrée dans le Seed Profile, quelle que soit sa Seed Source (saisie manuelle, mod tiers, Crack). Une Candidate vit en mémoire pour la session : la Seed Map l'affiche avec l'avertissement « seed non confirmée », comme avant.
- La seed solo, lue sur le serveur intégré, est Confirmed d'office : elle reste enregistrée directement.
- Les Observations du Crack (structures, piliers de l'End) ne sont pas une World Seed et restent enregistrées (tickets 16 à 18).
- Une seed déjà enregistrée Confirmed n'est ni effacée ni réécrite si elle passe ensuite Candidate ou Rejected (serveur réinitialisé, génération non vanilla) : elle reste la Seed Candidate de départ de la session suivante, revérifiée.
- Profils existants : une seed enregistrée « candidate » par une version précédente est relue comme Seed Candidate de départ et revérifiée, jamais crue ; elle est réécrite « confirmed » si elle se confirme.

**Blocked by:** none

**Status:** ready-for-agent

- [ ] Test : seed manuelle en multijoueur sans Hashed Seed ni biomes (Candidate en attente d'Observations) → rien dans le Seed Profile
- [ ] Test : Candidate « Hashed Seed falsifiée » et Candidate « génération non vanilla » → rien dans le Seed Profile
- [ ] Test : la même seed est enregistrée dès qu'elle devient Confirmed (biomes concordants)
- [ ] Test : une seed Confirmed enregistrée qui passe ensuite Candidate reste dans le Seed Profile
- [ ] Test : un profil d'une version précédente contenant une seed « candidate » est relu comme Seed Candidate, revérifié, et réécrit « confirmed » une fois confirmée
- [ ] Les comportements existants restent (seed solo enregistrée, seed confirmée retrouvée après reconnexion, seed Rejected non enregistrée, `forget`)
- [ ] ADR-0003 précise ce qu'« enregistrée » veut dire et ce que le joueur perd sur les serveurs anti-seedcrack
- [ ] `./gradlew build` et `./gradlew :fabric:runClientGameTest` passent
