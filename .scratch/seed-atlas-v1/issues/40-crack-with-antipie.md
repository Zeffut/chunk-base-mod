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

**Blocked by:** —

**Status:** in progress

- [ ] Test : chunk dont les coffres/spawners sont retirés puis révélés par une mise à jour de bloc → structure trouvée à la révélation, une seule fois
- [ ] Test : finders sans block entity (épave, trial chambers) donnent la même position que le finder actuel sur des structures vanilla, et ne donnent rien sur du bruit
- [ ] GameTest client : serveur qui imite AntiPie (block entities retirés des paquets de chunk, révélés à l'approche) → le Crack trouve la seed
