# 15: Cœur du Crack — chemin lifting et Hashed Seed

**What to build:**
- Le module Crack dans `common`, porté de SeedcrackerX (ADR-0006), sans Minecraft côté interface.
- En entrée : des Observations de structures (Feature Kind, position du chunk) et la Hashed Seed.
- En sortie :
  - la progression : bits collectés vers le seuil de 40 bits du lifting, nombre de candidats ;
  - des Seed Candidates poussées dans Seed Resolution par le port générique des Seed Sources.
- Le chemin couvert dans ce ticket :
  - lifting avec desert pyramid, jungle pyramid, swamp hut, igloo et shipwreck ;
  - réduction des candidats ;
  - 16 bits hauts via la Hashed Seed.
- Le calcul tourne sur un pool de threads de fond borné et peut être annulé.
- Dépendances : `mc_math`, `mc_seed`, `mc_core` et `mc_feature` (MIT, commits identiques à SeedcrackerX), en Jar-in-Jar dans `fabric`. En-têtes de licence et attribution dans `THIRD_PARTY_NOTICES.md`.
- Aucun code de base de données ni aucune requête réseau.

**Blocked by:** 04

**Status:** ready-for-agent

- [ ] Test à réponse connue : pour 2 World Seeds fixes, les positions des 5 types de structures générées par le serveur vanilla 26.3 (harnais GameTest) sont données au Crack, qui retrouve exactement la World Seed avec la Hashed Seed calculée par la fonction vanilla
- [ ] Test : les salts et paramètres de placement des libs SeedFinding sont identiques à ceux de vanilla 26.3 pour chaque structure utilisée ; tout écart est corrigé localement
- [ ] Test : avec trop peu d'Observations, le Crack signale « données insuffisantes » sans boucler ni bloquer
- [ ] Le calcul complet tourne hors du thread client et respecte une annulation
