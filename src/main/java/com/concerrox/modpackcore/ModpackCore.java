package com.concerrox.modpackcore;

import com.concerrox.modpackcore.config.ModpackCoreConfig;
import com.concerrox.modpackcore.integration.C2MEChunkSystemIntegration;
import com.concerrox.modpackcore.network.RegenHighlightsPayload;
import com.concerrox.modpackcore.pack.PackRepositorySource;
import com.concerrox.modpackcore.regen.RegenCommand;
import com.concerrox.modpackcore.server.IdleServerStopper;
import com.mojang.logging.LogUtils;
import java.nio.file.Path;
import net.minecraft.server.packs.PackType;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.AddPackFindersEvent;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import org.slf4j.Logger;

/**
 * Main mod entry point. Registers the mod configuration, the pack folders that
 * are loaded automatically and the admin commands.
 */
@Mod(ModpackCore.MOD_ID)
public final class ModpackCore {
    public static final String MOD_ID = "modpack_core";

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String DATA_PACKS_FOLDER = "datapacks";
    private static final String RESOURCE_PACKS_FOLDER = "resourcepacks";
    private static final String DATA_PACK_ORDER_FILE = "datapack_load_order.json";
    private static final String RESOURCE_PACK_ORDER_FILE = "resourcepack_load_order.json";

    public ModpackCore(IEventBus modEventBus, ModContainer modContainer) {
        modContainer.registerConfig(ModConfig.Type.COMMON, ModpackCoreConfig.SPEC);
        modEventBus.addListener(ModpackCore::addPackRepositorySources);
        modEventBus.addListener(ModpackCore::registerPayloadHandlers);
        NeoForge.EVENT_BUS.addListener(ModpackCore::registerCommands);
        NeoForge.EVENT_BUS.addListener(ModpackCore::onServerTick);
        NeoForge.EVENT_BUS.addListener(ModpackCore::onPlayerLoggedIn);
        LOGGER.info("Modpack Core loaded");
    }

    private static void registerPayloadHandlers(RegisterPayloadHandlersEvent event) {
        event.registrar("1").optional().playToClient(
            RegenHighlightsPayload.TYPE, RegenHighlightsPayload.STREAM_CODEC, RegenHighlightsPayload::handle);
    }

    private static void onPlayerLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        C2MEChunkSystemIntegration.syncHighlightsTo(event.getEntity());
    }

    private static void onServerTick(ServerTickEvent.Post event) {
        C2MEChunkSystemIntegration.tick(event.getServer());
        IdleServerStopper.tick(event.getServer());
    }

    private static void addPackRepositorySources(AddPackFindersEvent event) {
        Path base = FMLPaths.CONFIGDIR.get().resolve(MOD_ID);
        switch (event.getPackType()) {
            case SERVER_DATA -> event.addRepositorySource(new PackRepositorySource(
                base.resolve(DATA_PACKS_FOLDER), PackType.SERVER_DATA, base.resolve(DATA_PACK_ORDER_FILE)));
            case CLIENT_RESOURCES -> event.addRepositorySource(new PackRepositorySource(
                base.resolve(RESOURCE_PACKS_FOLDER), PackType.CLIENT_RESOURCES, base.resolve(RESOURCE_PACK_ORDER_FILE)));
        }
    }

    private static void registerCommands(RegisterCommandsEvent event) {
        RegenCommand.register(event.getDispatcher());
    }
}
