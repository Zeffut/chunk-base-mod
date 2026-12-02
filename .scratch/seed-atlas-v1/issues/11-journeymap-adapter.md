# 11: Adaptateur JourneyMap

**What to build:**
- Si JourneyMap est installé, chaque Pin crée un waypoint JourneyMap dans un groupe « Seed Atlas » via l'API officielle v2 (`@JourneyMapPlugin`, `WaypointFactory`, `IClientAPI`).
- Supprimer le Pin supprime le waypoint.
- Dépendance `compileOnly` sur `info.journeymap:journeymap-api-*:26.3-2.0.0` (maven.blamejared.com), déclarée optionnelle.

**Blocked by:** 10

**Status:** ready-for-agent

- [x] Le mod démarre sans JourneyMap
- [x] Vérification manuelle avec JourneyMap : création, suppression, bonne dimension (vérifiée par un GameTest client avec le vrai JourneyMap, pas par une session à la main)

## Comments

**Versions (lues sur les dépôts, pas devinées) :**
- API : `info.journeymap:journeymap-api-fabric:26.3-2.0.0` sur https://maven.blamejared.com (`<release>26.3-2.0.0</release>` du `maven-metadata.xml`, 2026-09-19). Le dépôt jm.gserv.me ne monte qu'à `26.2-2.0.0-SNAPSHOT`. `compileOnly`, `transitive = false`, dépôt exclusif filtré sur `info.journeymap` ; la licence de l'API interdit de redistribuer ses classes, le jar de Seed Atlas n'en contient aucune (vérifié : seules `compat/journeymap/*` de Seed Atlas).
- JourneyMap : `26.3-6.0.11+fabric` (Modrinth, publié le 2026-11-22, embarque `journeymap-api-fabric-26.3-2.0.0`), par le Maven de Modrinth (`maven.modrinth:journeymap`, dépôt exclusif filtré sur `maven.modrinth`). Ajouté **au seul classpath de `runClientGameTest`** (configuration `journeyMapRuntime`), pas aux GameTests serveur ni au client de dev ; `-PwithoutJourneyMap` l'enlève. Versions dans `gradle.properties`.

**Livré :**
- `fabric/.../compat/journeymap/` (seul endroit qui voit des types JourneyMap) :
  - `SeedAtlasJourneyMapPlugin` (`@JourneyMapPlugin(apiVersion = IClientAPI.API_VERSION)`, `IClientPlugin`, mod id `seedatlas`), déclaré par l'entrypoint `journeymap` du `fabric.mod.json` (c'est ainsi que JourneyMap 6 trouve les plugins sur Fabric) ; garde l'`IClientAPI` reçu.
  - `JourneyMapExporter` (`id` `journeymap`, nom « JourneyMap ») : `isAvailable()` = API reçue et JourneyMap en train de cartographier le monde (`getDataPath` non nul ; avant, JourneyMap met les Waypoints en file au lieu de les ranger). `create` : `WaypointFactory.createWaypoint(seedatlas, pos, nom, dimension, persistent = true)`, couleur du Pin, `addWaypoint`, puis rangé dans le groupe **« Seed Atlas »** (créé au premier Pin du monde, `createWaypointGroup` + `addWaypointGroup`, retrouvé par `getWaypointGroupByName`). **Handle = guid du Waypoint.** `update` : retire puis rajoute le même objet (nom, couleur, position, dimension mis à jour), guid inchangé, car l'API ne sauve que les nouveaux Waypoints. `delete` : `removeWaypoint` si le guid existe encore.
