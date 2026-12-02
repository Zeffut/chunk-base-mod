# Le Crack intégré porte la logique de SeedcrackerX, limitée à 26.3

On reprend l'algorithme de SeedcrackerX (master du 2026-10-12, déjà en 26.3, MIT) plutôt que d'en écrire un nouveau. Il a fait ses preuves et son code utilise déjà les noms 26.3. On le **porte** au lieu de l'embarquer tel quel, pour quatre raisons :
- la logique de calcul doit vivre dans `common`, sans singletons Minecraft (chat, config, GUI) ;
- les Observations doivent passer par notre modèle et non par son DataStorage ;
- le résultat alimente Seed Resolution sous forme de Seed Candidates ;
- on ne cible que 26.3 et on veut supprimer le code mort pré-1.18.

**On garde :**
- le chemin « lifting » : desert pyramid, jungle pyramid, swamp hut, igloo et shipwreck (≥ 40 bits), qui donne la Structure Seed sans aller dans l'End ;
- les filtres buried treasure, monument, trial chambers et end city ;
- le chemin End Pillars avec la force brute 2^32 ;
- le comptage de bits ;
- les 16 bits hauts via `WorldSeed.fromHash` et la Hashed Seed.

**Dépendances :** les libs SeedFinding `mc_math`, `mc_seed`, `mc_core` et `mc_feature` (MIT), aux mêmes commits que SeedcrackerX. Elles vont en `implementation` dans `common` et sont embarquées en Jar-in-Jar dans `fabric`. Ces libs s'arrêtent à 1.21.3 : les salts et les paramètres de placement sont donc **vérifiés contre la génération vanilla 26.3** par des tests à réponse connue, et une structure divergente est corrigée localement, comme SeedcrackerX le fait pour Trial Chambers.

Le dépôt maven de ces commits (`maven.seedfinding.com`) étant inaccessible (ticket 15), les libs sont compilées depuis leurs sources GitHub aux mêmes commits, contrôlées par une empreinte SHA-256 des sources (`seedfinding/`). `mc_noise`, `mc_biome` et `mc_terrain` n'y sont compilées que pour compiler `mc_feature` et ne sont jamais livrées.

**On abandonne :**
- LattiCG, `mc_reversal`, `mc_biome`, `mc_noise` et `mc_terrain` ;
- les finders dungeon, fungus, emerald, desert well, end gateway et biome de SeedcrackerX (Seed Resolution vérifie déjà les biomes avec le World Model) ;
- le contournement anti-xray, Cloth Config et le rendu des cuboïdes ;
- **tout le code de base de données** (`Database`, lookup au login, `fetchSeeds`, soumissions) : aucune requête réseau sortante.
