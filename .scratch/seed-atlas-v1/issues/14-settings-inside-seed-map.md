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

- [ ] Le mod n'enregistre qu'une seule keybind, dont la valeur par défaut est la touche à gauche du 1 (`InputConstants.KEY_GRAVE`)
- [ ] Chaque réglage est modifiable depuis l'interface, et les réglages modifiés survivent à un redémarrage
- [ ] Le mod démarre sans Mod Menu ; avec Mod Menu, le bouton ouvre l'onglet Réglages
