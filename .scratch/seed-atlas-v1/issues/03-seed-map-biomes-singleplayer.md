# 03: Seed Map des biomes en solo (tracer bullet)

**What to build:**
- En monde solo, une touche (défaut `N`, configurable) ouvre la Seed Map de l'Overworld centrée sur le joueur, avec sa position et son orientation.
- Les biomes sont rendus progressivement par tuiles calculées en arrière-plan, sans gel du jeu, avec des couleurs proches du jeu.
- Pan à la souris, zoom à la molette, tooltip au survol (nom du biome et coordonnées).
- Ce ticket pose la première version du World Model (biome en x, z), le Tile Cache et l'écran.

**Blocked by:** 02

**Status:** ready-for-agent

- [x] Test à réponse connue : pour 2 seeds fixes et ≥ 20 positions, le biome prédit égale le biome réellement généré (harnais GameTest)
- [x] Aucun calcul de tuile sur le thread de rendu ; le cache est borné
- [ ] Vérification manuelle en client de dev : ouverture, pan, zoom, tooltip

## Comments

**2026-12-02, implémentation (agent).**

- **World Model** (`common/.../world/WorldModel.java`) : `WorldModel.create(long worldSeed, ResourceKey<Level> dimension)` (Overworld seulement, sinon `IllegalArgumentException`), `biomeAt(x, y, z)`, `sampleBiomes(minX, minZ, size, step, y)` → `BiomeGrid`. Registres worldgen chargés une fois depuis le data pack vanilla (`VanillaWorldgen`, ADR-0002), partagés ; un `Climate.Sampler` neuf par requête, donc sûr entre threads.
- **Tile Cache** (`common/.../map/`) : `TileKey` (128 × 128 échantillons, pas 4 à 256 selon le zoom), `TileCache<T>` (pool de fond, LRU borné, `get` ne calcule jamais, `retainOnly` abandonne les tuiles sorties de la vue), `SeedMap` (World Model construit en fond + 256 `BiomeTile` max, ~32 Mo), `BiomePalette` (couleurs maison proches du jeu, couleur dérivée de l'id pour les biomes inconnus), `MapCamera` (pan, zoom ancré sous le curseur).
- **Fabric** : touche `key.seedatlas.open_seed_map` (N, catégorie Seed Atlas), `SingleplayerSeed` (seed du serveur intégré + détection d'un Overworld non vanilla), `SeedMapScreen`, `TileTextures` (au plus 8 uploads par frame, textures libérées hors vue et à la fermeture), langues en_us et fr_fr.
- Hauteur d'échantillonnage : `SeedMap.SAMPLE_Y = 64` (paramètre `blockY` du World Model).

**Vérifications faites.**

- `./gradlew build` : 17 tests JUnit (dont le rendu d'une tuile et la couverture de la palette sur le registre vanilla, Minecraft bootstrappé dans les tests de `common`) et 4 GameTests serveur, tout passe.
- Test à réponse connue (`WorldModelKnownAnswerGameTest`) : 2 World Seeds × 24 positions, 912 biomes (3 hauteurs par point + grille 4 × 4 du chemin des tuiles) égaux à l'étape BIOMES réelle du serveur. Contre-épreuve : avec la seed + 1, 890/912 écarts.
- Thread de rendu : `TileCacheTest` vérifie que `get` rend la main sans attendre le calcul, que le calcul tourne sur un autre thread, la borne du LRU et l'abandon des tuiles retirées de la vue.
- `./gradlew :fabric:runClient` : le client démarre avec le mod, log `key mapping key.seedatlas.open_seed_map registered`, aucune erreur du mod (seulement le bruit auth/Realms du dev).
- `./gradlew :fabric:runClientGameTest` (`SeedMapScreenClientGameTest`, vrai client) : monde solo (superflat de test, seed 1) → la touche ouvre la Seed Map, 96 % des pixels sont des couleurs de biomes en moins de 10 ticks, le glisser déplace la carte, la molette zoome en gardant le bloc sous le curseur, le tooltip affiche le biome et les coordonnées (vu sur les captures), Échap ferme ; sur un serveur dédié, l'écran affiche « World Seed unknown » sans carte.

**Reste pour la vérification manuelle (case 3 non cochée).** Elle demande une personne : en client de dev, dans un monde solo à génération **par défaut** (pas superflat), appuyer sur N, puis vérifier à l'œil le rendu des couleurs, la fluidité du pan (glisser) et du zoom (molette) jusqu'au dézoom maximal, le tooltip, l'orientation du marqueur en tournant, et l'absence de gel pendant le remplissage des tuiles.

**À noter pour la suite.** En 26.3, les boutons de souris suivent la numérotation SDL (`InputConstants.MOUSE_BUTTON_LEFT = 1`, pas 0) et les touches n'utilisent plus GLFW (`InputConstants.KEY_N`).

