# Le mod s'appelle « Chunk Base Mod », sans se dire affilié à ChunkBase

**Remplace** la décision d'origine (« Le mod ne s'appelle pas ChunkBase », nom de travail Seed Atlas, mod id `seedatlas`, package `dev.zeffut.seedatlas`).

ChunkBase (chunkbase.com) est un site tiers dont le mod reprend l'usage : une Seed Map des biomes et structures. Les joueurs cherchent ce mod avec ce mot. Pour qu'on le trouve sur Modrinth, le propriétaire a choisi le nom public **Chunk Base Mod** (ticket 24, avant toute release publique) : mod id `chunkbasemod`, package `dev.zeffut.chunkbasemod`, commandes `/chunkbasemod` et l'alias court `/cbm`, config dans `config/chunkbasemod/`.

Contraintes gardées :

- Ni le logo, ni le visuel, ni la charte de ChunkBase, ni de code ou de données tirés du site.
- Le mod ne se présente jamais comme affilié, approuvé ou officiel. Le README et la description Modrinth portent la ligne « Chunk Base Mod is an independent project, not affiliated with or endorsed by ChunkBase (chunkbase.com). » ; la description du `fabric.mod.json` en porte une version courte.

Risque accepté : un nom aussi proche d'une marque peut valoir une plainte de ChunkBase ou un retrait sur Modrinth. Le propriétaire l'accepte en connaissance de cause. En cas de plainte, on renomme (mod id, package, dossier de config) ; le code concentre le nom dans `Constants.MOD_ID`/`MOD_NAME`, et `ConfigFolder` sait déjà reprendre le dossier de config d'un ancien nom.

Le dossier du dépôt reste « ChunkBase », et le dossier de tickets `.scratch/seed-atlas-v1/` garde son nom historique. Le dossier `config/seedatlas/` laissé par l'ancien nom est déplacé une fois vers `config/chunkbasemod/` (et `seedatlas.properties` devient `chunkbasemod.properties`) si le nouveau n'existe pas encore.
