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

- [x] Tests unitaires des scénarios de la spec (seed solo, seed valide, seed rejetée, Hashed Seed falsifiée mais biomes cohérents)
- [x] Le calcul de la Hashed Seed est vérifié contre la fonction vanilla
- [x] Le Seed Profile survit à une reconnexion (vérification manuelle sur un serveur local)
- [x] Aucune requête réseau sortante

## Comments

**2026-12-02, implémentation (agent).**

- **Seed Resolution** (`common/.../seed/SeedResolution.java`) : `start(PlayedWorld, SeedProfiles, Executor verifier)`, entrées `singleplayerSeed(long)`, `manualSeed(long)`, `propose(SeedSource, Collection<Long>)` (port générique des Seed Sources : pont SeedcrackerX au ticket 05, Crack intégré au jalon 2, qui pourra proposer plusieurs Seed Candidates, par exemple les 65 536 World Seeds d'une Structure Seed de 48 bits), `hashedSeed(long)`, `observeBiome(x, y, z, biome)` (Overworld, une Observation par chunk, 64 au plus), `forget()` ; sortie `status()` → `SeedStatus(state, worldSeed, source, reason, biomesChecked, biomeMismatches)`. `PlayedWorld.server(adresse)` / `PlayedWorld.singleplayer(dossier)`.
- **Vérification** : Hashed Seed comparée avec `BiomeManager.obfuscateSeed` vanilla (SHA-256 des 8 octets little-endian, 8 premiers octets little-endian ; le test le recoupe avec une valeur calculée hors du jeu). Biomes : au moins 16 Observations, au plus 10 % d'écarts, comparées au World Model de la seed candidate.
- **Décisions de comportement** :
  - Hashed Seed correcte → Confirmed (même avant les biomes) ; si les biomes la contredisent ensuite → Candidate « génération non vanilla ».
  - Hashed Seed fausse → Rejected ; mais si les biomes concordent → Candidate « Hashed Seed falsifiée » (anti-seedcrack, structures peut-être fausses).
  - **Seed manuelle sans Hashed Seed** → Candidate « en attente d'Observations », puis Confirmed si les biomes concordent, Rejected sinon.
  - L'état est recalculé à chaque entrée : une seed Rejected peut redevenir Candidate quand assez de biomes sont vus.
  - Avec plusieurs Seed Candidates proposées, celle qui correspond à la Hashed Seed est retenue, sinon la première.
  - La seed solo n'est jamais remplacée (la commande l'indique) ; une seed poussée (mod tiers, Crack) ne remplace pas une seed Confirmed ; une seed manuelle remplace tout le reste.
  - **Seed Profile** : toute seed non Rejected est enregistrée (World Seed, Seed Source, état) ; à la connexion suivante elle redevient la Seed Candidate de départ et est revérifiée (un serveur réinitialisé la fait passer Rejected sans effacer le profil ; `/seedatlas seed forget` l'efface). Une seed Rejected n'est pas enregistrée.
  - `/seedatlas seed <texte>` : nombre lu tel quel, sinon texte haché comme l'écran de création de monde (`WorldOptions.parseSeed`). Le texte exact « forget » est donc pris pour la sous-commande.
  - Les changements d'état en multijoueur sont annoncés dans le chat (`[Seed Atlas] Seed status: …`).
- **Seed Profiles** (`common/.../seed/SeedProfiles.java`) : un fichier JSON par monde dans `config/seedatlas/profiles/` (`<server|singleplayer>-<nom assaini>-<hash court>.json`), `{"format": 1, "world": {...}, "seed": {"worldSeed": "<string>", "source": "manual", "state": "confirmed"}}`. Les champs inconnus (Pins, Completed plus tard) et un numéro de format plus récent sont conservés à la réécriture. Écriture dans un fichier temporaire puis remplacement atomique. Un fichier illisible compte comme « pas de seed » (log).
- **Fabric** : `mixin/ClientPacketListenerMixin` (Hashed Seed de `handleLogin` et `handleRespawn`, injecté après `ensureRunningOnSameThread`) ; 26.3 ne l'expose qu'à l'intérieur du `BiomeManager` privé du niveau, et un respawn dans la même dimension garde l'ancien niveau, d'où le mixin. `seed/SeedSession` (résolution du monde joué, vérification et écritures sur un thread dédié), `seed/BiomeObserver` (biome de bruit stocké du chunk chargé, au centre, y = 64, 4 chunks par seconde espacés de 2, rayon 8), `seed/SeedCommands`, `seed/SeedStatusText`, `SeedMapScreen` (panneau de statut sur fond sombre, écran explicatif sans seed ou seed rejetée, avertissement si Candidate, l'écran se met à jour si la seed change pendant qu'il est ouvert).
- Aucune requête réseau : aucun code du mod n'utilise `java.net`, de client HTTP ni de socket (vérifié par recherche) ; les Seed Profiles sont des fichiers locaux.

**Vérifications faites.**

- `./gradlew build` : 41 tests JUnit (dont 18 `SeedResolutionTest` et 6 `SeedProfilesTest`) et 4 GameTests serveur, tout passe.
- `./gradlew :fabric:runClientGameTest` : `SeedMapScreenClientGameTest` (solo, inchangé sauf le seuil de couverture abaissé à 70 % pour le panneau de statut) et `MultiplayerSeedClientGameTest` sur un **serveur dédié local** à génération par défaut (seed 8675309) : écran explicatif sans seed, `/seedatlas seed 1` → Rejected par la Hashed Seed du paquet Login, `/seedatlas seed 8675309` → Confirmed, 16 biomes observés sur les chunks reçus du serveur, 0 écart, carte dessinée avec la seed résolue ; **reconnexion** → seed retrouvée par le Seed Profile, source « saisie », reconfirmée ; `forget` → Unknown et l'écran ouvert repasse en explication. Captures dans `fabric/build/run/clientGameTest/screenshots/`.

**Reste manuel.**

- L'avertissement « seed non confirmée » à l'écran n'est vu que dans les tests unitaires (logique) : le voir en vrai demande un serveur à anti-seedcrack (Hashed Seed falsifiée) ou à génération non vanilla.
- Le chemin Respawn (changement de dimension, mort) n'est pas déclenché par le GameTest ; seul le paquet Login l'est.
- Un serveur distant réel (adresse avec nom de domaine, port par défaut) et la saisie de la commande au clavier dans le chat (le test passe par `sendCommand`, le même chemin que le chat).

