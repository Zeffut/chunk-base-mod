# La Seed Map réutilise la génération vanilla côté client

Pour calculer les biomes et les Features, on instancie dans le client les classes de génération du jeu (`RandomState`, `MultiNoiseBiomeSource`, `StructurePlacement` et les règles de viabilité des structures) avec la World Seed, sans générer de chunks. On n'utilise ni cubiomes ni une réimplémentation. Ce choix est exact par construction pour la version jouée, sans code natif ni problème de licence, et il suit automatiquement les mises à jour de Minecraft puisque le jeu n'est plus obfusqué.

Le prix est le CPU : l'échantillonnage se fait en basse résolution (1 échantillon par 4 à 16 blocs selon le zoom), hors du thread de rendu, et le résultat est mis en cache par tuiles. Un prototype mesure ce coût avant tout le reste. S'il est rédhibitoire, l'alternative de repli est le fork xpple/cubiomes via FFM, comme le fait SeedMapper.

La carte suppose la génération vanilla : un serveur à datapacks de worldgen ou à salts modifiés produira une carte fausse, et on le signale plutôt que de le masquer (voir ADR-0003).
