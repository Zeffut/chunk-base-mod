# 39: Serveur remis à zéro : repartir sur le nouveau monde

**What to build:**
- Signalé par le joueur (valya.mine.fun, 2026-12-14) : après un reset du serveur, impossible de cracker la nouvelle seed. À la connexion le mod dit bien « Seed status: rejected … It does not match the seed hash sent by the server », mais le Seed Profile garde les ~20 structures relevées dans l'ancien monde (`crack.observations`, et la liste `observed`). Le Crack mélange ancien et nouveau monde → « no world seed fits these structures ».
- Décisions (défauts retenus, à consigner) :
  - Chaque observation du Crack (et chaque Feature observée) retient l'empreinte du monde où elle a été vue : le seed hash envoyé par le serveur à ce moment (s'il est fiable, voir plus bas).
  - À la connexion, si le seed hash du serveur diffère de celui du profil **et** que la seed enregistrée est rejetée pour cette raison, le monde a changé : les observations et Features observées de l'ancien monde sont mises de côté (archivées dans le profil, pas effacées), la seed rejetée aussi ; le Crack repart propre et ne compte que le nouveau monde. Message clair dans le chat et sur l'écran du Crack : « Le monde de ce serveur a changé (reset ?) : les structures relevées avant ont été mises de côté. [Annuler] ».
  - Pins et Waypoints de l'ancien monde : mis de côté avec lui (pas exportés dans le nouveau), récupérables par Annuler.
  - **Serveurs qui falsifient le seed hash** (déjà gérés, voir `CrackSpoofedHashedSeedClientGameTest`) : si le hash n'est pas fiable (change à chaque connexion, ou déjà marqué falsifié), ne jamais rien mettre de côté sur ce seul critère.
  - Le Crack ne mélange jamais des observations d'empreintes différentes ; en cas d'échec « aucune seed », si le profil contient des observations d'au moins deux mondes ou des groupes très éloignés et incohérents, le message propose « Ne garder que les structures de ce monde » / « Tout effacer » (boutons sur l'écran du Crack, pas seulement `/cbm crack reset`).
  - Profils existants sans empreinte : les observations sans empreinte sont traitées comme « monde inconnu » ; au premier reset détecté elles partent avec l'ancien monde.
- Anglais et français ; README ; ADR-0003 (sources de seed et vérification) avec un avenant.

**Blocked by:** —

**Status:** in progress

- [ ] Test : changement de seed hash à la connexion → ancien monde mis de côté, Crack propre, Annuler restaure
- [ ] Test : hash falsifié/instable → rien n'est mis de côté
- [ ] Test : observations de deux mondes → le Crack n'utilise que celles du monde courant ; boutons proposés après un échec
- [ ] Test : ancien profil (format sans empreinte) lu, migré
- [ ] GameTest client : serveur simulé qui change de seed (deux mondes de seeds différentes, même identifiant de serveur) → le Crack trouve la nouvelle seed
