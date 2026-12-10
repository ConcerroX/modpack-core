package com.concerrox.modpackcore;

import com.concerrox.modpackcore.config.ModpackCoreConfig;
import com.mojang.logging.LogUtils;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import org.slf4j.Logger;

/**
 * Main mod entry point. Registers the mod configuration.
 */
@Mod(ModpackCore.MOD_ID)
public final class ModpackCore {
    public static final String MOD_ID = "modpack_core";

    private static final Logger LOGGER = LogUtils.getLogger();

    public ModpackCore(IEventBus modEventBus, ModContainer modContainer) {
        modContainer.registerConfig(ModConfig.Type.COMMON, ModpackCoreConfig.SPEC);
        LOGGER.info("Modpack Core loaded");
    }
}
