# 33: Textes du joueur : cracker et français

**What to build:**
- Suite de la revue UX (`.scratch/ux-review/review.md`, points **F11**, **F15** et **F16**, ticket proposé n° 3).
- **F11, cracker en langage joueur** : la page du cracker de seed (`CrackPanel`) et `/cbm crack status` parlent encore en développeur (« Lifting path », « End pillars path », « bits », « 136.0 / 40 bits », « pillar seed », « pyramid(s) »). Captures : `crack_checklist_collecting.png`, `crack_checklist_ready.png`.
  - une progression par méthode, en % plafonné à 100 et une barre (« Méthode des structures : 72 % ») ;
  - ce qu'il reste à trouver, en clair (« Trouvez encore environ 2 structures parmi : … ») ;
  - pour la méthode de l'End, ce qui manque (« Il manque : voir les piliers de l'île centrale de l'End ») ;
  - de vrais pluriels (clés singulier / pluriel, jamais « (s) ») ;
  - les chiffres techniques (bits, empreinte de la seed, valeur des piliers, seeds possibles) dans une infobulle « détails » pour les joueurs avertis ;
  - pareil pour `/cbm crack status` (détails au survol des lignes du chat) ;
  - les données (`CrackRequirements`) ne changent pas, seulement leur présentation (+ une aide pour les pluriels et les pourcentages, testée).
- **F15, lexique français** : un seul lexique joueur (tableau ci-dessous), appliqué à tout `fr_fr.json` (et à `en_us.json` pour la cohérence : mêmes termes partout, casse de phrase) ; plus de « World Seed », « lifting », « pillar seed », « slime chunks » en français ; espaces avant « : », « ; », « ? », « ! » et « % » comme déjà utilisé.
- **F16, un nom par structure** : une structure porte exactement un nom par langue partout (barre des calques, sélecteurs, infobulles, « Plus proche », cracker) : le cracker reprend les noms de la carte ; « de Overworld » → « de l'Overworld » et autres élisions.
- Un test : `en_us` et `fr_fr` ont les mêmes clés, et `fr_fr` ne contient aucun terme interdit (World Seed, lifting, pillar seed, Layer, « (s) »…).

**Lexique joueur** (le glossaire `GLOSSARY.md` reste celui du code ; voici les mots montrés au joueur) :

