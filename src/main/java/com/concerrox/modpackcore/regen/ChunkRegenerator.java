package com.concerrox.modpackcore.regen;

import com.concerrox.modpackcore.integration.C2MEChunkSystemIntegration;
import com.concerrox.modpackcore.mixin.ChunkHolderAccessor;
import com.concerrox.modpackcore.mixin.ChunkMapAccessor;
import com.concerrox.modpackcore.mixin.GenerationChunkHolderAccessor;
import com.concerrox.modpackcore.mixin.LightEngineAccessor;
import com.concerrox.modpackcore.mixin.ServerChunkCacheAccessor;
import com.mojang.logging.LogUtils;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ChunkHolder;
import net.minecraft.server.level.ChunkLevel;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.FullChunkStatus;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ThreadedLevelLightEngine;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.village.poi.PoiManager;
import net.minecraft.world.entity.ai.village.poi.PoiRecord;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;
import org.slf4j.Logger;

/**
 * Regenerates a single chunk the same way vanilla would generate it for the
 * first time: drop the loaded chunk and its saved data, then schedule it again
 * so the normal generation pipeline rebuilds terrain, biomes, block entities
 * and lighting.
 */
public final class ChunkRegenerator {
    private static final Logger LOGGER = LogUtils.getLogger();

    /**
     * Region ticket radius used while a chunk is being regenerated. Region tickets resolve to
     * {@code ChunkLevel.byStatus(FULL) - radius}, so radius 1 yields BLOCK_TICKING, which is
     * required for the regenerated chunk to be sent to tracking clients.
     */
    private static final int REGEN_TICKET_RADIUS = 1;

    private ChunkRegenerator() {
    }

    public static CompletableFuture<Boolean> regenerate(ServerLevel level, ChunkPos pos) {
        ServerChunkCache source = level.getChunkSource();
        ChunkMap chunkMap = source.chunkMap;

        // With C2ME the vanilla chunk maps are only a throttled compatibility layer, so the
        // chunk cannot be dropped on demand. It is marked instead, and its saved data is
        // erased once C2ME naturally unloads it.
        if (C2MEChunkSystemIntegration.isActive(chunkMap)) {
            return C2MEChunkSystemIntegration.markForRegeneration(level, pos);
        }

        ChunkMapAccessor access = (ChunkMapAccessor) chunkMap;
        long key = pos.toLong();

        // Let pending saves finish so they cannot write the old chunk back after it is erased.
        chunkMap.flushWorker();

        // The ticket has to be installed before the chunk map is touched. Without it the next
        // ticket pass recomputes the level from zero and demotes the holder created below.
        // Radius 1 maps to BLOCK_TICKING, which is also what makes the server send the chunk to
        // clients once it has been generated again.
        source.addRegionTicket(TicketType.UNKNOWN, pos, REGEN_TICKET_RADIUS, pos);

        discardEntities(level, pos);

        LevelChunk loaded = source.getChunk(pos.x, pos.z, false);
        if (loaded != null) {
            loaded.setLoaded(false);
            level.unload(loaded);
            ThreadedLevelLightEngine light = (ThreadedLevelLightEngine) level.getLightEngine();
            ((LightEngineAccessor) light).modpackcore$updateChunkStatus(pos);
            light.tryScheduleUpdate();
        }

        access.modpackcore$pendingUnloads().remove(key);
        access.modpackcore$updatingChunkMap().remove(key);
        access.modpackcore$visibleChunkMap().remove(key);
        access.modpackcore$chunkTypeCache().remove(key);
        ((ServerChunkCacheAccessor) source).modpackcore$clearCache();

        // Point of interest data lives in its own storage, so it survives erasing the chunk data.
        clearPoi(source, pos);

        chunkMap.write(pos, null).join();
        chunkMap.flushWorker();

        ChunkHolder holder = access.modpackcore$updateChunkScheduling(
            key, ChunkLevel.byStatus(FullChunkStatus.BLOCK_TICKING), null, ChunkLevel.MAX_LEVEL);
        access.modpackcore$promoteChunkMap();
        if (holder == null) {
            source.removeRegionTicket(TicketType.UNKNOWN, pos, REGEN_TICKET_RADIUS, pos);
            LOGGER.error("Unable to schedule regeneration for chunk {}", pos);
            return CompletableFuture.completedFuture(false);
        }

        ((GenerationChunkHolderAccessor) holder).modpackcore$updateHighestAllowedStatus(chunkMap);
        ((ChunkHolderAccessor) holder).modpackcore$updateFutures(chunkMap, level.getServer());
        chunkMap.runGenerationTasks();

        return holder.getTickingChunkFuture().thenApplyAsync(result -> {
            source.removeRegionTicket(TicketType.UNKNOWN, pos, REGEN_TICKET_RADIUS, pos);
            if (!result.isSuccess()) {
                LOGGER.error("Worldgen failed for chunk {}: {}", pos, result.getError());
            } else {
                logTracking(level, pos);
            }
            return result.isSuccess();
        }, level.getServer());
    }

    private static void logTracking(ServerLevel level, ChunkPos pos) {
        for (ServerPlayer player : level.players()) {
            boolean tracked = player.getChunkTrackingView().contains(pos);
            LOGGER.info("Regenerated {} - player {} tracking view contains chunk: {}",
                pos, player.getGameProfile().getName(), tracked);
        }
    }

    private static void discardEntities(ServerLevel level, ChunkPos pos) {
        int minX = pos.getMinBlockX();
        int minZ = pos.getMinBlockZ();
        AABB bounds = new AABB(
            minX, level.getMinBuildHeight(), minZ,
            minX + 16, level.getMaxBuildHeight(), minZ + 16);
        for (Entity entity : level.getEntitiesOfClass(Entity.class, bounds, entity -> !(entity instanceof Player))) {
            entity.discard();
        }
    }

    private static void clearPoi(ServerChunkCache source, ChunkPos pos) {
        PoiManager poi = source.getPoiManager();
        List<BlockPos> stale = poi.getInChunk(type -> true, pos, PoiManager.Occupancy.ANY)
            .map(PoiRecord::getPos)
            .toList();
        stale.forEach(poi::remove);
    }
}
