# 12: Adaptateur Xaero's Minimap / World Map

**What to build:**
- Si Xaero's Minimap (ou World Map) est installé, chaque Pin crée un waypoint Xaero. La voie préférée est le système « third-party waypoints » (26.2+), sinon un set de waypoints dédié « Seed Atlas » (voir l'approche de XaeroPlus).
- Supprimer le Pin supprime le waypoint.
- Les internes de Xaero sont ARR et instables : tout accès est isolé ; en cas d'échec, l'adaptateur se désactive avec un log et le jeu continue.
- `compileOnly` contre le jar (maven Modrinth), jamais embarqué.

**Blocked by:** 10

**Status:** done

- [x] Le mod démarre sans Xaero
- [x] Vérification manuelle avec Xaero's Minimap 26.x : création, suppression, bonne dimension, visibilité dans la World Map
- [x] Les versions de Xaero testées sont notées dans le README

## Comments

**Livré (branche `ticket-12-xaero`) :**
- **Dépendance** : Xaero's Minimap `fabric-26.3-26.6.2` (Modrinth, `maven.modrinth:xaeros-minimap`, version vérifiée dans le `maven-metadata.xml` et l'API Modrinth, SHA-1 du jar identique à celui publié) en `compileOnly` dans `fabric`, dépôt `https://api.modrinth.com/maven` en `exclusiveContent` (groupe `maven.modrinth`). Versions dans `gradle.properties` (`xaeros_minimap_version`, `xaeros_world_map_version`). Jamais embarqué ; `suggests` dans `fabric.mod.json`.
- **Voie choisie : les « third-party waypoints »** de Xaero's (`xaero.hud.minimap.waypoint.thirdparty`), celle de son propre support Waystones, plutôt qu'un set dédié : rien n'est écrit dans les sets du joueur, rien ne reste si Seed Atlas est retiré, et la World Map les affiche. Chemin : `BuiltInHudModules.MINIMAP.getCurrentSession()` → `getWorldManager().getAutoRootContainer()` → `addSubContainer(root.getPath().resolve(getDimensionHelper().getDimensionDirectoryName(dimension)))` → `getThirdPartyWaypointManager().get(seedatlas:pins)` → `add(id, new Waypoint(x, y, z, nom, initiale, WaypointColor, WaypointPurpose.NORMAL))` / `remove(id)`.
- **Adaptateur** `fabric/.../compat/xaero/XaeroWaypointExporter` (id `xaero`, « Xaero's Minimap ») : seul endroit avec des classes de Xaero's. `isAvailable()` faux tant que Xaero's n'a ni session ni conteneur de monde. **Handle = id du Pin** (id du waypoint dans l'origine `seedatlas:pins`, dans le conteneur de la dimension du Pin, qui ne change pas). `update` ré-ajoute sous le même id (remplace, ou recrée un waypoint perdu). Couleur : la plus proche (distance RGB) dans `WaypointColor.values()` lu à l'exécution ; initiale : première lettre ou chiffre du nom en majuscule (`WaypointStyle`, dans `common/pin`).
- **Réexport** : Xaero's ne garde ces waypoints qu'en mémoire. Nouveau `Pins.reexport(exporterId)` (cœur, isolé comme le reste par `WaypointExport`) : chaque Pin est redonné à l'adaptateur s'il est utilisable et reçoit les Pins (mise à jour sous son handle, sinon création, nouveaux handles enregistrés). `XaeroCompat` l'appelle à chaque tick où Xaero's a un nouveau conteneur de monde ou un nouveau monde Seed Atlas, et quand l'export Xaero est réactivé dans les réglages : un Pin créé pendant que Xaero's n'était pas prêt ou que l'export était coupé y arrive donc aussi.
- **Enregistrement** : `XaeroCompat.registerIfLoaded()` dans `SeedAtlasFabricClient`, seulement si `xaerominimap` ou `xaerominimapfair` est chargé.
- **Isolation** : toute erreur d'appel de Xaero's (dont `LinkageError` après une mise à jour) passe par `WaypointExport`, qui coupe l'adaptateur pour la session ; l'appel du tick (conteneur courant) a son propre `try` et arrête alors le réexport, avec un log.
- README : section « Map mods » avec les versions testées. ADR-0004 précisé (third-party waypoints, réexport).

**Vérifié :**
- JUnit (`./gradlew test`, 186 tests, 0 échec) : `WaypointExportTest` (réexport : un Pin avec handle est mis à jour, un Pin sans handle est créé et son handle gardé après redémarrage ; un Map Mod qui ne reçoit pas les Pins est sauté, un qui lève une `NoSuchMethodError` est coupé sans toucher les Pins), `WaypointStyleTest` (couleurs des Pins vers les seize couleurs de chat, alpha ignoré, initiales).
- `./gradlew :fabric:runXaeroClientGameTest` vert (38 s) : nouvelle exécution qui ajoute les vrais jars de Xaero's Minimap `fabric-26.3-26.6.2` et World Map `fabric-26.3-1.47.2` par `fabric.addMods` et ne lance que `XaeroClientGameTest` (mod `seedatlas-gametest-xaero`, `fabric.client.gametest.modid`). Xaero's tourne bien dans ce Minecraft 26.3 non obfusqué. Le test : adaptateur enregistré et utilisable ; Pin « Village » (Overworld) → waypoint Xaero's « Village », initiale V, position exacte, couleur `RED`, third-party, absent du Nether ; Pin « fortress » (Nether) → waypoint F dans le conteneur du Nether, absent de l'Overworld ; renommage → « Home base », H ; suppression → waypoint parti ; touche de la World Map → `xaero.map.gui.GuiMap` ouverte ; monde fermé et rouvert → le waypoint est de nouveau là ; export coupé dans les réglages → un nouveau Pin n'arrive pas, export rétabli → il arrive ; suppression après rechargement. Captures (regardées) : `fabric/build/run/xaeroClientGameTest/screenshots/0000_xaero_minimap.png` (waypoint H rouge sur la minimap et dans le monde), `0001_xaero_world_map.png` (waypoint H rouge sur la World Map).
- `./gradlew :fabric:runClientGameTest` vert (3 min 19 s), sans Xaero's (56 mods chargés contre 60) ; `PinsClientGameTest` vérifie en plus qu'aucun adaptateur `xaero` n'est enregistré.
- `./gradlew build` vert (186 JUnit, 21 GameTests serveur) au second essai ; le premier a échoué uniquement sur la `ConcurrentModificationException` connue dans `StructureTemplate$Palette` (traitée sur une autre branche).

**Limites et risques :**
- Xaero's n'a pas d'API : `ThirdPartyWaypointManager`, `MinimapWorldRootContainer.addSubContainer`, le constructeur de `Waypoint`, `WaypointColor` peuvent changer à toute mise à jour ; l'adaptateur se coupe alors (log) et le GameTest Xaero's le dira. À relancer à chaque montée de version de Xaero's.
- Les third-party waypoints n'apparaissent pas dans les sets du joueur : il ne peut pas les éditer comme les siens (Xaero's permet de les masquer ; ce choix est mémorisé par Xaero's). Le joueur ne retrouve pas les Pins dans Xaero's si Seed Atlas est retiré (voulu).
- Couper l'export Xaero dans les réglages n'efface pas les waypoints déjà donnés dans la session ; ils ne reviennent plus au monde suivant.
- Pas de vérification par un humain dans le client de dev au-delà des captures : les critères ont été vérifiés par le GameTest avec le vrai Xaero's.
