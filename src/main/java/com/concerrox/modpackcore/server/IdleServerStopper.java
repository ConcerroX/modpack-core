package com.concerrox.modpackcore.server;

import com.concerrox.modpackcore.config.ModpackCoreConfig;
import com.mojang.logging.LogUtils;
import net.minecraft.server.MinecraftServer;
import org.slf4j.Logger;

/**
 * Stops a dedicated server once no players have been online for the configured time.
 */
public final class IdleServerStopper {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static MinecraftServer trackedServer;
    private static long idleTicks;

    private IdleServerStopper() {
    }

    public static void tick(MinecraftServer server) {
        if (!server.isDedicatedServer() || !ModpackCoreConfig.AUTO_STOP_ENABLED.get()) {
            return;
        }
        if (trackedServer != server) {
            trackedServer = server;
            idleTicks = 0;
        }
        if (server.getPlayerList().getPlayerCount() > 0) {
            idleTicks = 0;
            return;
        }
        idleTicks++;
        if (idleTicks >= (long) ModpackCoreConfig.AUTO_STOP_IDLE_SECONDS.get() * 20L) {
            LOGGER.info("No players online for {} second(s), stopping the server",
                ModpackCoreConfig.AUTO_STOP_IDLE_SECONDS.get());
            server.halt(false);
        }
    }
}
