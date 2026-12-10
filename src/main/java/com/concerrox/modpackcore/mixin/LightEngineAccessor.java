package com.concerrox.modpackcore.mixin;

import net.minecraft.server.level.ThreadedLevelLightEngine;
import net.minecraft.world.level.ChunkPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/**
 * Accessor for discarding the light data of a chunk that is being regenerated.
 */
@Mixin(ThreadedLevelLightEngine.class)
public interface LightEngineAccessor {

    @Invoker("updateChunkStatus")
    void modpackcore$updateChunkStatus(ChunkPos pos);
}
