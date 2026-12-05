package dev.zeffut.chunkbasemod.fabric.gametest;

import dev.zeffut.chunkbasemod.world.VanillaWorldgen;
import java.util.Set;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;

/**
 * The Seed Map's worldgen reads only the vanilla data pack (ADR-0002), even with mods that ship data (here Fabric API
 * and the GameTest mods; in the owner's instance, Essential): their packs, which Fabric adds to every pack repository
 * and keeps always on, must not reach the registries nor the structure templates (ticket 25). A template that the
 * vanilla data pack itself lacks (an ancient city wall vanilla's own pool names) is simply empty, as in the game.
 */
public class VanillaDataPackGameTest {

    @GameTest
    public void onlyTheVanillaDataPackIsRead(GameTestHelper helper) {
        Set<String> namespaces = VanillaWorldgen.dataNamespaces();
        helper.assertTrue(namespaces.equals(Set.of("minecraft")), "data namespaces read: " + namespaces);
        Identifier missing = Identifier.withDefaultNamespace("ancient_city/walls/intact_horizontal_wall_stairs_5");
        // Absent, or the empty template a structure generation already created for it (getOrCreate caches it): the
        // test order decides which, both are vanilla's behaviour.
        helper.assertTrue(VanillaWorldgen.templates().get(missing).map(template -> template.getSize().getX() == 0).orElse(true),
            "a template vanilla lacks is missing or empty");
        helper.assertTrue(VanillaWorldgen.templates().getOrCreate(missing).getSize().getX() == 0, "and empty when asked for");
        helper.assertTrue(VanillaWorldgen.templates().get(Identifier.withDefaultNamespace("ancient_city/walls/intact_horizontal_wall_stairs_1"))
            .isPresent(), "vanilla templates are read");
        helper.succeed();
    }
}
