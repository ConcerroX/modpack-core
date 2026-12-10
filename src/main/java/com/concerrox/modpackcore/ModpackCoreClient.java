package com.concerrox.modpackcore;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.gui.ConfigurationScreen;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;

/**
 * Client-only mod entry point. Registers the built-in configuration screen.
 */
@Mod(value = ModpackCore.MOD_ID, dist = Dist.CLIENT)
public final class ModpackCoreClient {
    public ModpackCoreClient(ModContainer modContainer) {
        modContainer.registerExtensionPoint(
            IConfigScreenFactory.class,
            (container, parent) -> new ConfigurationScreen(container, parent)
        );
    }
}
