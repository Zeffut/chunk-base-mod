# Builds multi-versions par propriété Gradle et dossiers `src/mc/<versions>`

En plus de Minecraft 26.3, le mod est livré pour Fabric en **26.2** et **26.1.2** (choix du propriétaire, pas de 1.21.x ; ticket 28). NeoForge reste en 26.3 seul. Un build ne vise qu'une version de Minecraft, choisie par `-Pmc=<version>` (par défaut `mc=26.3` dans `gradle.properties`) :

- les versions propres à chaque Minecraft (Minecraft, NeoForm de `common`, Fabric API, Mod Menu, Xaero's, JourneyMap, loaders construits) sont dans `versions/<mc>.properties`, que `settings.gradle` lit et donne à tous les projets ; `neoforge` n'est inclus que si la version le liste ;
- le code propre à des versions vit dans `<module>/src/mc/<versions>/<source set>/java`, où `<versions>` est une version (`26.3`) ou un intervalle inclusif (`26.1.2-26.2`). Le dossier rejoint le source set quand il contient la version du build (`build-logic`, `multiloader-common`). Une classe est dans un seul dossier par version ; tout le reste est dans `src/main/java`, commun à toutes ;
- la version par défaut construit dans `build/` comme avant. Les autres construisent dans `build/mc/<mc>/` (sorties, runs, NeoForm), pour ne jamais se mélanger ;
- `./gradlew buildAllVersions` (ou `assembleAllVersions`, jars seuls) lance un Gradle par version, l'une après l'autre, puis copie les jars dans `build/allVersions/`.

Le code versionné est petit et regroupé dans des classes `Versioned*` à méthodes statiques. Les écarts constatés :
- `VersionedWorldgen` (`common`, `world`) : 26.3 a des samplers de climat construits par `SamplerContext`, l'échantillonnage par lots (`DensityBuffer`), le sampler passé à `Structure#generate`, la couche de registres `WORLD` et l'origine de dimension. 26.1.2 et 26.2 ont un sampler par `RandomState`, la couche `WORLDGEN` et le point de spawn du climat ;
- `VersionedScreens` : écran courant dans `Gui` à partir de 26.2, dans `Minecraft` en 26.1.2 ;
- `VersionedPackets` : paquet de chunk en record en 26.3, getters avant ;
- côté GameTests : `VersionedVanilla` (référence vanilla), `VersionedClientTests` (API client GameTest de Fabric 5 en 26.1.2, 6 ensuite), fenêtre cachée par SDL en 26.3 et par GLFW (`GLFW_VISIBLE`) en 26.1.2 et 26.2.

Avant 26.3, `RandomState.create` construit d'un coup tous les bruits et la surface (dix fois plus cher qu'en 26.3) : pour les seuls biomes, `VersionedWorldgen#climateSampler` y câble les six fonctions de climat du routeur, comme le fait `RandomState`, sans le reste. C'est une copie du câblage vanilla de ces versions : les known-answer du World Model (JUnit et GameTests) la comparent à la génération réelle.

Deux écarts ne touchent que les GameTests, avant 26.3 :
- `createBiomes` interroge les chunks du niveau depuis un worker : la référence vanilla des known-answer attend son résultat par `managedBlock` (`GeneratedBiomes`), jamais par `join` sur le thread serveur, qui bloquerait ;
- `IntegratedServer#halt` attend le thread serveur, que l'API GameTest client de Fabric retient : quitter un monde solo pouvait bloquer pour toujours. Fabric l'a corrigé pour 26.3 seulement (`fabric-client-gametest-api-v1` 6.0.12) ; `IntegratedServerHaltMixin`, de test, applique le même correctif en 26.1.2 et 26.2.

Les blocs que cherchent les finders du Crack sont pris par leur id vanilla (`VanillaBlocks`), stable entre versions, plutôt que par leurs champs Java, qui changent (`Blocks.DYED_TERRACOTTA.orange()` contre `Blocks.ORANGE_TERRACOTTA`). La dépendance `minecraft` de `fabric.mod.json` reste `~<version>` : le jar 26.1.2 ne se déclare pas compatible avec 26.1 ou 26.1.1, qui n'ont pas été vérifiées.

## Considered Options

- **Stonecutter** (`dev.kikugie.stonecutter` 0.10.1), le standard de la communauté, avec préprocesseur de commentaires. Écarté :
  - il transforme chaque projet en sous-projets par version (`:fabric:26.3:build`), ce qui change toutes les commandes documentées et les tâches de GameTest ;
  - il complique le layout MultiLoader (`common` compilé par NeoForm, `neoforge` en 26.3 seul) ;
  - il réécrit les sources en place pour la version active. Ici, les écarts tiennent dans une dizaine de méthodes, que des classes par version isolent mieux que des commentaires répartis dans les fichiers.
- Une branche Git par version : chaque correctif à reporter trois fois.
- Réflexion à l'exécution, un jar pour toutes les versions : fragile, et le monde généré dépend déjà de la version.

## Consequences

- `./gradlew build` construit et teste la 26.3 exactement comme avant. `-Pmc=26.2 build` et `-Pmc=26.1.2 build` ajoutent leurs JUnit et GameTests serveur ; les GameTests client se lancent par `-Pmc=<mc> :fabric:runClientGameTest`.
- Chaque version génère avec son propre code vanilla : les valeurs attendues des tests (biomes, structures) se vérifient contre la génération de la version, jamais en recopiant une sortie.
- Un `-Pmc` inconnu échoue en listant les versions prises en charge. Ajouter une version, c'est ajouter `versions/<mc>.properties` et, si une API change, une classe dans un dossier `src/mc/<versions>` (en élargissant les intervalles existants).
- Une classe de GameTest ou un mixin de test présent pour certaines versions seulement voit sa ligne retirée de `fabric.mod.json` ou de la config mixin des GameTests pour les autres (`processGametestResources`).
