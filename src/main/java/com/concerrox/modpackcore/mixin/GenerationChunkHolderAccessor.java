package com.concerrox.modpackcore.mixin;

import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.GenerationChunkHolder;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/**
 * Accessor for the allowed generation status of a chunk holder.
 */
@Mixin(GenerationChunkHolder.class)
public interface GenerationChunkHolderAccessor {

    @Invoker("updateHighestAllowedStatus")
    void modpackcore$updateHighestAllowedStatus(ChunkMap chunkMap);
}