- Enregistré dans `SeedAtlasFabricClient` seulement si `FabricLoader.isModLoaded("journeymap")` ; `fabric.mod.json` : `suggests` `journeymap`. La ligne « JourneyMap : ON/OFF » des Réglages vient de ticket 10.
- Mondes : JourneyMap range ses Waypoints par monde (dossier `journeymap/data/sp/<save>` ou serveur ; en solo avec son serveur intégré, c'est le serveur qui les garde dans la sauvegarde) ; Seed Atlas n'appelle l'adaptateur que pour le monde joué, et un guid d'un autre monde n'y est simplement pas trouvé (UUID aléatoires), donc rien n'est touché ailleurs.

**Décisions prises seul :**
- Pas de test JUnit pour l'adaptateur : la correspondance Pin → Waypoint est une recopie de champs ; un test « pur » recalculerait la même chose (tautologique). Tout est vérifié à travers la vraie API de JourneyMap dans un GameTest client.
- Un Waypoint que le joueur a supprimé dans JourneyMap n'est pas recréé, ni au renommage du Pin ni au rattrapage (`update` rend le handle tel quel) : le joueur a choisi de l'enlever de sa carte.
- Le GameTest lit JourneyMap par un plugin propre au mod de GameTest (`JourneyMapProbe`, entrypoint `journeymap` du mod de GameTest), donc par l'API publique, pas par les internes de Seed Atlas.

**Vérifié :**
- `./gradlew :fabric:runClientGameTest` vert **avec JourneyMap** (4 min 9 s) : `JourneyMapClientGameTest` (avant `PinsClientGameTest`, qui reste dernier) dans un vrai monde solo : exporteur « JourneyMap » enregistré ; Pin « Base » (Overworld, 20 70 -30) → un Waypoint `seedatlas` de même nom, position, couleur, dimension `minecraft:overworld`, dans le groupe « Seed Atlas », listé par JourneyMap pour l'Overworld ; Pin « Fortress » (Nether, -40 64 25) → Waypoint du Nether à ces coordonnées, listé pour le Nether seulement ; renommage → même guid, nom « Home base » ; suppression du Pin du Nether → son Waypoint seul disparaît ; **un autre monde** n'a aucun de ces Waypoints ; **monde rouvert** → le Waypoint « Home base » est toujours là (même guid), et supprimer le Pin le supprime. Toute la suite client passe aussi avec JourneyMap chargé (dont les Pins et leur faux Map Mod). Capture : `fabric/build/run/clientGameTest/screenshots/0028_journeymap_waypoints.png` (numéro selon l'ordre de la suite) : le Waypoint « Base » sur la minicarte de JourneyMap.
- `./gradlew :fabric:runClientGameTest -PwithoutJourneyMap` vert (4 min 7 s) : JourneyMap absent du journal, aucun exporteur JourneyMap, toute la suite client passe → le mod démarre et marche sans JourneyMap.
- `./gradlew build` : compilation et 181 tests JUnit verts ; `runGameTest` (serveur, sans JourneyMap) a échoué sur la `ConcurrentModificationException` connue de `StructureTemplate$Palette` (génération de jigsaw lancée par `WorldModel.features`), sans lien avec ce ticket (corrigée sur une autre branche).

**Limites :**
- JourneyMap dans un GameTest : en solo, son serveur intégré garde les Waypoints et le client lui envoie chaque changement en paquet ; le test attend 2 s avant de quitter le monde, sinon les derniers changements sont perdus (un joueur qui quitte une fraction de seconde après un renommage pourrait le perdre aussi).
- Deux Pins exactement au même bloc, même dimension : JourneyMap prend le second Waypoint pour un doublon (même position et même groupe) et ne le garde pas ; le Pin reste, sans Waypoint.
- Couleur : JourneyMap reçoit le RGB du Pin ; son icône par défaut est utilisée (pas d'icône propre à Seed Atlas).
- `getWorldId()` de JourneyMap vaut `null` en solo (journalisé tel quel par le test).

**Rattrapage (après rebase sur `main`, qui a apporté ticket 12 et `Pins.reexport`) :**
- `JourneyMapCompat` (calqué sur `XaeroCompat`) enregistre l'adaptateur si JourneyMap est chargé et, à chaque tick client, appelle `Pins.reexport("journeymap")` **une fois** quand JourneyMap devient disponible pour le monde joué : nouveaux Pins (nouveau monde ou monde rouvert), nouveau dossier de données JourneyMap (`getDataPath`, non nul seulement quand JourneyMap cartographie), ou `export.journeymap.enabled` rallumé. Ainsi un Pin créé pendant que JourneyMap ne cartographiait pas encore, ou pendant que son export était coupé, reçoit son Waypoint.
- Idempotent, sans doublon, car JourneyMap garde ses Waypoints (contrairement à Xaero) : un Pin sans handle → `create` ; un handle dont le guid existe → `update`, qui ne touche à rien si nom, couleur, position et dimension sont déjà à jour (sinon retire/rajoute le même objet, même guid) ; un handle dont le guid n'existe plus (Waypoint supprimé par le joueur dans JourneyMap) → rien, handle gardé. Une erreur (API JourneyMap changée) coupe l'adaptateur pour la session, comme les autres appels.
- `JourneyMapClientGameTest` étendu : Pin « Outpost » créé export coupé → pas de Waypoint ; export rallumé → Waypoint créé (bonne position, couleur, groupe) ; Waypoint « Ruin » supprimé dans JourneyMap (par le plugin de test) → pas recréé quand l'export est recoupé puis rallumé ; monde rouvert → exactement « Home base » et « Outpost », mêmes guids, aucun doublon.

- Vérifié après rebase : `./gradlew build` vert (187 tests JUnit, 1 ignoré déjà présent dans `CrackTest`, 0 échec ; GameTests serveur « All 21 required tests passed », la `ConcurrentModificationException` est corrigée par `main`) ; `:fabric:runClientGameTest` vert avec JourneyMap et avec `-PwithoutJourneyMap` ; `:fabric:runXaeroClientGameTest` vert. Le GameTest étendu a d'abord échoué sans `JourneyMapCompat` (Waypoint « Outpost » jamais créé après rallumage).

**Reste manuel :** en client de dev avec JourneyMap installé (`runClient` ne le charge pas : mettre le jar dans `fabric/runs/client/mods`), poser des Pins sur la Seed Map, ouvrir la carte plein écran de JourneyMap et sa liste de Waypoints (groupe « Seed Atlas »), changer de dimension, et essayer un serveur multijoueur sans JourneyMap côté serveur (Waypoints rangés côté client).
