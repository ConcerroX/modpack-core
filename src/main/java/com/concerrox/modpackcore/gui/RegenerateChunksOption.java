package com.concerrox.modpackcore.gui;

import com.concerrox.modpackcore.ModpackCore;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import xaero.map.gui.IRightClickableElement;
import xaero.map.gui.dropdown.rightclick.RightClickOption;

/**
 * Adds a "Regenerate Chunks" entry to the world map context menu that acts on
 * the tiles currently selected on the map.
 */
public final class RegenerateChunksOption extends RightClickOption {
    private static final String TRANSLATION_KEY = "modpack_core.gui.regenerate_chunks";

    private final ResourceKey<Level> dimension;
    private final int minX;
    private final int minZ;
    private final int maxX;
    private final int maxZ;

    public RegenerateChunksOption(IRightClickableElement target, int index, ResourceKey<Level> dimension,
                                  int minX, int minZ, int maxX, int maxZ) {
        super(TRANSLATION_KEY, index, target);
        this.dimension = dimension;
        this.minX = minX;
        this.minZ = minZ;
        this.maxX = maxX;
        this.maxZ = maxZ;
        setNameFormatArgs(maxX - minX + 1, maxZ - minZ + 1);
    }

    public static boolean canUse(Minecraft minecraft) {
        return minecraft.player != null && minecraft.player.hasPermissions(2);
    }

    @Override
    public void onAction(Screen screen) {
        Minecraft minecraft = Minecraft.getInstance();
        if (!canUse(minecraft)) {
            return;
        }
        String command = "execute in " + this.dimension.location()
            + " run " + ModpackCore.MOD_ID + " regen area "
            + this.minX + " " + this.minZ + " " + this.maxX + " " + this.maxZ;
        minecraft.player.connection.sendCommand(command);
    }
}
