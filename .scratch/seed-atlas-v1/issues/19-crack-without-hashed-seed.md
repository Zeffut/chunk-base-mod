# 19: Crack sans Hashed Seed fiable (optionnel)

**What to build:**
- Pour les serveurs qui falsifient la Hashed Seed, les 16 bits hauts sont retrouvés autrement :
  - d'abord par la vérification des biomes observés avec le World Model (Seed Resolution) sur les 2^16 extensions de la Structure Seed ;
  - en option par un filtre de décorateurs 1.18+ (dungeons, avec un portage de Xoroshiro).
- Le panneau de statut explique ce cas.

**Blocked by:** 16

**Status:** needs-triage

- [ ] Test : Structure Seed connue, Hashed Seed fausse et biomes observés → la World Seed exacte est retrouvée
- [ ] Mesure du temps de la vérification 2^16 avec le World Model
