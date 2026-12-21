# 40: Le Crack trouve des structures malgré AntiPie

**What to build:**
- Signalé par le joueur (celestesmpv3.boxtoplay.com, 2026-12-21) : des heures de jeu, plus d'une dizaine de connexions, et « Found: no structure yet ». Le serveur a le plugin **AntiPie** (anti « pie chart ») : il cache au client les blocs à block entity (coffres, spawners, vaults…) tant qu'ils ne sont pas en vue (remplacés ou absents dans le paquet de chunk, révélés plus tard par des mises à jour de blocs).
- Nos finders (`client/crack/`) : `ShipwreckFinder`, `BuriedTreasureFinder`, `TrialChambersFinder` reposent sur coffres/spawners/vaults ; les chunks ne sont analysés qu'à leur réception (`SeedSession.chunkReceived`).
- Décisions (défauts retenus, à consigner) :
  - Se renseigner sur ce que fait exactement AntiPie (source/description publique : quels blocs, remplacés par quoi, révélés quand, par quel paquet) et le consigner.
  - **Réanalyse sur révélation** : les mises à jour de blocs (bloc seul et section) qui font apparaître un bloc utile aux finders (coffre, spawner, trial spawner, vault, …) relancent l'analyse du chunk concerné (avec un garde-fou de débit), pour le Crack et les Observed Features.
  - **Finders moins dépendants des block entities** quand c'est possible sans perdre la précision (le Crack exige la position exacte du départ) : épave par sa coque (planches/bûches/escaliers des gabarits), trial chambers par leurs blocs de tuf/cuivre et la forme de l'entrée, etc. Ne jamais enregistrer une position douteuse : une fausse observation fait échouer tout le Crack.
  - Sur l'écran du Crack, si le serveur cache visiblement les blocs (heuristique : chunks reçus sans aucun block entity là où il en faut, ou plugin détecté), une ligne l'explique et conseille où chercher (structures visibles en surface : temples, igloos, huttes, épaves vues de près).
- Anglais et français ; README.

## Ce que fait AntiPie (recherche du 2026-12-21)

Sources : page Modrinth « Anti Pie » (plugin Bukkit/Spigot/Paper/Purpur et mod Fabric, serveur seulement, 1.18 à 26.3) et son code (github.com/JayDaMan53/anti-pie, CC0, commit 7a1b044 « 26.3 support », plateforme Bukkit par packetevents : `AntiPiePacketListener`, `VisibilityTracker`).

- **Ce qui est caché** : seulement les **block entities** des types listés dans `anti-pie.json5` (par défaut chest, trapped_chest, ender_chest, shulker_box, beacon, banner, skull, enchanting_table, lectern, campfire, conduit, sign, hanging_sign, decorated_pot, mob_spawner, piston, end_portal, end_gateway, structure_block, bell, brushable_block, trial_spawner, vault…). Dans le paquet de chunk, l'entrée de block entity est retirée ; **les blocs eux-mêmes (sections) ne sont pas touchés** : le client a bien l'état « coffre », « spawner », « vault »…, sans block entity (le coffre ne s'affiche pas).
- Les paquets `BlockEntityData`, `BlockUpdate` et `SectionBlocksUpdate` d'un bloc protégé sont annulés (ou filtrés) tant qu'il est caché.
- **Révélation** : un bloc protégé est visible s'il est à moins de `alwaysVisibleDistance` (5 blocs par défaut) ou si un lancer de rayon voxel depuis les yeux du joueur l'atteint (seuls les blocs pleins opaques arrêtent le rayon), vérifié par lots (32 par passe, 4 fois par seconde en mouvement, 1 fois immobile). Le serveur **renvoie alors le chunk entier** (`world.refreshChunk`, un `ClientboundLevelChunkWithLightPacket`), et le recache de même quand il redevient invisible.

**Conséquence** : nos finders (`client/crack/`) ne lisent que des états de blocs, jamais de block entity (les en-têtes le disent : « the block entity is not read »). AntiPie ne leur enlève donc rien, et ne peut pas expliquer à lui seul zéro ligne « observed ». Seul effet : les chunks renvoyés à la révélation étaient ignorés (un chunk n'était analysé qu'une fois par session), sans conséquence puisque ses blocs n'avaient pas changé.

**Cause la plus probable** : le serveur a aussi **Multiverse-Core**. Sur Paper, tout monde autre que le monde principal s'appelle `minecraft:<nom du monde>` (le monde d'une nouvelle saison créé par Multiverse, par exemple), pas `minecraft:overworld`. Or `StructureObserver` n'analysait que `Level.OVERWORLD` et `Level.END`, et `BiomeObserver` que `Level.OVERWORLD` : dans un tel monde, aucun chunk analysé, aucune structure, aucun biome — exactement le symptôme (zéro « observed », zéro « recorded for the Crack »). Les autres serveurs, où le joueur est dans le monde principal, marchent.

## Décisions (ticket 40, défauts retenus)

- **Dimension jouée** (`PlayedDimension`) : un niveau joue la dimension vanilla de son type de dimension (`minecraft:overworld`, `the_nether`, `the_end`) quel que soit son nom ; un autre type n'en joue aucune. Structures (Crack et Observed Features) et biomes sont relevés dans tout niveau qui joue l'Overworld (l'End pour les end cities et les piliers). Les mondes d'un même serveur ont souvent des seeds différentes : les Observations portent déjà l'empreinte (Hashed Seed) du monde où elles ont été faites (ticket 39), et le Crack ne compte que celles du monde courant tant que l'empreinte est fiable.
- **Réanalyse** (`RescanSchedule`) : un chunk reçu à nouveau (révélation AntiPie, retour du joueur, autre monde aux mêmes coordonnées) ou une mise à jour de bloc (bloc seul ou section) qui fait apparaître un bloc que les plugins cachent (coffre, coffre piégé, tonneau, spawner, trial spawner, vault, pierre moussue des anti-xray) relance l'analyse du chunk, au plus une fois toutes les 5 s par chunk ; un changement trop tôt est gardé et analysé à la fin de l'intervalle. Une structure retrouvée n'est pas enregistrée deux fois (le Crack et les Observed Features la gardent une fois).
- **Finders sans block entity** : rien à changer, ils n'en lisent déjà aucune (vérifié par le GameTest client ci-dessous, où le client n'a aucune block entity cachée).
- **Indice sur l'écran du Crack** (`HiddenBlocks`) : dès que 3 chunks sont arrivés avec un coffre, un spawner ou une vault sans sa block entity (le vanilla l'envoie toujours), une ligne dit que le serveur cache des blocs jusqu'à ce qu'on les voie, que le Crack les reconnaît quand même et où chercher (temples, huttes, igloos, épaves, monuments). Aussi dans `/cbm crack status`.

**Blocked by:** —

**Status:** in progress

- [ ] Test : chunk dont les coffres/spawners sont retirés puis révélés par une mise à jour de bloc → structure trouvée à la révélation, une seule fois
- [ ] Test : finders sans block entity (épave, trial chambers) donnent la même position que le finder actuel sur des structures vanilla, et ne donnent rien sur du bruit
- [ ] GameTest client : serveur qui imite AntiPie (block entities retirés des paquets de chunk, révélés à l'approche) → le Crack trouve la seed
