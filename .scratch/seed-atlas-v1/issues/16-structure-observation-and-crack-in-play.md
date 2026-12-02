# 16: Relevé des structures en jeu et Crack de bout en bout

**What to build:**
- Sur un serveur, le joueur explore normalement. Seed Atlas reconnaît dans les chunks reçus les desert pyramids, jungle pyramids, swamp huts, igloos et shipwrecks (finders portés de SeedcrackerX, hook sur la réception des chunks), et les enregistre comme Observations du Seed Profile.
- Les Observations sont persistées, si bien qu'un Crack peut s'étaler sur plusieurs sessions.
- La progression est visible :
  - dans le panneau de statut de la Seed Map : structures relevées, bits, prochaine chose à chercher ;
  - par un message de chat aux étapes clés.
- Une fois la seed trouvée et vérifiée, la Seed Map s'ouvre sur la carte.
- Commandes `/seedatlas crack status|pause|resume|reset`, et une option pour désactiver le Crack.

**Blocked by:** 15

**Status:** ready-for-agent

- [ ] GameTest client sur serveur dédié : un monde à seed connue, le client parcourt (téléportations) des zones contenant les structures nécessaires ; la seed est retrouvée, vérifiée et passe `Confirmed`
- [ ] Les Observations survivent à une reconnexion et le Crack reprend
- [ ] Les finders ne s'exécutent pas sur le thread de rendu
- [ ] Vérification manuelle sur un vrai serveur ou un serveur local en survie
