package com.concerrox.modpackcore.mixin;

import com.concerrox.modpackcore.gui.RegenerateChunksOption;
import java.util.ArrayList;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import xaero.map.gui.IRightClickableElement;
import xaero.map.gui.MapTileSelection;
import xaero.map.gui.dropdown.rightclick.RightClickOption;

/**
 * Appends the "Regenerate Chunks" entry to the context menu of the world map.
 * The entry acts on the tiles selected on the map, falling back to the clicked
 * tile when there is no selection. The target is addressed by name so this class
 * still loads when Xaero's World Map is not installed; the mixin plugin skips it
 * in that case.
 */
@Mixin(targets = "xaero.map.gui.GuiMap")
public abstract class GuiMapMixin {

    @Shadow
    private int rightClickX;

    @Shadow
    private int rightClickZ;

    @Shadow
    private ResourceKey<Level> rightClickDim;

    @Shadow
    private MapTileSelection mapTileSelection;

    @Inject(method = "getRightClickOptions", at = @At("RETURN"))
    private void modpackcore$addRegenerateChunks(CallbackInfoReturnable<ArrayList<RightClickOption>> cir) {
        if (this.rightClickDim == null) {
            return;
        }

        int minX;
        int minZ;
        int maxX;
        int maxZ;
        MapTileSelection selection = this.mapTileSelection;
        if (selection != null) {
            minX = selection.getLeft();
            maxX = selection.getRight();
            minZ = selection.getTop();
            maxZ = selection.getBottom();
        } else {
            minX = maxX = this.rightClickX >> 4;
            minZ = maxZ = this.rightClickZ >> 4;
        }

        ArrayList<RightClickOption> options = cir.getReturnValue();
        RegenerateChunksOption option = new RegenerateChunksOption(
            (IRightClickableElement) this, options.size(), this.rightClickDim, minX, minZ, maxX, maxZ);
        option.setActive(RegenerateChunksOption.canUse(Minecraft.getInstance()));
        options.add(option);
    }
}
