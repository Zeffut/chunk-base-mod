# Chunk Base Mod

Mod Minecraft (Java, client) qui retrouve la seed d'un monde en jouant, puis affiche en jeu une carte des biomes et des structures calculée depuis cette seed, et en exporte des points vers les mods de cartes.

## Seeds

**World Seed**:
L'entier 64 bits qui détermine entièrement la génération d'un monde.
_Avoid_: seed tout court quand l'ambiguïté existe, map seed

**Structure Seed**:
Les 48 bits bas de la World Seed, seuls utilisés pour placer les structures.
_Avoid_: lower seed, partial seed

**Hashed Seed**:
Empreinte de la World Seed (8 premiers octets de son SHA-256) que le serveur envoie au client ; elle permet de vérifier une World Seed sans la révéler.
_Avoid_: obfuscated seed

**Pillar Seed**:
Les 16 bits tirés de la Structure Seed qui fixent la hauteur des dix piliers d'obsidienne de l'End ; relevés sur l'île centrale, ils ramènent le Crack à 2^32 Structure Seeds à essayer.
_Avoid_: end seed

**Seed Candidate**:
Une World Seed plausible, pas encore confirmée par les observations.

**Crack**:
Le processus qui déduit la World Seed d'observations faites en jouant.
_Avoid_: brute force (ce n'en est qu'une étape), seed finding

**Observation**:
Un fait relevé dans le monde joué (position d'une structure, biome à une position, hashed seed…) qui contraint les Seed Candidates.

**Played Dimension**:
La dimension vanilla (Overworld, Nether, End) que joue un niveau, d'après son type de dimension et non son nom : un monde Multiverse nommé `minecraft:<nom>` de type `overworld` joue l'Overworld ; les Observations y sont relevées (ticket 40).
_Avoid_: dimension (seul, ambigu entre nom du niveau et type)

**Hidden Blocks**:
Ce qu'un serveur garde du client tant que le joueur ne les voit pas : block entities des coffres, spawners, vaults (AntiPie), ou blocs remplacés (anti-xray). Leur révélation relance la recherche de structures du chunk ; l'écran du Crack le signale (ticket 40).

**Seed Source**:
L'origine d'une World Seed connue : monde solo, saisie manuelle, Crack intégré, ou mod tiers de crack.

**World Fingerprint**:
La Hashed Seed qu'un serveur envoie, retenue avec chaque Observation du Crack et chaque Feature observée pour dire de quel monde elle vient (ticket 39). Elle ne vaut empreinte que si elle est fiable : jamais trouvée falsifiée, et pas une nouvelle à chaque connexion.
_Avoid_: identifiant du monde

**Set-Aside World**:
Ce qu'un Seed Profile gardait d'un monde que le serveur ne joue plus (après un reset) : Observations, Features observées, Pins, World Seed, mis de côté ensemble dans le profil, jamais effacés, remis par Annuler (ticket 39).
_Avoid_: archive, monde supprimé

**Seed Profile**:
L'association mémorisée entre un monde joué (serveur ou sauvegarde solo) et sa World Seed confirmée, avec sa Seed Source.
_Avoid_: saved seed, world config

## Carte

**Seed Map**:
L'écran en jeu qui affiche ce qu'une World Seed génère dans une dimension.
_Avoid_: minimap, world map (ce sont les mods de cartes)

**Layer**:
Une catégorie d'information activable sur la Seed Map (biomes, un type de structure, slime chunks, spawn…).
_Avoid_: filter, overlay

**Feature**:
Un élément ponctuel prévu par la seed et affiché sur la Seed Map : une structure, le spawn, un slime chunk.
_Avoid_: POI, marker

**Feature Kind**:
Le type d'une Feature (village, stronghold, ancient city…).

**Predicted vs Observed**:
Une Feature est prédite tant qu'elle n'a été que calculée depuis la seed ; elle devient observée quand le joueur l'a vue en jeu.

**Estimated vs Checked**:
Les deux étapes du calcul d'une Feature prédite : estimée (placement et biome, instantané), puis vérifiée par la génération exacte du jeu. Une Feature estimée que la vérification rejette disparaît de la Seed Map.

**Completed**:
Marque posée par le joueur sur une Feature déjà visitée ou pillée.

## Export

**Pin**:
Un point choisi par le joueur sur la Seed Map, souvent posé sur une Feature, et propriété de Chunk Base Mod. Il a un nom et une couleur (une des huit de la palette), que le joueur choisit en le posant et peut changer.
_Avoid_: marker, bookmark

**Pin Group**:
Des Pins faits ensemble par « Épingler une zone » (ticket 37), un par Feature d'une zone : nommé d'après leurs Feature Kinds et leur nombre (« Cité antique ×12 »), une seule ligne du panneau des Pins, supprimé d'un coup. Ses Pins restent des Pins comme les autres (exportés, modifiables un par un).
_Avoid_: lot, sélection

**Map Mod**:
Un mod de cartes tiers (Xaero's, JourneyMap, VoxelMap, FTB Chunks…).

**Waypoint**:
Le point créé dans un Map Mod à partir d'un Pin. Supprimer le Pin supprime ses Waypoints ; un Waypoint que le joueur supprime dans le Map Mod supprime son Pin (ticket 38, avenant de l'ADR-0004).
_Avoid_: utiliser « waypoint » pour un Pin

## Textes du joueur

Les textes du jeu (`lang/fr_fr.json`, `lang/en_us.json`) disent les termes ci-dessus avec les mots du joueur, toujours
les mêmes (ticket 33, vérifié par `LanguageFilesTest`) :

| Terme | Français | Anglais |
|---|---|---|
| World Seed | seed du monde | world seed |
| Seed Map | Seed Map | Seed Map |
| Layer | calque (« Calques ») | layer (« Layers ») |
| Pin | Pin (masculin, avec majuscule) | pin |
| Crack | cracker de seed ; cracker la seed | seed cracker; crack the seed |
| chemin du lifting | méthode des structures | structures method |
| chemin des piliers de l'End | méthode des piliers de l'End | End pillars method |
| Hashed Seed | empreinte de la seed | seed hash |
| Feature Kind | nom de la carte (`chunkbasemod.feature.*`, `chunkbasemod.layer.*`), partout le même | idem |

Bits, Hashed Seed et Pillar Seed ne se montrent que dans les détails (infobulles) du cracker. Jamais de pluriel entre
parenthèses : une clé `.one` et une clé `.other` (`Wording`).