| Concept (glossaire) | Français | Anglais |
|---|---|---|
| World Seed | seed du monde (« Seed du monde » en début de phrase) | world seed |
| Seed Map | Seed Map (nom propre : « la Seed Map ») | Seed Map |
| Layer | calque, « Calques » en titre | layer, « Layers » en titre |
| Pin | Pin (masculin, avec majuscule : « pin » est l'arbre) | pin |
| Waypoint | waypoint | waypoint |
| Map Mod | mod de cartes | map mod |
| Completed | terminée | completed |
| slime chunk | chunk à slimes | slime chunk |
| world spawn | point d'apparition | world spawn |
| Crack | cracker de seed (l'outil), cracker la seed (l'action) | seed cracker, crack the seed |
| lifting path | méthode des structures | structures method |
| End pillars path | méthode des piliers de l'End | End pillars method |
| Hashed Seed | empreinte de la seed | seed hash |
| Structure Seed candidates | seeds possibles | possible seeds |
| pillar seed | valeur des piliers (détails seulement) | pillar seed (details only) |
| bits | détails seulement | details only |
| Seed Profile | (pas montré : « retenue pour ce serveur ») | (not shown: "remembered for this server") |
| Overworld, Nether, End | l'Overworld, le Nether, l'End | the Overworld, the Nether, the End |
| structures | noms de la carte : `chunkbasemod.feature.*` (un), `chunkbasemod.layer.*` (plusieurs) | same keys |

**Blocked by:** aucun

**Status:** done (sauf vérification manuelle)

- [x] Test : pourcentage et état de chaque méthode, pluriels, ce qu'il reste à trouver
- [x] Test : textes du cracker en français et en anglais (langue injectée), sans jargon, avec les détails techniques à part
- [x] Test : fichiers de langue (mêmes clés, termes interdits en français, noms des structures du cracker = noms de la carte)
- [x] GameTest client : page du cracker (relevé, prête, calcul) en anglais et en français à 854 × 480, captures
- [x] 26.3 : `./gradlew build`, GameTests client, Xaero's, test de fumée NeoForge ; 26.2 et 26.1.2 : GameTests client
- [ ] Vérification manuelle

## Comments

- **Décisions** (prises seul, mode autonome) :
  - **Lexique** : tableau ci-dessus, repris dans `GLOSSARY.md` (section « Textes du joueur »). « Seed Map » reste un nom propre ; « Layers » devient « Calques » en français ; « Pin » est gardé en français (avec majuscule, « pin » étant l'arbre ; le verbe « Épingler » reste) ; en anglais, casse de phrase (« world seed », « layer », « pin » en milieu de phrase, états de la seed en minuscules).
  - **Deux méthodes** au lieu de « chemins » : structures (bits de lifting / 40, plafonné, 100 % seulement une fois prête) et piliers de l'End (moitié pour les piliers vus et justes, moitié pour les bits de toute structure / 32). Pourcentage arrondi vers le bas (`Wording.percent`), « prête ✔ » à la place de 100 %.
  - **Ce qui manque**, en clair : « Trouvez encore environ N structure(s) parmi : » + les noms pluriels de la carte des cinq structures de lifting ; pour l'End « Il manque : voir les piliers de l'île centrale de l'End », piliers mal lus en rouge avec `/chunkbasemod crack reset`, puis « Structures : assez ✔ » ou « Trouvez encore environ N structures de tout type ».
  - **Structures trouvées** sur une ligne commune au-dessus des méthodes : nom singulier de la carte, « 3 Igloos » (nom pluriel de la carte) au-delà d'une (« ×3 » se retrouvait seul en fin de ligne).
  - **Détails techniques** (bits de lifting, filtres s'il y en a, empreinte de la seed, seeds de structures possibles, valeur des piliers, bits de toute structure) : infobulle au survol d'une méthode sur la page, et au survol du titre de la méthode dans `/cbm crack status`. Pas d'icône « ⓘ » (glyphe non garanti par la police).
  - **Pluriels** : clés `.one` / `.other` (`Wording.pluralKey`, `Wording.counted`) ; un compte de 0 n'est jamais affiché. Pourcentages par la clé `chunkbasemod.percent` (« 72% », « 72 % »).
  - **Un nom par structure** : les clés `chunkbasemod.crack.kind.*` sont supprimées, le cracker passe par `ObservedFeatures.featureKind` (rendu public) et les clés `feature.*` / `layer.*`. Écarts de la carte corrigés : « Avant-postes » → « Avant-postes de pillards », « Point d'apparition du monde » → « Point d'apparition », « Fortresses » → « Nether fortresses » ; dans les textes : « monuments océaniques » (plus « sous-marins »), « cabanes de sorcière ».
  - **Élisions et petits écarts** : infobulle des dimensions par dimension (« Affiche la carte de l'Overworld / du Nether / de l'End ») ; « Tout » → « Tous » ; « cliquez sur le point » ; « Seed Profile » remplacé par « n'est plus retenue pour ce serveur ».
  - **Clés supprimées** (plus utilisées) : `crack.lifting*`, `crack.filters*`, `crack.hashed_seed.*`, `crack.pillars*`, `crack.path.*`, `crack.any_bits*`, `crack.structures*`, `crack.biome_check`, `screen.chunkbasemod.dimension.tooltip`.
  - **Tests** : `CrackStatusTextTest` (7, langue injectée depuis les fichiers du mod), `LanguageFilesTest` (6 : mêmes clés, mots interdits en français, pas de « (s) » en anglais, élisions, espace avant « : ; ? ! », noms du cracker = noms de la carte). `CrackWordingClientGameTest` (avant `PinsClientGameTest`, qui reste dernier) donne au Crack de vraies structures du serveur et prend les captures ; il attend 15 s après la connexion pour que les toasts vanilla disparaissent.
- **Textes, avant / après** (anglais, 854 × 480) :
  - avant : « Lifting path: 36.7 / 40 bits (not ready) », « Structures: 1 desert pyramid(s), 1 jungle pyramid(s)…; about 1 more », « Filters: 1 trial chambers (+8.9 bits…) », « Hashed Seed: received from the server », « End pillars path (not ready) », « Pillars: not seen yet », « Structures of any kind: 45.6 / 32 bits » ;
  - après : « Found: Desert pyramid, Jungle temple, Swamp hut, Igloo », « Structures method: 91% » + barre, « Find about 1 more structure among: Desert pyramids, Jungle temples, Swamp huts, Igloos, Shipwrecks », « End pillars method: 50% » + barre, « Missing: see the pillars of the End's central island », « Structures: enough ✔ » ;
  - français : « Méthode des structures : 91 % », « Trouvez encore environ 1 structure parmi : Temples du désert, … », « Méthode des piliers de l'End : 50 % », « Il manque : voir les piliers de l'île centrale de l'End », « Trouvées : 3 Temples du désert, … », « Méthode des structures : prête ✔ ».
- **Captures** (`fabric/build/run/clientGameTest/screenshots/`) : `crack_wording_{collecting,details,ready,computing}_{en_us,fr_fr}_854x480`, `crack_wording_status_fr_fr`.
- **Vérifié** (fenêtres cachées ; GameTests client sous le verrou) :
  - **26.3** : `./gradlew build` : 295 tests JUnit, 1 ignoré (benchmark), 0 échec ; « All 22 required tests passed » ; `:fabric:runClientGameTest`, `:fabric:runXaeroClientGameTest` passent ; `:neoforge:runClientSmoke` : `CHUNKBASEMOD_SMOKE PASS`.
  - **26.2** et **26.1.2** : `:fabric:runClientGameTest` passe (le `build` de ces versions n'a pas été relancé).
- **Limites et risques** :
  - **Pourcentage de la méthode de l'End** : la moitié pour les piliers est un choix de présentation, pas une mesure du calcul.
  - **« environ N »** reste une estimation prudente (les structures les moins informatives, les épaves).
  - **Détails** : seulement au survol, rien ne signale qu'ils existent (choix : ne pas encombrer la page).
  - **Ancienne syntaxe** : les textes gardent `/chunkbasemod crack …` ; les Pins nommés par défaut et les profils déjà enregistrés ne changent pas.
  - **Vérification manuelle** : pas faite par moi (aucune entrée OS).
