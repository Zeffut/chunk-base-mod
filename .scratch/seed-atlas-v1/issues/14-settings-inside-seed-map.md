# 14: Réglages dans l'interface de la Seed Map

**What to build:**
- Le mod n'a qu'une touche, et tous les réglages sont accessibles **dans** l'interface qu'elle ouvre (onglet ou panneau « Réglages » de la Seed Map). Aucun autre écran n'est nécessaire.
- Réglages couverts :
  - Crack activé ou désactivé ;
  - Layers affichés par défaut ;
  - palette de couleurs des biomes ;
  - masquer les Completed (dès le ticket 13) ;
  - Map Mods qui reçoivent les Pins (tous par défaut ; chaque adaptateur des tickets 11 et 12 y ajoute sa ligne) ;
  - rappel de la touche actuelle, avec un bouton vers les contrôles vanilla pour la changer.
- Persistance dans un fichier de config lisible.
- Mod Menu en option (`compileOnly`) : son bouton de configuration ouvre la même interface, sur l'onglet Réglages.

**Blocked by:** 16

**Status:** ready-for-agent

- [x] Le mod n'enregistre qu'une seule keybind, dont la valeur par défaut est la touche à gauche du 1 (`InputConstants.KEY_GRAVE`)
- [x] Chaque réglage est modifiable depuis l'interface, et les réglages modifiés survivent à un redémarrage
- [x] Le mod démarre sans Mod Menu ; avec Mod Menu, le bouton ouvre l'onglet Réglages

## Comments

**Livré (branche `ticket-14-settings`) :**
- Interface : deux onglets en haut à droite de la Seed Map, Carte et Réglages (boutons vanilla, l'onglet courant est grisé). L'onglet Réglages pose un panneau centré sur la carte, qui reste visible autour, donc un changement de palette se voit tout de suite. Sections Seed du monde (Crack intégré), Carte (couleurs des biomes, Layer des biomes à l'ouverture), Commandes (« Ouvrir la Seed Map : ² » et un bouton « Changer dans Commandes… » vers `KeyBindsScreen` ; Terminé ou Échap ramène sur l'onglet Réglages). Tout est en widgets vanilla (`CycleButton`, `Button`, `StringWidget`), donc atteignable avec Tab et Entrée, avec une infobulle par réglage. Pas de YACL, de Cloth Config ni d'owo.
- Modèle (`common`) : `Setting<T>` (clé, défaut, lecture, écriture, commentaire) et `Settings` (valeur immuable : `get(Setting)`, `with(Setting, value)`, `load(Path)`, `save(Path)`, raccourcis `crackEnabled()`, `palette()`, `shownByDefault(Layer)`). `Settings.KNOWN` liste les réglages dans l'ordre du fichier. `SettingsStore` est inchangé (`get`, `update`, `onChange`).
- Fichier `config/seedatlas/seedatlas.properties` : un commentaire par réglage (`crack.enabled`, `map.palette=in_game|classic`, `layer.biomes.default`). Une valeur illisible garde son défaut. Les clés inconnues sont réécrites telles quelles sous un commentaire.
- `BiomePalette` devient une enum : `IN_GAME` (palette précédente) et `CLASSIC` (couleurs franches et contrastées, propres à Seed Atlas, une couleur distincte par biome vanilla). `BiomeTile` garde ses biomes et calcule ses pixels par palette à la demande, donc changer de palette recolore sans rééchantillonner. `TileTextures` jette ses textures au changement de palette.
- `Layer` (enum, `BIOMES` aujourd'hui) : chaque Layer a son réglage `layer.<id>.default`, créé automatiquement, et sa rangée dans l'onglet.
- Mod Menu `com.terraformersmc:modmenu:21.0.2` (la version pour 26.3 sur maven.terraformersmc.com ; la 22.x demande 26.4) en `compileOnly`, déclaré en `suggests`. L'entrypoint `modmenu` (`fabric.compat.ModMenuIntegration`) appelle `SeedMapScreen.openSettings(minecraft, parent)` ; à la fermeture, on revient à `parent`. Ça marche aussi depuis l'écran titre, sans monde.

**Point d'extension pour les tickets 06–08, 11–13 :** un réglage = une constante `Setting` dans `Settings` (ajoutée à `KNOWN`) + une rangée dans `SettingsTab.rows()`, en général `SettingsTab.toggle(section, setting, key)` ou `SettingsTab.choice(...)` ; ajouter une `Section` si besoin (par ex. EXPORT pour les Map Mods, FEATURES pour masquer les Completed). Un nouveau `Layer` obtient son réglage et sa rangée sans autre changement ; seul l'affichage dans `SeedMapScreen` reste à écrire (`shows(layer)`).

**Vérifié :**
- JUnit (`./gradlew build`, vert) : `SettingsTest` (défauts et fichier écrit, édition à la main, valeurs illisibles, aller-retour complet, clés inconnues conservées, changement enregistré et annoncé, changement sans effet ni enregistré ni annoncé), `BiomePaletteTest` (deux palettes, recherche par id, couverture de tous les biomes vanilla, couleurs distinctes dans CLASSIC), `SeedMapTest` (tuile recolorée sans nouveau calcul).
- `./gradlew :fabric:runClientGameTest` vert, 1 min 11 s. `SettingsClientGameTest` vérifie :
  - une seule KeyMapping du mod, catégorie Seed Atlas, défaut `KEY_GRAVE` ;
  - la touche ouvre l'onglet Carte ; clics réels sur l'onglet Réglages, puis sur palette, Layer et Crack ;
  - effets : 81 % des pixels dans les couleurs CLASSIC, moins de 5 % de biomes une fois le Layer masqué, lignes du fichier ;
  - au clavier, Tab jusqu'à la palette puis Entrée ;
  - relecture par un `SettingsStore` neuf (redémarrage) ;
  - aller-retour vers les contrôles vanilla ;
  - `ModMenu.getConfigScreen("seedatlas", écranDeMods)`, en jeu et depuis l'écran titre, ouvre l'onglet Réglages, et Échap revient à l'écran de Mod Menu.
- `MultiplayerSeedClientGameTest` : sur le serveur dédié, l'onglet arrête le Crack en cours (`SeedSession.crack()` vide), puis le relance.
- Sans Mod Menu : `./gradlew :fabric:runClient` (Mod Menu absent du runtime principal) charge le mod (« Seed Atlas loaded on Fabric client ») jusqu'au chargement de l'interface ; client arrêté ensuite.
- Capture de l'onglet : `fabric/build/run/clientGameTest/screenshots/0004_settings_tab.png`.

**Reste manuel :**
- Cliquer le vrai bouton « Configurer » dans la liste de Mod Menu : le test appelle `ModMenu.getConfigScreen`, ce que fait ce bouton, sans naviguer dans la liste.
- Relecture visuelle à d'autres échelles d'interface ou fenêtres très petites : le panneau ne défile pas encore. Il faudra un défilement quand les tickets 11–13 ajouteront des rangées.
- Changer réellement la touche dans les contrôles vanilla (le test fait seulement l'aller-retour).
