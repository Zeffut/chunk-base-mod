package dev.zeffut.chunkbasemod.fabric.compat;

import com.terraformersmc.modmenu.api.ConfigScreenFactory;
import com.terraformersmc.modmenu.api.ModMenuApi;
import dev.zeffut.chunkbasemod.client.map.SeedMapScreen;
import net.minecraft.client.Minecraft;

/**
 * Optional Mod Menu integration (entrypoint {@code modmenu}, loaded only when Mod Menu is installed): its
 * configuration button opens the Seed Map interface on its Settings tab, the same screen as the mod's key. Mod Menu is
 * a {@code compileOnly} dependency, never shipped nor required.
 */
public final class ModMenuIntegration implements ModMenuApi {

    @Override
    public ConfigScreenFactory<?> getModConfigScreenFactory() {
        return parent -> SeedMapScreen.openSettings(Minecraft.getInstance(), parent);
    }
}
