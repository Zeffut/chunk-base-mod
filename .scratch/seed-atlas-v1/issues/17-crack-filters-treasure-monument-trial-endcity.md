# 17: Filtres de Crack — buried treasure, monument, trial chambers, end city

**What to build:**
- Les finders et les données de buried treasure, ocean monument, trial chambers et end city (portés de SeedcrackerX) servent à réduire les candidats et à accélérer le Crack.
- La progression compte ces bits.

**Blocked by:** 16

**Status:** ready-for-agent

- [x] Test à réponse connue : ajouter ces Observations réduit le nombre de candidats, et la seed retrouvée reste exacte
- [x] Vérification des salts contre vanilla 26.3 pour ces structures

## Comments

**Fait (branche `ticket-17-crack-filters`).**

- Quatre nouveaux `StructureObservation.Kind` : `BURIED_TREASURE`, `OCEAN_MONUMENT`, `TRIAL_CHAMBERS`, `END_CITY`, marqués non-lifting (`Kind.lifting()`). Ils sont persistés dans le Seed Profile sous leur propre nom. Un kind inconnu est toujours ignoré à la relecture (compatibilité ascendante).
- Placements et `testStart` viennent des Features de mc_feature : BuriedTreasure, Monument et EndCity. `TrialChambers.java` est porté de SeedcrackerX (MIT, en-tête conservé, listé dans `THIRD_PARTY_NOTICES.md`). Pour la signature `isValidBiome`, `mc_biome` est en `compileOnly` : il n'est jamais embarqué.
- **Bits**, comme dans `DataStorage.getBits` de SeedcrackerX :
  - spread uniforme : log2(offset²) ; trial chambers : 8,92 bits ;
  - triangulaire : log2(pic²) ; monument : 9,51 bits ; end city : 6,34 bits ;
  - buried treasure : log2(1/0,01) = 6,64 bits.
- `CrackProgress` sépare `liftingBits` (seul compté vers les 40 bits du lifting) et `filterBits`. Ce dernier s'affiche sur une ligne à part dans le statut (en_us, fr_fr), et l'indice « keep collecting » mentionne les filtres.
- Les filtres entrent dans le test des 2^29 bits hauts (`matchesAll`), jamais dans le filtre des 19 bits bas. Un filtre seul ne déclenche donc jamais le lifting, et une nouvelle Observation filtre ne remplace pas un lifting en cours.
- **Salts** (`StructurePlacementsTest`) : codec JSON du structure_set vanilla 26.3, plus une comparaison comportementale (chunk potentiel et restrictions vanilla, 2000 seeds par kind). Les 9 kinds sont conformes :
  - monument 32/5 triangulaire, sel 10387313 ;
  - end city 20/11 triangulaire, sel 10387313 ;
  - trial chambers 34/12 linéaire, sel 94251327 ;
  - buried treasure : spacing 1, fréquence 0,01, legacy_type_2, donc tirage au sel 10387320 (identique à mc_feature).
- **Finders** (fabric, MIT, portés de SeedcrackerX) :
  - Buried treasure : coffre en (9,9) du chunk de départ, sur un bloc support (le minerai de cuivre est ajouté, nouveau depuis SeedcrackerX).
  - Monument : pièce du sommet à y 56, dans le chunk (départ-1, départ-1).
  - Trial chambers : pièce jigsaw `chamber/end`, 4 rotations.
  - End city : purpur ; départ = chunk de pos+(1,0,1) ; uniquement dans l'End (`StructureFinders.findInEnd`, `StructureObserver` accepte l'End).
- **Mesures** :
  - test unitaire : 5331 → 1 Structure Seed avec 8 filtres ;
  - GameTest à réponse connue (vrais starts ProtoChunk, 5 Observations de lifting + 2 par filtre) : seed 8675309 1746 → 1, seed -4530634556500121041 3240 → 1, seed exacte (FOUND) dans les deux cas ;
  - GameTest des finders : 32 structures des 9 kinds, 0 erreur, aucun faux positif sur des chunks nus, aucune end city vue par les finders Overworld.
- **Décision** : un seul GameTest de finders pour les 9 kinds. Le monde GameTest est partagé entre tests et conservé entre runs : deux seeds s'y polluaient mutuellement. Les structures bâties par le test lui-même à proximité sont tolérées.
- **Limites** :
  - Les filtres n'apportent aucun bit au lifting : sans 40 bits des 5 kinds de lifting, le Crack ne démarre pas.
  - Le buried treasure n'est vu que si son coffre est dans un chunk chargé et intact (hauteur trouvée par heightmap OCEAN_FLOOR_WG).
  - L'end city exige la présence de purpur intact près du coin de la pièce de base.
  - Les finders du monument et des trial chambers supposent les pièces non modifiées par le joueur.

