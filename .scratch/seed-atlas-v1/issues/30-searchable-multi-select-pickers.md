# 30: Sélecteurs à recherche et à choix multiple (biomes, structures)

**What to build:**
- Retour du propriétaire : « si je cherche un biome, je peux en chercher que 1 à la fois et je suis obligé de cliquer jusqu'à ce que je trouve le bon biome, c'est vraiment pas pratique ». Aujourd'hui l'outil Biome est un `CycleButton` à faire défiler sur une soixantaine de biomes, qui n'en met qu'un en évidence ; l'outil Plus proche est aussi un `CycleButton` sur les Feature Kinds.
- Un **sélecteur à recherche et à choix multiple**, une seule classe réutilisée par les deux outils :
  - un champ de filtre (focus à l'ouverture du panneau ; filtre par nom traduit, sans tenir compte de la casse ni des accents, et par id) ;
  - une liste à cocher qui défile (molette, barre de défilement), avec la couleur de carte du biome ou l'icône de la Feature Kind sur chaque ligne ;
  - « Tous » / « Aucun » (sur les lignes filtrées), le nombre de cochés ;
  - tient dans la fenêtre par défaut (854 × 480) et aux petites échelles d'interface ; Échap vide d'abord le filtre, puis ferme le panneau, puis la carte.
- **Biome** : tous les biomes cochés gardent leur couleur, les autres sont atténués. « Trouver le plus proche » : recherche en fond du bloc le plus proche dont le biome est coché, depuis le joueur (ou le centre de la carte), dans un rayon de 10 000 blocs ; la carte s'y centre, un repère est dessiné, la ligne d'état donne le biome, la distance et les coordonnées. « Suivant » : la zone distincte suivante, plus loin. « Épingler » : un Pin à cet endroit.
- **Maj+clic** sur la carte : ajoute ou retire le biome sous la souris de la sélection (outil ouvert ou non).
- **Plus proche** : même sélecteur sur les Feature Kinds de la dimension ; « Trouver » donne la Feature la plus proche parmi tous les types cochés (les Completed restent sautées quand elles sont masquées).
- Les sélections sont gardées par dimension pour la session de jeu (fermer et rouvrir la carte les garde).
- Modèle dans `common`, derrière la façade Seed Map ; langues en_us et fr_fr ; README et spec.

**Blocked by:** aucun (suite des tickets 09, 21, 22)

**Status:** in-progress

- [ ] Test (façade Seed Map) : biome le plus proche d'un ensemble, vérifié contre la source de biomes vanilla ; « Suivant » donne une zone distincte plus loin ; rien dans le rayon ; annulation
- [ ] Test (façade Seed Map) : la Feature la plus proche parmi plusieurs Feature Kinds
- [ ] Test : surbrillance de plusieurs biomes (tuiles recolorées sans rééchantillonner)
- [ ] Test : filtre du sélecteur (casse, accents, id)
- [ ] GameTest client : outil Biome avec vraies frappes et vrais clics (filtre, deux biomes cochés, capture), Trouver + Suivant, Maj+clic ; Plus proche sur plusieurs types
- [ ] 26.3 : `./gradlew build`, GameTests client, Xaero's, test de fumée NeoForge ; 26.2 et 26.1.2 : `build` et GameTests client
- [ ] README, spec
- [ ] Vérification manuelle

## Comments
