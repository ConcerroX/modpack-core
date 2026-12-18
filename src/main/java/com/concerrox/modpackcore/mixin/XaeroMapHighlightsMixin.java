package com.concerrox.modpackcore.mixin;

import com.concerrox.modpackcore.client.ModpackCoreHighlighter;
import com.llamalad7.mixinextras.sugar.Local;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import xaero.map.highlight.HighlighterRegistry;

/**
 * Registers the regeneration highlighter into Xaero's World Map right before the
 * highlighter list is finalized.
 */
@Mixin(targets = "xaero.map.WorldMapSession")
public abstract class XaeroMapHighlightsMixin {

    @Inject(method = "init",
        at = @At(value = "INVOKE",
            target = "Lxaero/map/highlight/HighlighterRegistry;end()V",
            shift = At.Shift.BEFORE))
    private void modpackcore$registerRegenHighlighter(CallbackInfo ci,
                                                    @Local HighlighterRegistry registry) {
        registry.register(new ModpackCoreHighlighter());
        System.out.println("[modpack_core] registered Xaero world map regeneration highlighter");
    }
}
