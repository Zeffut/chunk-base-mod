# 29: Build NeoForge 26.3

**What to build:**
- Un module `neoforge/` (ModDevGradle `net.neoforged.moddev`, NeoForge 26.3) à côté de `fabric/`, dans le layout MultiLoader existant (ADR-0001). `./gradlew build` produit aussi `neoforge/build/libs/chunkbasemod-neoforge-26.3-<version>.jar`.
- Le mod NeoForge est client seulement et fait la même chose que la version Fabric : touche de la Seed Map, commandes client `/chunkbasemod` et `/cbm`, Seed Resolution (join, déconnexion, Hashed Seed des paquets Login et Respawn, chunks reçus pour le Crack et les Features Observées), observations de biomes, config dans `config/chunkbasemod/`, écran de configuration (bouton « Config » de la liste des mods, onglet Réglages de la Seed Map), export des Pins vers Xaero's Minimap et JourneyMap quand ils sont installés (ADR-0004).
- Les libs SeedFinding du Crack sont embarquées en Jar-in-Jar (`jarJar` de NeoForge, ADR-0006). Les Map Mods restent en `compileOnly`.
- Le code client sans dépendance à un loader (Seed Map, Crack, Seed Session, commandes, adaptateurs de Map Mods, mixin des paquets) passe de `fabric/` à `common/`. Les modules de loader ne gardent que le branchement (entrypoint, touche, tick, événements de connexion, enregistrement des commandes, intégration de l'écran de config). Le comportement Fabric ne change pas.
- Icône partagée par les deux loaders, sans copie.
- Un lancement client NeoForge de dev automatisable, qui ouvre un monde solo, ouvre la Seed Map, prend une capture et quitte.

**Blocked by:** aucun

**Status:** ready-for-agent

- [ ] Module `neoforge/` (MDG), `neoforge.mods.toml` client seulement, jar `chunkbasemod-neoforge-26.3-<version>.jar` construit par `./gradlew build`
- [ ] Code client neutre déplacé dans `common/`, hooks de loader minces dans `fabric/` et `neoforge/`
- [ ] Touche, commandes client, tick, événements de connexion, mixin des paquets sur NeoForge
- [ ] Écran de configuration NeoForge (`IConfigScreenFactory`)
- [ ] Jar-in-Jar des libs SeedFinding sur NeoForge
- [ ] Xaero's Minimap et JourneyMap branchés sur NeoForge (API identiques) ou TODO clair
- [ ] Lancement client NeoForge automatisé (monde solo, Seed Map, capture)
- [ ] `./gradlew build`, `:fabric:runClientGameTest` et `:fabric:runXaeroClientGameTest` passent
- [ ] README, CLAUDE.md et ADR à jour

## Comments
