# 03: Seed Map des biomes en solo (tracer bullet)

**What to build:**
- En monde solo, une touche (défaut `N`, configurable) ouvre la Seed Map de l'Overworld centrée sur le joueur, avec sa position et son orientation.
- Les biomes sont rendus progressivement par tuiles calculées en arrière-plan, sans gel du jeu, avec des couleurs proches du jeu.
- Pan à la souris, zoom à la molette, tooltip au survol (nom du biome et coordonnées).
- Ce ticket pose la première version du World Model (biome en x, z), le Tile Cache et l'écran.

**Blocked by:** 02

**Status:** ready-for-agent

- [ ] Test à réponse connue : pour 2 seeds fixes et ≥ 20 positions, le biome prédit égale le biome réellement généré (harnais GameTest)
- [ ] Aucun calcul de tuile sur le thread de rendu ; le cache est borné
- [ ] Vérification manuelle en client de dev : ouverture, pan, zoom, tooltip
