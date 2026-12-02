# 20: Une seed du multijoueur n'est enregistrée qu'une fois confirmée

**What to build:**
- Règle de `CLAUDE.md` et ADR-0003 : toute World Seed venue du multijoueur est vérifiée avant d'être enregistrée. Aujourd'hui, Seed Resolution enregistre dans le Seed Profile toute seed qui n'est ni Rejected ni Unknown, y compris une Candidate « en attente d'Observations » (seed saisie sans Hashed Seed ni biomes : rien n'a été vérifié), « génération non vanilla » ou « Hashed Seed falsifiée ».
- Seule une World Seed **Confirmed** est enregistrée dans le Seed Profile, quelle que soit sa Seed Source (saisie manuelle, mod tiers, Crack). Une Candidate vit en mémoire pour la session : la Seed Map l'affiche avec l'avertissement « seed non confirmée », comme avant.
- La seed solo, lue sur le serveur intégré, est Confirmed d'office : elle reste enregistrée directement.
- Les Observations du Crack (structures, piliers de l'End) ne sont pas une World Seed et restent enregistrées (tickets 16 à 18).
- Une seed déjà enregistrée Confirmed n'est ni effacée ni réécrite si elle passe ensuite Candidate ou Rejected (serveur réinitialisé, génération non vanilla) : elle reste la Seed Candidate de départ de la session suivante, revérifiée.
- Profils existants : une seed enregistrée « candidate » par une version précédente est relue comme Seed Candidate de départ et revérifiée, jamais crue ; elle est réécrite « confirmed » si elle se confirme.

**Blocked by:** none

**Status:** done

- [x] Test : seed manuelle en multijoueur sans Hashed Seed ni biomes (Candidate en attente d'Observations) → rien dans le Seed Profile
- [x] Test : Candidate « Hashed Seed falsifiée » et Candidate « génération non vanilla » → rien dans le Seed Profile
- [x] Test : la même seed est enregistrée dès qu'elle devient Confirmed (biomes concordants)
- [x] Test : une seed Confirmed enregistrée qui passe ensuite Candidate reste dans le Seed Profile
- [x] Test : un profil d'une version précédente contenant une seed « candidate » est relu comme Seed Candidate, revérifié, et réécrit « confirmed » une fois confirmée
- [x] Les comportements existants restent (seed solo enregistrée, seed confirmée retrouvée après reconnexion, seed Rejected non enregistrée, `forget`)
- [x] ADR-0003 précise ce qu'« enregistrée » veut dire et ce que le joueur perd sur les serveurs anti-seedcrack
- [x] `./gradlew build` et `./gradlew :fabric:runClientGameTest` passent

## Comments

**2026-12-02, fait (branche `ticket-20-verify-before-save`).**

- **Comportement retenu** : `SeedResolution.remember` n'écrit plus que les statuts **Confirmed**. Avant, toute seed ni Rejected ni Unknown était écrite, y compris une Candidate en attente d'Observations (seed saisie sans aucune vérification). Une Candidate reste en mémoire pour la session et la Seed Map l'affiche avec l'avertissement, comme avant. La seed solo est Confirmed d'office et reste enregistrée. Les Observations du Crack restent enregistrées (elles ne passent pas par `remember`).
- **Seed déjà enregistrée** : ni effacée ni réécrite si elle cesse d'être Confirmed (le comportement « serveur réinitialisé → Rejected sans effacer le profil » du ticket 04 s'étend aux Candidates). Le champ `state` du fichier garde donc « confirmed ». Il n'est qu'informatif : une seed relue est toujours revérifiée.
- **Profils existants** : aucune migration de fichier n'est nécessaire, le format ne change pas (toujours 4). Une seed « candidate » écrite par une version précédente est relue comme Seed Candidate de départ et revérifiée, comme toute seed relue. Elle est réécrite « confirmed » si elle se confirme. Sinon elle reste telle quelle, jamais crue ; `/seedatlas seed forget` l'efface. On ne l'efface pas d'office, pour ne pas perdre en silence une seed saisie à la main sur un serveur anti-seedcrack.
- **Ce que le joueur perd (décision, notée dans ADR-0003)** : sur un serveur qui falsifie la Hashed Seed, la seed n'est jamais Confirmed (ticket 19), donc jamais enregistrée. Le Crack la retrouve à chaque session à partir de ses Observations enregistrées et de nouveaux biomes ; une seed saisie à la main doit être ressaisie. J'ai écarté l'option « enregistrer aussi les Candidates qu'une Observation appuie » (Hashed Seed falsifiée ou génération non vanilla). Ces deux cas sont symétriques : une Observation concorde, l'autre contredit. Les enregistrer contredirait le glossaire (Seed Profile = World Seed confirmée). Le cas de la génération non vanilla ne perd rien en pratique : la Hashed Seed vraie confirme la seed avant que 16 biomes soient vus, donc elle est enregistrée à ce moment.
- **Texte** : `seedatlas.command.seed_set` en fr_fr disait « enregistrée » ; il dit maintenant « prise en compte », comme l'anglais (« set »).
- **Tests** (`SeedResolutionTest`, par la façade Seed Resolution / Seed Profiles) :
  - `aMultiplayerSeedNothingHasVerifiedYetIsNotRemembered` (rouge avant le correctif) ;
  - `aCandidateWithASpoofedHashedSeedIsNotRemembered` et `aCandidateOfANonVanillaWorldgenSeenBeforeItsHashedSeedIsNotRemembered` ;
  - `anUnverifiedMultiplayerSeedIsRememberedOnceTheBiomesConfirmIt` et `aRememberedSeedStaysWhenItIsNoLongerConfirmed` ;
  - `aCandidateRememberedByAnEarlierVersionIsVerifiedAgainNotTrusted` et `aCandidateRememberedByAnEarlierVersionThatTheHashedSeedContradictsIsRejected`.
- **Tests existants adaptés** : `theStatusIsSettledOnlyOnceEveryPendingVerificationHasRun` et `aRememberedSeedIsRejectedWhenTheServerWasReset` comptaient sur l'enregistrement d'une seed non vérifiée. Leur première session reçoit maintenant la Hashed Seed, donc la seed est Confirmed ; ce qu'ils testent est inchangé. Dans `CrackBiomeCheckTest.theCrackSeedIsConfirmedByTheBiomesWhenNoHashedSeedCame`, le test attend maintenant l'écriture du Seed Profile et vérifie qu'elle dit « confirmed ». Cela corrige une course qui existait déjà : le nettoyage du TempDir pendant l'écriture sur le thread du Crack donnait une `IOException` sous charge.
- **Vérifié** :
  - `./gradlew build` : 202 tests JUnit, dont 1 ignoré et 0 échec, et les 21 GameTests serveur passent ;
  - `./gradlew :fabric:runClientGameTest` : BUILD SUCCESSFUL, 12 classes de tests client dont `MultiplayerSeedClientGameTest` (seed confirmée retrouvée après reconnexion), `CrackClientGameTest` et `CrackSpoofedHashedSeedClientGameTest` (Candidate « Hashed Seed falsifiée » ; aucun test client ne s'attendait à ce qu'elle soit enregistrée), sans modification.
- **Bruit observé** : deux `./gradlew build` précédents ont échoué sous charge, CPU à 100 % avec les builds d'autres agents. Le premier a eu 5 échecs, des attentes de 2 min dans `CrackTest` plus la course du TempDir ci-dessus. Le second en a eu 1 : `CrackBiomeCheckTest.aWrongHashedSeedFallsBackOnTheBiomesAndGivesExactlyTheWorldSeed`, dont le message montre des valeurs égales. C'est une course entre l'état FOUND et l'appel du listener, qui ne passe pas par Seed Resolution. Hors du périmètre ; à surveiller.
