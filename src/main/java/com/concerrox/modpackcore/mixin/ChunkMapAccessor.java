package com.concerrox.modpackcore.mixin;

import it.unimi.dsi.fastutil.longs.Long2ByteMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectLinkedOpenHashMap;
import javax.annotation.Nullable;
import net.minecraft.server.level.ChunkHolder;
import net.minecraft.server.level.ChunkMap;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

/**
 * Accessors used to drop a chunk from the server chunk map and schedule it again.
 */
@Mixin(ChunkMap.class)
public interface ChunkMapAccessor {

    @Accessor("updatingChunkMap")
    Long2ObjectLinkedOpenHashMap<ChunkHolder> modpackcore$updatingChunkMap();

    @Accessor("visibleChunkMap")
    Long2ObjectLinkedOpenHashMap<ChunkHolder> modpackcore$visibleChunkMap();

    @Accessor("pendingUnloads")
    Long2ObjectLinkedOpenHashMap<ChunkHolder> modpackcore$pendingUnloads();

    @Accessor("chunkTypeCache")
    Long2ByteMap modpackcore$chunkTypeCache();

    @Invoker("updateChunkScheduling")
    ChunkHolder modpackcore$updateChunkScheduling(long chunkPos, int ticketLevel, @Nullable ChunkHolder holder, int oldLevel);

    @Invoker("promoteChunkMap")
    boolean modpackcore$promoteChunkMap();
}
