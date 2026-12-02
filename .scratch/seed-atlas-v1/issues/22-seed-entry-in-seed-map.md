# 22: Saisir la World Seed dans la Seed Map

**What to build:**
- Story 3 de la spec : « taper une seed connue avec une commande **ou dans l'écran de la carte** ». Seule la commande `/seedatlas seed <seed>` existe ; la Seed Map n'a aucune saisie.
- Une saisie sobre de la World Seed dans la Seed Map :
  - sur l'écran « seed inconnue » (et « seed rejetée ») de l'onglet Carte, là où le joueur en a le plus besoin : un champ, un bouton « Utiliser », Entrée valide ;
  - quand une seed est déjà connue : section « Seed du monde » de l'onglet Réglages, avec l'état actuel, un champ et « Changer », et un bouton « Oublier » qui fait comme `/seedatlas seed forget`.
- Même lecture que la commande, partagée dans `common` : un nombre tel quel (négatif compris), tout autre texte haché comme l'écran de création de monde (`WorldOptions.parseSeed`, `String.hashCode`), espaces autour ignorés ; une saisie vide ne change rien et le dit.
- Même chemin que la commande : la seed passe par Seed Resolution comme Seed Source MANUAL (vérifiée, enregistrée selon les règles d'ADR-0003 et du ticket 20), jamais écrite directement dans un Seed Profile. Mêmes messages que la commande.
- Accessible au clavier (Tab, Entrée). En solo la seed est lue dans le monde : pas de saisie (décision à documenter). Langues en_us et fr_fr.

**Blocked by:** none

**Status:** done

- [x] Test : lecture partagée par la façade Seed Resolution (nombre, négatif, texte, trop grand pour un long, espaces, vide)
- [x] La commande utilise la même lecture et les mêmes messages
- [x] GameTest client : serveur multijoueur sans seed, seed tapée et validée dans la carte (clics et frappes réels), elle passe par la vérification (Rejected pour une mauvaise seed, Confirmed pour la bonne ; Candidate couverte par les tests unitaires, voir Limites) et la carte se dessine
- [x] GameTest client : changer la seed et l'oublier depuis l'onglet Réglages ; saisie vide refusée avec un message
- [x] `./gradlew build`, `./gradlew :fabric:runClientGameTest` et `./gradlew :fabric:runXaeroClientGameTest` verts
- [ ] Vérification manuelle

## Comments

**2026-12-02, fait (branche `ticket-22-seed-entry`).**

- **Interface** :
  - Onglet Carte, page « Seed du monde inconnue » (et « rejetée ») : sous l'explication, la ligne d'aide devient « Saisissez-la ci-dessous (un nombre, ou un texte comme à la création d'un monde), ou /seedatlas seed <seed> dans le chat. », puis un champ (indice grisé « Seed : un nombre ou un texte », 64 caractères au plus) et un bouton « Utiliser » ; Entrée dans le champ valide aussi. Le message de la commande s'affiche sous le champ (rouge pour un refus). Le bloc texte + saisie + progression du Crack est centré, sous les onglets. Pas de focus automatique : la touche du mod ne ferme pas l'écran, mais on évite qu'une frappe atterrisse dans le champ à l'ouverture ; Tab l'atteint.
  - Onglet Réglages, section « Seed du monde » (en tête) : une ligne d'état « 8675309 · Statut de la seed : Confirmée (saisie par vous) » (couleur de l'état), remplacée par le message de la dernière saisie jusqu'au changement d'état ; puis le champ et « Changer » (« Utiliser » sans seed) sur une ligne, puis « Oublier la seed du monde » (grisé sans seed), puis le Crack comme avant. L'écran se reconstruit quand l'état de la seed change (état, seed, source ou raison) ; le texte saisi et le message survivent aux reconstructions et à la réouverture pour une nouvelle seed.
  - Sur l'onglet Carte avec une seed connue : rien de plus (pas de bouton dans le panneau d'état), pour ne pas encombrer la carte ; changer ou oublier passe par Réglages.
