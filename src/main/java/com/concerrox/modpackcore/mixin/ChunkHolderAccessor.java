package com.concerrox.modpackcore.mixin;

import java.util.concurrent.Executor;
import net.minecraft.server.level.ChunkHolder;
import net.minecraft.server.level.ChunkMap;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/**
 * Accessor for the chunk holder future promotion.
 */
@Mixin(ChunkHolder.class)
public interface ChunkHolderAccessor {

    @Invoker("updateFutures")
    void modpackcore$updateFutures(ChunkMap chunkMap, Executor executor);
}
