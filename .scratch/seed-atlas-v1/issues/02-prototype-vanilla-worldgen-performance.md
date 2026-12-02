# 02: Prototype — coût de la génération vanilla côté client

**What to build:**
- Un prototype jetable qui répond à la question de l'ADR-0002 : peut-on échantillonner les biomes et placer les structures avec les classes vanilla (`RandomState`, `MultiNoiseBiomeSource`, `StructurePlacement`) à partir d'une World Seed, dans le client et sans monde chargé, assez vite pour une carte fluide ?
- Il mesure :
  - le temps de calcul d'une tuile de 256×256 blocs aux pas d'échantillonnage 4, 8 et 16 ;
  - le coût d'une recherche de structures sur une région de 4096×4096 ;
  - la faisabilité hors monde (registres et noise settings disponibles côté client).
- Le résultat (chiffres, verdict, extrait de code décisif) est consigné dans l'ADR-0002. Si c'est trop lent, l'ADR documente le basculement vers cubiomes/FFM.

**Blocked by:** 01

**Status:** ready-for-agent

- [ ] Mesures reproductibles notées dans l'ADR-0002 (machine, chiffres)
- [ ] Verdict explicite : vanilla retenu ou repli cubiomes
- [ ] Le code de prototype est supprimé ou isolé hors du build principal
