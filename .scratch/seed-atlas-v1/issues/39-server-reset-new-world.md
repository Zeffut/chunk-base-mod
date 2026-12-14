# 39: Serveur remis à zéro : repartir sur le nouveau monde

**What to build:**
- Signalé par le joueur (valya.mine.fun, 2026-12-14) : après un reset du serveur, impossible de cracker la nouvelle seed. À la connexion le mod dit bien « Seed status: rejected … It does not match the seed hash sent by the server », mais le Seed Profile garde les ~20 structures relevées dans l'ancien monde (`crack.observations`, et la liste `observed`). Le Crack mélange ancien et nouveau monde → « no world seed fits these structures ».
- Décisions (défauts retenus, à consigner) :
  - Chaque observation du Crack (et chaque Feature observée) retient l'empreinte du monde où elle a été vue : le seed hash envoyé par le serveur à ce moment (s'il est fiable, voir plus bas).
  - À la connexion, si le seed hash du serveur diffère de celui du profil **et** que la seed enregistrée est rejetée pour cette raison, le monde a changé : les observations et Features observées de l'ancien monde sont mises de côté (archivées dans le profil, pas effacées), la seed rejetée aussi ; le Crack repart propre et ne compte que le nouveau monde. Message clair dans le chat et sur l'écran du Crack : « Le monde de ce serveur a changé (reset ?) : les structures relevées avant ont été mises de côté. [Annuler] ».
  - Pins et Waypoints de l'ancien monde : mis de côté avec lui (pas exportés dans le nouveau), récupérables par Annuler.
  - **Serveurs qui falsifient le seed hash** (déjà gérés, voir `CrackSpoofedHashedSeedClientGameTest`) : si le hash n'est pas fiable (change à chaque connexion, ou déjà marqué falsifié), ne jamais rien mettre de côté sur ce seul critère.
  - Le Crack ne mélange jamais des observations d'empreintes différentes ; en cas d'échec « aucune seed », si le profil contient des observations d'au moins deux mondes ou des groupes très éloignés et incohérents, le message propose « Ne garder que les structures de ce monde » / « Tout effacer » (boutons sur l'écran du Crack, pas seulement `/cbm crack reset`).
  - Profils existants sans empreinte : les observations sans empreinte sont traitées comme « monde inconnu » ; au premier reset détecté elles partent avec l'ancien monde.
- Anglais et français ; README ; ADR-0003 (sources de seed et vérification) avec un avenant.

**Blocked by:** —

**Status:** done (sauf vérification manuelle)

- [x] Test : changement de seed hash à la connexion → ancien monde mis de côté, Crack propre, Annuler restaure
- [x] Test : hash falsifié/instable → rien n'est mis de côté
- [x] Test : observations de deux mondes → le Crack n'utilise que celles du monde courant ; boutons proposés après un échec
- [x] Test : ancien profil (format sans empreinte) lu, migré
- [x] GameTest client : serveur simulé qui change de seed (deux mondes de seeds différentes, même identifiant de serveur) → le Crack trouve la nouvelle seed

## Comments

