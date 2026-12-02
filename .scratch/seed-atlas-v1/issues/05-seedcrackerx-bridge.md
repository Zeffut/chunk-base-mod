# 05: Pont SeedcrackerX

**What to build:**
- Si SeedcrackerX est installé, la seed qu'il cracke est poussée automatiquement dans Seed Resolution comme Seed Source « mod tiers », puis vérifiée.
- Le joueur reçoit un message en chat, et la Seed Map devient disponible sans autre action.
- Sans SeedcrackerX, rien ne change.
- Implémentation : entrypoint `seedcrackerx` / `SeedCrackerAPI.pushWorldSeed`, dépendance optionnelle (`suggests`), `compileOnly` sur `seedcrackerx-api`. Ne pas activer l'upload communautaire de SeedcrackerX.

**Blocked by:** 04

**Status:** wontfix

- [ ] Le mod démarre sans SeedcrackerX
- [ ] Avec SeedcrackerX, une seed poussée aboutit à `Confirmed` si la Hashed Seed correspond (test unitaire du port, plus vérification manuelle)

## Comments

2026-12-02 : abandonné. L'utilisateur veut un Crack intégré reprenant la logique de SeedcrackerX, plutôt qu'un pont vers le mod installé à côté (ADR-0003, ADR-0006). Remplacé par les tickets 15 à 19.
