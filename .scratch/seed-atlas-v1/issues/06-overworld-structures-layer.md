# 06: Layers des structures de l'Overworld

**What to build:**
- La Seed Map affiche, sous forme d'icônes, les Features prédites des Feature Kinds de l'Overworld listés dans la spec (village… trial chamber, sans stronghold).
- La viabilité de chaque structure est vérifiée par son biome, comme en vanilla.
- Une barre latérale permet de basculer chaque Layer, avec tout cocher / tout décocher. Le survol d'une icône indique son type et ses coordonnées.
- Le World Model expose « Features d'un Kind dans une région ».

**Blocked by:** 03

**Status:** ready-for-agent

- [ ] Test à réponse connue : pour 2 seeds fixes, les villages, ancient cities, trial chambers et monuments prédits dans une région correspondent aux structures réellement générées
- [ ] Les Layers désactivés ne sont pas calculés
- [ ] Vérification manuelle en jeu : ≥ 3 structures prédites visitées et présentes
