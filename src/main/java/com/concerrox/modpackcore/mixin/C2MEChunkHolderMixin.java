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
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Keeps the C2ME chunk holder usable while its chunk is being regenerated.
 * <p>
 * Dropping the ticket level makes C2ME report the holder's target status instead of its
 * current one, which trips vanilla's {@code ServerChunkCache.chunkAbsent} check. While the
 * chunk is being regenerated this mixin keeps reporting block ticking level and ignores
 * deferred load requests so the state machine can finish the unload without racing.
 */
@Mixin(targets = "com.ishland.c2me.rewrites.chunksystem.common.NewChunkHolderVanillaInterface")
public abstract class C2MEChunkHolderMixin {

    @ModifyReturnValue(method = "getTicketLevel", at = @At("RETURN"))
    private int modpackcore$keepLevelWhileRegenerating(int original) {
        ChunkPos pos = this.modpackcore$pos();
        if (C2MEChunkSystemIntegration.isRegenerating(pos)) {
            return ChunkLevel.byStatus(FullChunkStatus.BLOCK_TICKING);
        }
        return original;
    }

    @Inject(method = "triggerDeferredLoad", at = @At("HEAD"), cancellable = true)
    private void modpackcore$ignoreDeferredLoadWhileRegenerating(CallbackInfo ci) {
        ChunkPos pos = this.modpackcore$pos();
        if (C2MEChunkSystemIntegration.isRegenerating(pos)) {
            ci.cancel();
        }
    }

    private ChunkPos modpackcore$pos() {
        if ((Object) this instanceof ChunkHolder chunkHolder) {
            return chunkHolder.getPos();
        }
        return null;
    }
}
