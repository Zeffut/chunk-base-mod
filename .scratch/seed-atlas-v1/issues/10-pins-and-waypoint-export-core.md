# 10: Pins et cœur de l'export de Waypoints

**What to build:**
- Clic droit sur la Seed Map (sur une Feature ou un point libre) : création d'un Pin (nom pré-rempli avec la Feature Kind, couleur, dimension).
- Les Pins sont affichés sur la carte, listés dans un panneau (renommer, supprimer, recentrer), persistés dans le Seed Profile, et annoncés en chat avec leurs coordonnées.
- Le module Waypoint Export :
  - registre d'adaptateurs avec détection de disponibilité ;
  - propagation création / suppression ;
  - correspondance entre un Pin et ses Waypoints ;
  - isolation des erreurs (log et désactivation d'un adaptateur).
- Aucun adaptateur réel dans ce ticket : un adaptateur factice sert aux tests.

**Blocked by:** 04, 06

**Status:** ready-for-agent

- [ ] Tests : créer et supprimer un Pin se propage à l'adaptateur factice ; un adaptateur qui lève une exception n'empêche ni les autres ni la création du Pin
- [ ] Les Pins survivent à une reconnexion
