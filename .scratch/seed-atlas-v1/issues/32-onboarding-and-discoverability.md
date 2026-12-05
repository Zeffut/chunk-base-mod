# 32: Prise en main et découvrabilité

**What to build:**
- Suite de la revue UX (`.scratch/ux-review/review.md`, points **F1**, **F2**, **F7**, **F12** et **F20**, ticket proposé n° 2).
- **F1, message d'arrivée** : rien ne dit que le mod existe ni comment ouvrir la Seed Map ; en multijoueur, une seed inconnue n'est jamais annoncée.
  - À l'arrivée dans un monde, une seule ligne dans le chat, préfixée « [Chunk Base Mod] », avec le vrai nom de la touche (« appuyez sur [²] ») ;
  - en multijoueur avec une seed inconnue : la seed est inconnue, comment ouvrir la carte, lancer le cracker ou saisir la seed ;
  - en solo, ou seed déjà connue : une ligne discrète « Seed Map : appuyez sur [²] » ;
  - cliquable ou survolable (touche, commandes), une fois par monde et par session de jeu ;
  - un réglage pour la couper (activée par défaut).
- **F2, aide des contrôles** : un bouton « ? » sur la carte et une touche libre ouvrent une légende compacte des gestes (glisser, molette, clic, clic droit, Maj + clic droit, Maj + clic, touches). Montrée d'office à la toute première ouverture de la carte (drapeau gardé dans les réglages), fermable.
- **F7, revenir sur soi** : un bouton « Moi » et une touche recentrent la carte sur le joueur (dans sa dimension).
- **F12, commandes** : `/cbm` et `/cbm help` listent les commandes avec une description, cliquables (la commande est proposée dans le chat) ; réponses toujours préfixées ; une seule syntaxe de seed affichée (`seed set <seed>`).
- **F20, clavier et échelle** : flèches (et touches de déplacement) pour déplacer la carte quand aucun champ de texte n'a le focus, + et - pour zoomer ; une échelle (« 100 blocs ») en bas de la carte.
- Anglais et français ; README (section des contrôles) ; histoires de la spec.

**Blocked by:** aucun

**Status:** done (sauf vérification manuelle)

