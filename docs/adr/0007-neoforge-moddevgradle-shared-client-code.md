# NeoForge par ModDevGradle, code client partagé dans `common`

Le build NeoForge 26.3 (ticket 29) est un module `neoforge/` construit avec **ModDevGradle** (`net.neoforged.moddev`, déjà utilisé par `common` pour NeoForm). C'est le plugin standard de NeoForge, il marche avec Gradle 9.8 et le jeu non obfusqué, et il gère `jarJar` et les runs. NeoForge 26.3 charge Mixin lui-même (`[[mixins]]` dans `neoforge.mods.toml`).

Tout le code client sans dépendance à un loader passe de `fabric/` à `common/`, sous `dev.zeffut.chunkbasemod.client` : Seed Map, finders du Crack, Seed Session, commandes, adaptateurs Xaero's et JourneyMap, mixin des paquets. Les modules de loader ne gardent que le branchement :
- `ChunkBaseModClient.start(configDir, isModLoaded)` au démarrage ;
- `makeOpenSeedMapKey(category)`, la catégorie étant enregistrée par le loader (`KeyMapping.Category.register` sur Fabric, `RegisterKeyMappingsEvent#registerCategory` sur NeoForge) ;
- `endClientTick` à chaque fin de tick ;
- `SeedSession.join`/`disconnect` sur les événements de connexion ;
- `SeedCommands<S>`, générique sur la source de commandes client du loader ;
- l'écran de configuration (Mod Menu ou `IConfigScreenFactory`).

Le **mixin des paquets** et sa config `chunkbasemod.mixins.json` sont partagés tels quels : les deux loaders utilisent le Mixin de Fabric (`sponge-mixin`), et `common` ne compile que contre ses annotations. Xaero's et JourneyMap sont compilés dans `common` contre des jars dont les classes sont identiques entre loaders : le jar Fabric de Xaero's (même signatures que le NeoForge, vérifié par `javap` en 26.6.2) et `journeymap-api-common`. Chaque loader garde ses propres dépendances `compileOnly` (ADR-0004).

## Considered Options

- Copier le code client dans `neoforge/` : deux copies d'environ 6 000 lignes à garder synchrones.
- Compiler les sources de `fabric/` depuis `neoforge/` en excluant les fichiers Fabric : le code neutre dépendait encore de Fabric (config, événements, commandes).
- Architectury : écarté par l'ADR-0001.
- NeoGradle : moins utilisé que ModDevGradle, et `common` dépend déjà de ce dernier.

## Consequences

- Le déplacement s'est fait en trois commits : isolement des hooks Fabric, `git mv` pur vers `common`, renommage mécanique du paquet. Ce dernier peut être refait par script après un rebase.
- Les GameTests restent côté Fabric. NeoForge a un test de fumée client de dev (`:neoforge:runClientSmoke`, fenêtre cachée) et une vérification headless du jar livré (`:neoforge:runJarServer`).
