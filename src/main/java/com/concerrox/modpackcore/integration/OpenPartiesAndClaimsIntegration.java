package com.concerrox.modpackcore.integration;

import com.mojang.logging.LogUtils;
import java.lang.reflect.Method;
import java.util.UUID;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.ChunkPos;
import org.slf4j.Logger;

/**
 * Reflective bridge to Open Parties and Claims. The mod is optional, so every
 * call is guarded and any failure is treated as "no claim" rather than breaking
 * chunk regeneration.
 */
public final class OpenPartiesAndClaimsIntegration {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String API_CLASS = "xaero.pac.common.server.api.OpenPACServerAPI";

    private static Class<?> apiClass;
    private static Method getApiMethod;
    private static Method getClaimsManagerMethod;
    private static Method getClaimMethod;
    private static Method getPlayerIdMethod;
    private static boolean unavailable;

    private OpenPartiesAndClaimsIntegration() {
    }

    /**
     * Returns the UUID of the player that owns the claim covering the chunk, or
     * {@code null} when the chunk is unclaimed or Open Parties and Claims is not
     * available.
     */
    public static UUID getClaimOwner(MinecraftServer server, ResourceLocation dimension, ChunkPos pos) {
        if (!ensureInitialized()) {
            return null;
        }
        try {
            Object api = getApiMethod.invoke(null, server);
            Object claimsManager = getClaimsManagerMethod.invoke(api);
            Object claim = getClaimMethod.invoke(claimsManager, dimension, pos);
            if (claim == null) {
                return null;
            }
            return (UUID) getPlayerIdMethod.invoke(claim);
        } catch (ReflectiveOperationException | RuntimeException e) {
            LOGGER.warn("Unable to read the claim owner of chunk {} in {}", pos, dimension, e);
            return null;
        }
    }

    private static boolean ensureInitialized() {
        if (unavailable) {
            return false;
        }
        if (getClaimMethod != null) {
            return true;
        }
        try {
            apiClass = Class.forName(API_CLASS);
            getApiMethod = apiClass.getMethod("get", MinecraftServer.class);
            getClaimsManagerMethod = apiClass.getMethod("getServerClaimsManager");
            Class<?> claimsManagerClass = Class.forName("xaero.pac.common.server.claims.api.IServerClaimsManagerAPI");
            getClaimMethod = claimsManagerClass.getMethod("get", ResourceLocation.class, ChunkPos.class);
            Class<?> claimClass = Class.forName("xaero.pac.common.claims.player.api.IPlayerChunkClaimAPI");
            getPlayerIdMethod = claimClass.getMethod("getPlayerId");
            return true;
        } catch (ClassNotFoundException | NoSuchMethodException e) {
            LOGGER.debug("Open Parties and Claims is not available, claim checks are disabled");
            unavailable = true;
            return false;
        }
    }
}