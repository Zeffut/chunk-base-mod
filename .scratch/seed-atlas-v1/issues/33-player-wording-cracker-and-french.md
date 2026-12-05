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

**Status:** in progress

- [ ] Test : pourcentage et état de chaque méthode, pluriels, ce qu'il reste à trouver
- [ ] Test : textes du cracker en français et en anglais (langue injectée), sans jargon, avec les détails techniques à part
- [ ] Test : fichiers de langue (mêmes clés, termes interdits en français, noms des structures du cracker = noms de la carte)
- [ ] GameTest client : page du cracker (relevé, prête, calcul) en anglais et en français à 854 × 480, captures
- [ ] 26.3 : `./gradlew build`, GameTests client, Xaero's, test de fumée NeoForge ; 26.2 et 26.1.2 : GameTests client
- [ ] Vérification manuelle

## Comments
