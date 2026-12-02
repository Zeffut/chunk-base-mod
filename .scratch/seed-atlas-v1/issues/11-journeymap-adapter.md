# 11: Adaptateur JourneyMap

**What to build:**
- Si JourneyMap est installé, chaque Pin crée un waypoint JourneyMap dans un groupe « Seed Atlas » via l'API officielle v2 (`@JourneyMapPlugin`, `WaypointFactory`, `IClientAPI`).
- Supprimer le Pin supprime le waypoint.
- Dépendance `compileOnly` sur `info.journeymap:journeymap-api-*:26.3-2.0.0` (maven.blamejared.com), déclarée optionnelle.

**Blocked by:** 10

**Status:** ready-for-agent

- [ ] Le mod démarre sans JourneyMap
- [ ] Vérification manuelle avec JourneyMap : création, suppression, bonne dimension
