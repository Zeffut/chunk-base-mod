# 16: Relevé des structures en jeu et Crack de bout en bout

**What to build:**
- Sur un serveur, le joueur explore normalement. Seed Atlas reconnaît dans les chunks reçus les desert pyramids, jungle pyramids, swamp huts, igloos et shipwrecks (finders portés de SeedcrackerX, hook sur la réception des chunks), et les enregistre comme Observations du Seed Profile.
- Les Observations sont persistées, si bien qu'un Crack peut s'étaler sur plusieurs sessions.
- La progression est visible :
  - dans le panneau de statut de la Seed Map : structures relevées, bits, prochaine chose à chercher ;
  - par un message de chat aux étapes clés.
- Une fois la seed trouvée et vérifiée, la Seed Map s'ouvre sur la carte.
- Commandes `/seedatlas crack status|pause|resume|reset`, et une option pour désactiver le Crack.

**Blocked by:** 15

**Status:** ready-for-agent

- [x] GameTest client sur serveur dédié : un monde à seed connue, le client parcourt (téléportations) des zones contenant les structures nécessaires ; la seed est retrouvée, vérifiée et passe `Confirmed`
- [x] Les Observations survivent à une reconnexion et le Crack reprend
- [x] Les finders ne s'exécutent pas sur le thread de rendu
- [ ] Vérification manuelle sur un vrai serveur ou un serveur local en survie

## Comments

**Interface :**
- `common` (`dev.zeffut.seedatlas.crack`) : `CrackSession.open(world, profiles, seeds -> resolution.propose(SeedSource.CRACK, seeds), io)`. Méthodes : `observe(StructureObservation)` (faux si doublon, en pause ou fermé), `hashedSeed`, `activate(boolean)`, `pause`, `resume`, `reset`, `status()`, `takeMilestones()`, `observations()`, `close()`.
- `CrackStatus(progress, perKind, paused, hint)`, avec `Hint` parmi `FIND_STRUCTURES`, `KEEP_COLLECTING` (plus de 1000 Structure Seeds), `WAIT_HASHED_SEED`, `COMPUTING`, `PAUSED`, `RESET`, `DONE`.
- Réglages : `Settings(crackEnabled)` et `SettingsStore(Path)` (`get`, `update(UnaryOperator)`, `onChange`), dans `config/seedatlas/seedatlas.properties`. Le panneau du ticket 14 s'y branchera, sans Mod Menu ni Cloth Config.
- `fabric` (`fabric.crack`) : finders portés et `StructureFinders.find(level, biomes, chunkX, chunkZ)`. `StructureObserver` les exécute sur un seul thread démon (« Seed Atlas structure finder »), avec une file bornée à 1024 et une déduplication par chunk.
- Hook : `ClientPacketListener.handleLevelChunkWithLight` (TAIL). `SeedSession` câble l'ensemble.

**Persistance :**
- Seed Profile au format 2, avec un objet optionnel `"crack": {"paused": bool, "observations": [{"kind": "desert_pyramid", "chunkX": .., "chunkZ": ..}]}`.
- Un fichier au format 1 se lit sans Crack. Les kinds inconnus sont ignorés, et les champs inconnus de `crack` sont conservés.

**Comportement :**
- Le relevé et le calcul n'ont lieu qu'en multijoueur, Crack activé, tant que la seed n'est pas Confirmed et que la Seed Resolution n'a plus de vérification en attente.
- Les chunks reçus avant cela sont relus ensuite.
- Un lifting en cours repart quand de nouvelles structures arrivent. Sans cela, un lifting lancé avec 5 structures pouvait tourner plusieurs minutes.
- Messages de chat : première structure, assez de bits, seed trouvée, échec. La confirmation passe par le message de statut existant.
- Commandes : `/seedatlas crack status|pause|resume|reset|enable|disable`. `reset` vide les Observations et sort de FAILED.
- Touche unique de la Seed Map, par défaut `KEY_GRAVE` (², `).

**Mesures :**
- `StructureFindersGameTest` : 20 structures sur 20, kind et chunk de départ exacts, dont des igloos et des shipwrecks tournés. 0 faux positif sur 12 chunks vides, en 20,5 s.
- `CrackClientGameTest` (serveur dédié, seed 8675309, view-distance 5) : 4 structures, reconnexion, Observations rechargées. La seed est Confirmed, source CRACK, après 8 téléportations et 7 structures. Test complet en 27 s ; `runClientGameTest` en 62 s.

**Reste à faire :**
- Vérification manuelle sur un vrai serveur, ou sur un serveur local en survie, en explorant à pied, sans téléportation.

**Risques :**
- Lecture du `ClientLevel` hors thread, comme SeedcrackerX. Au pire, une structure est manquée.
- Contrôle de biome lâche : centre du chunk, plusieurs hauteurs.
- Une file pleine perd des chunks ; ils seront relus s'ils sont renvoyés.
- Les temples ne sont cherchés qu'entre y 0 et 200.
- Avec peu de workers, un lifting peut prendre plusieurs minutes.
- Un serveur moddé ou anti-xray peut fausser une Observation ; `reset` est la sortie.
