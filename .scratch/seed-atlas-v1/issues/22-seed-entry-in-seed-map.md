# 22: Saisir la World Seed dans la Seed Map

**What to build:**
- Story 3 de la spec : « taper une seed connue avec une commande **ou dans l'écran de la carte** ». Seule la commande `/seedatlas seed <seed>` existe ; la Seed Map n'a aucune saisie.
- Une saisie sobre de la World Seed dans la Seed Map :
  - sur l'écran « seed inconnue » (et « seed rejetée ») de l'onglet Carte, là où le joueur en a le plus besoin : un champ, un bouton « Utiliser », Entrée valide ;
  - quand une seed est déjà connue : section « Seed du monde » de l'onglet Réglages, avec l'état actuel, un champ et « Changer », et un bouton « Oublier » qui fait comme `/seedatlas seed forget`.
- Même lecture que la commande, partagée dans `common` : un nombre tel quel (négatif compris), tout autre texte haché comme l'écran de création de monde (`WorldOptions.parseSeed`, `String.hashCode`), espaces autour ignorés ; une saisie vide ne change rien et le dit.
- Même chemin que la commande : la seed passe par Seed Resolution comme Seed Source MANUAL (vérifiée, enregistrée selon les règles d'ADR-0003 et du ticket 20), jamais écrite directement dans un Seed Profile. Mêmes messages que la commande.
- Accessible au clavier (Tab, Entrée). En solo la seed est lue dans le monde : pas de saisie (décision à documenter). Langues en_us et fr_fr.

**Blocked by:** none

**Status:** ready-for-agent

- [ ] Test : lecture partagée par la façade Seed Resolution (nombre, négatif, texte, trop grand pour un long, espaces, vide)
- [ ] La commande utilise la même lecture et les mêmes messages
- [ ] GameTest client : serveur multijoueur sans seed, seed tapée et validée dans la carte (clics et frappes réels), elle devient Candidate/Confirmed selon la vérification et la carte se dessine
- [ ] GameTest client : changer la seed et l'oublier depuis l'onglet Réglages ; saisie vide refusée avec un message
- [ ] `./gradlew build`, `./gradlew :fabric:runClientGameTest` et `./gradlew :fabric:runXaeroClientGameTest` verts
- [ ] Vérification manuelle