- **Décisions** (prises seul, mode autonome) :
  - **World Fingerprint** = le seed hash reçu, retenu sur chaque Observation du Crack (`fingerprint`), sur les piliers (`pillarsFingerprint`) et sur chaque Feature observée. Le profil (format 6) retient aussi `fingerprint` : `hashedSeeds` (ceux envoyés depuis le dernier changement de monde, le courant en dernier, 8 au plus) et `unreliable`.
  - **Fiable** tant que jamais marqué falsifié (statut « Hashed Seed falsifiée » de Seed Resolution, ou Annuler d'un changement de monde) et moins de 3 hashes différents depuis le dernier changement. Sinon : rien n'est mis de côté sur ce critère, le Crack compte tout (comme avant).
  - **Changement de monde** décidé une fois par session (`WorldChange.check`, au premier tick où Seed Resolution a revérifié la seed enregistrée) : hash jamais vu + empreinte fiable + seed enregistrée REJECTED pour HASHED_SEED_MISMATCH. Profil sans historique (format ≤ 5) : l'empreinte de l'ancien monde est le hash de sa seed confirmée. Mis de côté ensemble (liste `setAside` du profil, jamais effacée) : Observations et piliers pas du nouveau monde (sans empreinte compris), Features observées idem, toutes les Pins (Waypoints retirés des Map Mods), la seed (oubliée de Seed Resolution).
  - **Annuler** (`/cbm crack undo`, [Undo] du chat, bouton de l'écran du Crack) remet le dernier monde mis de côté (Pins réexportées, seed remise si aucune depuis) ; après un changement de monde il marque l'empreinte non fiable (le joueur dit que c'est le même monde).
  - **Crack** : avec une empreinte fiable, il ne compte que les Observations du monde courant et celles d'un monde inconnu. Un hash nouveau sans seed enregistrée ne met rien de côté : les autres restent, sans compter.
  - **Après un échec** : boutons « Ne garder que les structures de ce monde » (si les Observations viennent de plusieurs mondes ; `/cbm crack keep-this-world`, monde mis de côté annulable, remet l'historique au hash courant) et « Tout effacer » (= `reset`). Textes d'échec mis à jour.
  - Façade `WorldChange` (common, `seed`) au-dessus de `CrackSession`, `ObservedFeatures`, `Pins`, `SeedResolution` ; `SeedSession` l'ouvre en multijoueur.
  - Avenant à l'ADR-0003, `GLOSSARY.md` (World Fingerprint, Set-Aside World), README, anglais et français.
- **Le profil du joueur** (format 5, seed confirmée par le Crack, ~20 Observations sans empreinte de l'ancien monde puis celles du nouveau, sans empreinte aussi) : à la prochaine connexion, la seed est rejetée par le hash ; son hash à elle sert d'empreinte de l'ancien monde, le nouveau est différent et fiable → toutes les Observations sans empreinte (ancien **et** nouveau monde, indiscernables), les Features observées, les Pins et la seed partent dans un monde mis de côté ; message dans le chat avec [Annuler] ; le Crack repart propre (relevé toujours lancé) et les chunks autour sont relus. Les structures du nouveau monde déjà vues sont à revoir (ou rescannées si chargées).
- **Captures** (regardées) : `0079_crack_server_reset_set_aside.png` (message + Annuler sur l'écran du Crack), `0080_crack_server_reset_failed.png` (échec, « Ne garder que les structures de ce monde » et « Tout effacer »).
- **Vérifié** (fenêtres cachées ; GameTests client sous le verrou) :
  - **26.3** : `./gradlew build` : 355 tests JUnit (1 ignoré, 0 échec), « All 23 required tests passed » ; `:fabric:runClientGameTest` passe (suite complète, `CrackServerResetClientGameTest` en 60 à 80 s, `PinsClientGameTest` toujours dernier ; un premier lancement s'est arrêté net, code 127, sans échec de test, le second est passé) ; `:fabric:runXaeroClientGameTest` passe ; `:neoforge:runClientSmoke` : `CHUNKBASEMOD_SMOKE PASS`.
  - **26.2** : `./gradlew build -Pmc=26.2` (« All 22 required tests passed ») et `:fabric:runClientGameTest -Pmc=26.2` passent. 26.1.2 pas lancé.
- **Limites et risques** :
  - Un serveur qui change de hash à chaque connexion n'est reconnu instable qu'à la 3e ; à la 2e, les structures de la 1re ne comptent pas (gardées).
  - Un anti-seedcrack installé après qu'une seed a été confirmée provoque une mise de côté à tort ; Annuler la répare.
  - Reset avant toute seed confirmée : rien n'est mis de côté automatiquement (le Crack ignore l'ancienne empreinte ; le bouton « Ne garder que… » range).
  - « Groupes très éloignés et incohérents » sans empreinte : pas détectés ; seul le critère « plusieurs empreintes » propose le bouton.
  - Les mondes mis de côté s'accumulent dans le profil (petits, jamais purgés).
  - **Vérification manuelle** : pas faite par moi (aucune entrée OS).
