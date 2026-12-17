package com.concerrox.modpackcore.mixin;

import com.concerrox.modpackcore.integration.C2MEChunkSystemIntegration;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.server.level.ChunkHolder;
import net.minecraft.server.level.ChunkLevel;
import net.minecraft.server.level.FullChunkStatus;
import net.minecraft.world.level.ChunkPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Keeps vanilla's {@code ServerChunkCache.chunkAbsent} check satisfied while a chunk is being
 * regenerated.
 * <p>
 * C2ME redirects the {@code ChunkHolder.getTicketLevel()} call inside {@code chunkAbsent} to
 * {@code TheChunkSystem.vanillaIf$getManagedLevel}. While the chunk's ticket level is dropped
 * for the unload that value would report the chunk as absent. Report block ticking level
 * instead until the rebuild is scheduled. Ticket level updates from the distance manager are
 * also ignored during the window so it cannot pull the chunk back up mid-unload.
 */
@Mixin(targets = "com.ishland.c2me.rewrites.chunksystem.common.TheChunkSystem")
public abstract class C2MEChunkSystemMixin {

    @ModifyReturnValue(method = "vanillaIf$getManagedLevel", at = @At("RETURN"))
    private int modpackcore$keepManagedLevelWhileRegenerating(int original, long pos) {
        if (C2MEChunkSystemIntegration.isRegenerating(new ChunkPos(pos))) {
            return ChunkLevel.byStatus(FullChunkStatus.BLOCK_TICKING);
        }
        return original;
    }

    @Inject(method = "vanillaIf$setLevel", at = @At("HEAD"), cancellable = true)
    private void modpackcore$ignoreSetLevelWhileRegenerating(long pos, int level,
                                                            CallbackInfoReturnable<ChunkHolder> cir) {
        if (C2MEChunkSystemIntegration.isRegenerating(new ChunkPos(pos))
            && !C2MEChunkSystemIntegration.isSetLevelAllowed()) {
            cir.setReturnValue(null);
        }
    }
}