- **Solo (décision)** : aucune saisie, ni sur la carte ni dans Réglages : la seed est lue dans le monde et Seed Resolution ne la remplace jamais ; la commande continue de le dire. Hors monde (Réglages ouverts depuis Mod Menu) : pas de saisie non plus.
- **Même chemin que la commande** : `SeedResolution.manualSeed(String)` (common) lit le texte avec `WorldOptions.parseSeed` (espaces autour ignorés, un nombre tel quel, sinon `String.hashCode`, vide → rien) puis propose la seed comme MANUAL. `fabric/seed/ManualSeed` (`available()`, `type(String)`, `forget()` → `Outcome(done, message)`) porte les contrôles et les messages ; `SeedCommands` et l'écran (`fabric/map/SeedEntry`) l'appellent tous les deux. Aucune écriture de Seed Profile hors de Seed Resolution : l'enregistrement suit les règles du ticket 20 une fois fusionné (vérifié : `git merge-tree` avec 695a528, aucun conflit).
- **Différence voulue avec la commande** : dans l'écran, le texte « forget » est une seed texte (hachée), alors que la commande le prend pour la sous-commande.
- **Vérifié** :
  - JUnit `TypedSeedTest` (par la façade Seed Resolution, valeurs attendues calculées hors de Java) : nombre, négatif, texte (« hello » → 99162322), nombre trop grand pour un long lu comme texte, espaces autour, vide et blanc sans effet. Rouge avant l'ajout de `manualSeed(String)` (compilation), vert après.
  - `./gradlew build` : 215 tests JUnit, 1 ignoré, 0 échec ; « All 21 required tests passed » (GameTests serveur). Pas de rejeu nécessaire.
  - `./gradlew :fabric:runClientGameTest` : BUILD SUCCESSFUL (deux fois, la seconde après le dernier changement de texte), 14 classes, `SeedEntryClientGameTest` ajoutée avant `PinsClientGameTest` (qui reste la dernière). Sur un serveur dédié de seed 8675309, Crack désactivé, vrais clics et frappes : page sans seed avec champ ; « Utiliser » sans rien → message `empty_seed`, état inchangé ; Tab jusqu'au champ, « 1 », Entrée → Rejected (Hashed Seed), source MANUAL, la page garde la saisie ; clic dans le champ, « 8675309 », clic « Utiliser » → Confirmed, la carte se dessine (61 à 78 % de pixels de biomes) ; onglet Réglages : la ligne montre 8675309 et « Confirmed » ; « hello » + Entrée → seed 99162322 Rejected, l'écran reste sur Réglages ; «  8675309  » + « Changer » → Confirmed ; « Oublier » → Unknown, plus de carte.
  - `./gradlew :fabric:runXaeroClientGameTest` : BUILD SUCCESSFUL.
  - Captures : `fabric/build/run/clientGameTest/screenshots/0034_seed_entry_unknown.png`, `0035_seed_entry_rejected.png`, `0043_seed_entry_settings.png`, `0044_seed_entry_forgotten.png` (et les `seed_entry_confirmed`).
- **Limites** :
  - Un changement d'état pendant qu'on tape dans le champ des Réglages (biomes qui confirment la seed) reconstruit l'écran : le texte est gardé mais le focus est perdu.
  - La Candidate « en attente d'Observations » (sans Hashed Seed) n'est pas vue en jeu : le serveur de test envoie toujours la Hashed Seed, donc la saisie donne Confirmed ou Rejected ; le classement Candidate reste couvert par `SeedResolutionTest`.
  - La ligne d'état des Réglages est un texte sur deux lignes au plus, aligné en haut de sa rangée.

**Reste manuel (case non cochée)** : en client de dev sur un vrai serveur, saisir une seed dans la carte au clavier AZERTY (caractères accentués d'une seed texte), relire les textes en français et à d'autres échelles d'interface.
