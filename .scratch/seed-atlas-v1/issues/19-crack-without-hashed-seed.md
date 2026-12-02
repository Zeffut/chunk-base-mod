# 19: Crack sans Hashed Seed fiable (optionnel)

**What to build:**
- Pour les serveurs qui falsifient la Hashed Seed, les 16 bits hauts sont retrouvés autrement :
  - d'abord par la vérification des biomes observés avec le World Model (Seed Resolution) sur les 2^16 extensions de la Structure Seed ;
  - en option par un filtre de décorateurs 1.18+ (dungeons, avec un portage de Xoroshiro).
- Le panneau de statut explique ce cas.

**Blocked by:** 16

**Status:** ready-for-agent

- [ ] Test : Structure Seed connue, Hashed Seed fausse et biomes observés → la World Seed exacte est retrouvée
- [ ] Mesure du temps de la vérification 2^16 avec le World Model

## Comments

2026-12-02, triage : passé en `ready-for-agent`. Périmètre retenu : la vérification par les biomes observés (World Model) sur les 2^16 extensions de chaque Structure Seed restante. Le filtre de décorateurs (dungeons, portage de Xoroshiro) est hors périmètre : coût élevé pour un gain marginal. Si besoin, il fera l'objet d'un ticket séparé.
