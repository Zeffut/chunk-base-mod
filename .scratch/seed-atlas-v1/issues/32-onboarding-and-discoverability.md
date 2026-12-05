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

**Status:** in-progress

- [ ] Test : quand et quel message d'arrivée (solo, seed connue, seed inconnue, une fois par monde, réglage coupé)
- [ ] Test : longueur « ronde » de l'échelle selon le zoom et la place
- [ ] Test : `/cbm` et `/cbm help` (lignes cliquables, préfixe, une seule syntaxe de seed), préfixe des réponses
- [ ] Test : nouveaux réglages (message d'arrivée, aide déjà vue) dans le fichier
- [ ] GameTest client : message d'arrivée en multijoueur (seed inconnue) et en solo, capture
- [ ] GameTest client : aide montrée à la première ouverture puis plus, « ? » et la touche la basculent, captures
- [ ] GameTest client : « Moi », pan et zoom au clavier, échelle présente, captures (854 × 480 et 1920 × 1080, anglais et français)
- [ ] GameTest client : `/cbm help` dans le chat
- [ ] 26.3 : `./gradlew build`, GameTests client, Xaero's, test de fumée NeoForge ; 26.2 et 26.1.2 : GameTests client
- [ ] Vérification manuelle

## Comments
