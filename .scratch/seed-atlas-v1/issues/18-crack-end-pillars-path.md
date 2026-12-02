# 18: Crack par les End Pillars

**What to build:**
- Quand le joueur voit l'île centrale de l'End, la hauteur des 10 piliers d'obsidienne est relevée.
- Elle donne la pillar seed, puis la Structure Seed par la force brute 2^32 (chemin STRUCTURES de SeedcrackerX) dès qu'environ 32 bits de structures régionales sont connus.
- Ce chemin rapide s'ajoute au lifting.

**Blocked by:** 16

**Status:** ready-for-agent

- [ ] Test à réponse connue : les hauteurs de piliers d'une seed fixe redonnent la pillar seed ; piliers plus structures redonnent la World Seed
- [ ] Le calcul 2^32 est parallèle, annulable, et sa durée est mesurée et notée
