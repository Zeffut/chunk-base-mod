# Fabric d'abord, sur un layout multiloader, ciblant Minecraft 26.3

On cible Minecraft **26.3** (Java 25, jeu non obfusqué) avec **Fabric** comme premier loader : c'est là que vivent SeedcrackerX, SeedMapper et la majorité des mods clients récents. Le dépôt suit quand même le layout de MultiLoader-Template (`common` / `fabric` / plus tard `neoforge`). Toute la logique (seeds, génération, carte, Pins) vit dans `common`, qui ne dépend d'aucun loader. Un port NeoForge ne demandera ainsi que des adaptateurs fins. On n'utilise pas Architectury : on abstrait nous-mêmes les quelques hooks nécessaires (keybind, tick client, ouverture d'écran, réception de la hashed seed).

## Considered Options

- Fabric seul, en un module : plus simple au départ, mais le port NeoForge deviendrait un refactor.
- Architectury : une dépendance d'exécution de plus pour un gain faible.
- Multi-version tout de suite (Stonecutter) : reporté au jour où 26.4 sortira en release.
