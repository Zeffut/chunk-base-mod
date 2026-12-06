# 37: Pins en masse dans une zone

**What to build:**
- Demande du joueur : « ajouter des pins en masse, par exemple un waypoint pour chaque ancienne cité entre 2500 2500 et -2500 -2500 ».
- **Précision du joueur : « faut qu'on puisse faire ça depuis l'interface de façon intuitive ».** L'interface est le chemin principal, la commande est secondaire : bouton visible avec infobulle et clic droit sur la carte, rectangle tracé à la souris avec le nombre en direct, types cochés par défaut = ceux affichés, bouton de confirmation explicite (« Épingler 12 anciennes cités »), Échap pour annuler, toast avec Annuler.
- Décisions (défauts retenus, à consigner dans le ticket) :
  - **Sur la carte** : une action « Épingler une zone » (barre d'outils ou panneau des Pins) : on choisit un ou plusieurs Feature Kinds de la dimension affichée (même liste cochable que « Plus proche »), une zone par deux coins X/Z (champs préremplis avec la vue visible ; on peut aussi tracer un rectangle à la souris), on voit le nombre trouvé avant de confirmer.
  - **En commande** : `/chunkbasemod pins area <kind> <x1> <z1> <x2> <z2>` (et `/cbm`), dans la dimension du joueur ; suggestions des kinds.
  - Les Features viennent de la même source que les icônes de la carte (vérifiées par biome comme pour l'affichage, ex. ancienne cité). Pas de doublon d'une Pin déjà au même endroit.
  - Plafond (ex. 256 par opération) : au-delà, rien n'est créé et le message dit combien et de réduire la zone.
  - Les Pins créées ensemble forment un groupe nommé (« Ancient City ×12 ») qu'on peut supprimer d'un coup dans le panneau des Pins ; elles s'exportent comme les autres Pins (Xaero's, JourneyMap).
  - Le calcul se fait en arrière-plan, sans figer le jeu ; message de fin dans le chat ou un toast.
- Vocabulaire du `GLOSSARY.md` (Pin, Feature Kind, Waypoint) ; anglais et français ; README et aide à jour.

**Blocked by:** —

**Status:** in progress

- [ ] Test : Pins en masse via la façade (zone, kinds, doublons ignorés, plafond, groupe supprimable, coins dans n'importe quel ordre)
- [ ] GameTest : la commande sur un monde réel crée les Pins attendues
- [ ] GameTest client : « Épingler une zone » sur la carte, compte affiché, Pins créées et exportées ; suppression du groupe ; captures
