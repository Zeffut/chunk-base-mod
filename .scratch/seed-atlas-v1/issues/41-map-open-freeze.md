# 41: Ouvrir la Seed Map ne fige plus le jeu

**What to build:**
- Signalé par le joueur (2026-12-21) : « quand j'ouvre la fenêtre du mod, mon jeu freeze de ouf ». Contexte : serveur celestesmpv3 (Paper, Multiverse, AntiPie), seed 2048000552393630338 confirmée, statut qui alterne confirmé ↔ candidat quand il change de monde (seed hash instable), zoom retenu de **18,6 blocs/pixel** (ticket 36 garde le zoom ; il avait dézoomé pour chercher des strongholds), calques par défaut. Ses réglages sont copiés dans le scratchpad (`user-chunkbasemod.properties`).
- Décisions (défauts retenus, à consigner) :
  - **Mesurer d'abord** : reproduire en GameTest client avec ces réglages (zoom 18,6, seed ci-dessus, fenêtre 1920 × 1080), profiler (JFR ou chronométrage des frames) l'ouverture et les secondes suivantes, et noter ce qui prend le thread de rendu (calcul synchrone, verrou, GC, workers qui affament le jeu…). Mesures avant/après dans le ticket.
  - Corriger la cause : aucune frame au-delà de ~50 ms à l'ouverture ni pendant le remplissage de la carte, à n'importe quel zoom ; le travail lourd reste en arrière-plan et laisse des cœurs au jeu ; ce qui n'est pas prêt s'affiche progressivement.
  - Si un zoom très éloigné reste coûteux, le borner à l'ouverture (rouvrir à un zoom raisonnable si le zoom retenu est extrême) plutôt que figer.
  - Le changement de statut confirmé ↔ candidat (même seed) ne doit pas jeter et recalculer la carte.
- README si un comportement visible change.

**Blocked by:** —

**Status:** in progress

- [ ] Mesure de l'ouverture avec les réglages du joueur (avant)
- [ ] Test : pas de frame > 50 ms à l'ouverture et pendant le remplissage, zoom 18,6 et zoom maximal
- [ ] Test : statut confirmé ↔ candidat de la même seed ne recrée pas la carte
- [ ] Mesure après