- [x] Test : quand et quel message d'arrivée (solo, seed connue, seed inconnue, une fois par monde, réglage coupé)
- [x] Test : longueur « ronde » de l'échelle selon le zoom et la place
- [x] Test : `/cbm` et `/cbm help` (lignes cliquables, préfixe, une seule syntaxe de seed), préfixe des réponses
- [x] Test : nouveaux réglages (message d'arrivée, aide déjà vue) dans le fichier
- [x] GameTest client : message d'arrivée en multijoueur (seed inconnue) et en solo, capture
- [x] GameTest client : aide montrée à la première ouverture puis plus, « ? » et la touche la basculent, captures
- [x] GameTest client : « Moi », pan et zoom au clavier, échelle présente, captures (854 × 480 et 1920 × 1080, anglais et français)
- [x] GameTest client : `/cbm help` dans le chat
- [x] 26.3 : `./gradlew build`, GameTests client, Xaero's, test de fumée NeoForge ; 26.2 et 26.1.2 : GameTests client
- [ ] Vérification manuelle

## Comments

- **Décisions** (prises seul, mode autonome) :
  - **Message d'arrivée** (`JoinMessages`, `JoinMessageText`) :
    - une seule ligne, préfixée « [Chunk Base Mod] », une fois par monde (type et id du monde) et par session de jeu ;
    - dite 40 ticks après l'arrivée, puis dès que la seed est fixée (au plus 200 ticks), pour ne pas annoncer « seed inconnue » juste avant qu'elle soit trouvée ;
    - connue = solo, seed confirmée ou candidate : ligne grise « Seed Map : appuyez sur [touche] · commandes : /cbm help » ;
    - multijoueur et seed inconnue : la seed est inconnue, la touche pour ouvrir la carte, puis lancer le cracker ou `/cbm seed set <seed>` ;
    - le « [touche] » jaune porte une infobulle et propose `/cbm map` au clic (le texte de la touche ne se clique pas sinon) ; sans touche liée, la ligne renvoie à `/cbm map` ;
    - réglage `chat.join_message` (vrai par défaut), dans l'onglet Réglages, section Contrôles.
  - **Aide des contrôles** (`ControlsHelp`) :
    - touche **H** (libre sur la carte), bouton « ? » à gauche des onglets ; un clic sur le panneau, Échap ou la touche de la Seed Map la ferment aussi ;
    - montrée d'office à la toute première ouverture, drapeau `map.controls_help_seen` gardé dans les réglages ;
    - 9 lignes : glisser/flèches/touches de déplacement (leurs vrais noms, « ZQSD » en AZERTY), molette/+/-, clic, clic droit, Maj + clic droit, Maj + clic, C/Moi, H/?, Échap/touche de la carte ;
    - centrée dans la zone de la carte ; si elle est trop haute, elle descend sur la barre d'outils, puis passe en espacement serré (lignes de 9 px, marges de 4) ; fond presque opaque ;
    - l'infobulle de la carte est masquée tant que l'aide est affichée.
  - **Moi** : bouton « Moi » en bas, juste à gauche de la barre des Layers, et touche **C** ; recentre sur le joueur et passe dans sa dimension ; grisé si sa dimension n'a pas de carte. **Pas de suivi du joueur** : le jeu ne bouge pas tant que l'écran est ouvert, le suivi n'apporterait rien.
  - **Clavier** : flèches et touches de déplacement du joueur déplacent la carte de 48 px par appui ; `+`/`=` et `-` zooment au centre ; jamais quand un champ de texte a le focus. La touche de la Seed Map ferme l'outil en cours, sinon la carte.
  - **Échelle** (`ScaleBar`) : longueur ronde 1, 2 ou 5 × 10^n blocs, au plus 100 px, entre la barre d'outils et « Moi » ; la barre d'outils lui garde 64 px.
  - **Commandes** :
    - `/cbm` et `/cbm help` listent `map`, `status`, `seed set <seed>`, `seed forget`, `crack <...>` et `help`, chacune avec sa description ;
    - un clic **propose** la commande dans le chat (`SuggestCommand`, pas d'exécution directe) ;
    - nouvelle `/cbm map` (ouvre la carte au tick suivant, aussi depuis le chat) ;
    - toutes les réponses sont préfixées ; pour une réponse de plusieurs lignes, seule la première ;
    - une seule syntaxe de seed affichée (`seed set <seed>`), y compris dans l'infobulle du champ de seed.
  - **Correctif** : `/cbm crack reset` sans Crack ne relance plus le scan des chunks (NullPointerException vue en test unitaire).
  - **Tests** : `OnboardingClientGameTest` passe en premier (il lui faut une aide jamais vue) et marque l'aide vue à la fin ; `SeedMapScreenClientGameTest` la marque vue au début. `PinsClientGameTest` reste dernier. Le chat est lu par un mixin du seul jeu de sources des GameTests (`ChatLogMixin` sur `ChatComponent.addMessage`).
- **Mesures** (GameTest client, 26.3) :
  - aide, anglais 854 × 480 (427 × 240 GUI) : 278 × 140 à (4, 44) ; français 854 × 480 : 249 × 190 à (4, 37), en espacement serré (220 px de haut avant, qui sortait de l'écran) ;
  - aide, 1920 × 1080 (480 × 270 GUI) : anglais 288 × 130, français 293 × 130 ;
  - échelle : 100 blocs sur 50 px à 854 × 480, 200 blocs sur 100 px à 1920 × 1080 ; « Moi » à 5 px à droite.
- **Captures** (`fabric/build/run/clientGameTest/screenshots/`) : `onboarding_join_multiplayer`, `onboarding_join_singleplayer`, `onboarding_help_first_open_en_854x480`, `onboarding_help_button_en_854x480`, `onboarding_keyboard_pan_en_854x480`, `onboarding_centred_on_me_en_854x480`, `onboarding_en_854x480`, `onboarding_en_1920x1080_help`, `onboarding_fr_1920x1080_help`, `onboarding_fr_854x480`, `onboarding_fr_854x480_help`, `onboarding_fr_cbm_help`, `onboarding_en_cbm_help`.
- **Vérifié** (fenêtres cachées ; GameTests client sous le verrou) :
  - **26.3** :
    - `./gradlew build` : 282 tests JUnit, 1 ignoré (benchmark), 0 échec ; « All 22 required tests passed » (GameTests serveur).
    - `:fabric:runClientGameTest` passe (le premier passage avait échoué : aide française trop haute à 854 × 480, corrigée par l'espacement serré).
    - `:fabric:runXaeroClientGameTest` passe.
    - `:neoforge:runClientSmoke` : `CHUNKBASEMOD_SMOKE PASS` (vérifie aussi `/cbm help` et ouvre la carte par `/cbm map`).
  - **26.2** et **26.1.2** : `:fabric:runClientGameTest` passe, mêmes mesures de l'aide (le `build` de ces versions n'a pas été relancé).
- **Limites et risques** :
  - **Aide sur la barre d'outils** : à 854 × 480 elle couvre la barre d'outils jusqu'à ce qu'on la ferme (un clic dessus suffit).
  - **Noms de touches** : affichés tels que le jeu les nomme (« ² », « ZQSD » en AZERTY) ; une touche de la Seed Map non liée renvoie à `/cbm map`.
  - **Autres GameTests client** : ils voient désormais le message d'arrivée dans le chat (sans effet sur leurs vérifications).
  - **H et C** : touches fixes de l'écran de la carte, pas des KeyMapping réglables.
  - **Vérification manuelle** : pas faite par moi (aucune entrée OS).
