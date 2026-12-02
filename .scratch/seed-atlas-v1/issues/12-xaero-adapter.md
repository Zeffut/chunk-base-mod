# 12: Adaptateur Xaero's Minimap / World Map

**What to build:**
- Si Xaero's Minimap (ou World Map) est installé, chaque Pin crée un waypoint Xaero. La voie préférée est le système « third-party waypoints » (26.2+), sinon un set de waypoints dédié « Seed Atlas » (voir l'approche de XaeroPlus).
- Supprimer le Pin supprime le waypoint.
- Les internes de Xaero sont ARR et instables : tout accès est isolé ; en cas d'échec, l'adaptateur se désactive avec un log et le jeu continue.
- `compileOnly` contre le jar (maven Modrinth), jamais embarqué.

**Blocked by:** 10

**Status:** ready-for-agent

- [ ] Le mod démarre sans Xaero
- [ ] Vérification manuelle avec Xaero's Minimap 26.x : création, suppression, bonne dimension, visibilité dans la World Map
- [ ] Les versions de Xaero testées sont notées dans le README
