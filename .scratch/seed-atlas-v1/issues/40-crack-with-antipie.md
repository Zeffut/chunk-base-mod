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

**Status:** done

- [x] Test : un chunk reçu à nouveau ou une mise à jour de bloc qui fait apparaître un bloc caché → chunk réanalysé (au plus une fois par intervalle, le dernier changement jamais perdu) ; une structure retrouvée n'est pas enregistrée deux fois (`RescanScheduleTest`, `HiddenBlocksTest`, GameTest client)
- [x] Test : finders sans block entity — sans objet, ils n'en lisent aucune ; le GameTest client le prouve (le client n'a aucune block entity cachée et reconnaît les 15 structures)
- [x] Test : un monde nommé `minecraft:<nom>` de type overworld/the_end joue l'Overworld/l'End ; un autre type, aucune dimension (`PlayedDimensionTest`)
- [x] GameTest client : serveur qui imite AntiPie (block entities retirées des paquets de chunk, chunk renvoyé à l'approche) et un monde Multiverse (`minecraft:smp_season`) → les structures sont relevées, rien n'est compté deux fois au renvoi, l'écran du Crack signale les blocs cachés, le Crack trouve la seed (`CrackHiddenBlocksClientGameTest`)

## Comments

- **Ce qui change** : `PlayedDimension` (structures, biomes, et la Seed Map : position du joueur, dimension à l'ouverture), `RescanSchedule` dans `StructureObserver` (chunks reçus à nouveau, mises à jour de blocs via `ClientPacketListenerMixin.handleBlockUpdate/handleChunkBlocksUpdate`, vidage au tick), `HiddenBlocks` (détection et blocs révélateurs), ligne `chunkbasemod.crack.hidden_blocks` sur l'écran du Crack (tant qu'aucune méthode n'est prête) et dans `/cbm crack status`. GameTest : `AntiPieImitation` + `AntiPieChunkPacketMixin` (côté serveur, source set gametest seulement), dimension `data/minecraft/dimension/smp_season.json` du mod de GameTest (présente dans tous les mondes de GameTest, inutilisée ailleurs).
- **Capture** (regardée) : `crack_hidden_blocks.png` : après 4 structures, la ligne sous l'indice « Où chercher ».
- **Vérifié** (fenêtres cachées ; GameTests client sous le verrou) : 
  - **26.3** : `./gradlew build` : 367 tests JUnit (1 ignoré, 0 échec), « All 23 required tests passed » ; `:fabric:runClientGameTest` passe (suite complète, `CrackHiddenBlocksClientGameTest` en ~50 s, `PinsClientGameTest` toujours dernier) ; `:fabric:runXaeroClientGameTest` passe ; `:neoforge:runClientSmoke` : `CHUNKBASEMOD_SMOKE PASS`.
  - **26.2** : `./gradlew build -Pmc=26.2` (« All 22 required tests passed ») et `:fabric:runClientGameTest -Pmc=26.2` passent. 26.1.2 pas lancé.
- **Limites et risques** :
  - Le diagnostic Multiverse est une déduction (plugin présent, symptôme identique) : pas de log du joueur montrant le nom du monde. À confirmer au prochain essai sur ce serveur (la ligne « observed » doit apparaître).
  - D'autres causes possibles sur ce serveur, non traitées : anti-xray de Paper en mode 2/3 (blocs enfouis remplacés : une structure peut ne pas être reconnue tant que le joueur ne l'a pas découverte ; la réanalyse sur mise à jour aide pour les coffres et la pierre moussue seulement), ViaVersion si le serveur n'est pas en 26.x.
  - Un joueur qui revient souvent sur les mêmes chunks les fait réanalyser (au plus une fois par 5 s chacun) : un peu plus de travail sur le thread des finders, sans effet sur l'image.
  - La détection des blocs cachés lit, dans chaque chunk reçu, les sections dont la palette contient un coffre/spawner/vault (jusqu'à la détection seulement).
