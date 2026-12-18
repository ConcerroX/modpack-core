package com.concerrox.modpackcore.client;

import com.concerrox.modpackcore.network.RegenHighlightsPayload;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import xaero.map.highlight.ChunkHighlighter;

/**
 * Xaero's World Map highlighter that colors the chunks currently marked for regeneration.
 * Pending chunks are highlighted in orange, chunks whose saved data was already erased in
 * green.
 */
public final class ModpackCoreHighlighter extends ChunkHighlighter {
    // Xaero's highlight colors are packed as 0xAABBGGRR in an unusual order:
    // (blue << 24) | (green << 16) | (red << 8) | alpha.
    private static final int PENDING_FILL = pack(0xFF, 0xAA, 0x00, 0x50);
    private static final int PENDING_BORDER = pack(0xFF, 0xAA, 0x00, 0xC0);
    private static final int ERASED_FILL = pack(0x55, 0xFF, 0x55, 0x50);
    private static final int ERASED_BORDER = pack(0x55, 0xFF, 0x55, 0xC0);

    private static int pack(int red, int green, int blue, int alpha) {
        return (blue << 24) | (green << 16) | (red << 8) | alpha;
    }

    public ModpackCoreHighlighter() {
        super(true);
    }

    @Override
    protected int[] getColors(ResourceKey<Level> dimension, int chunkX, int chunkZ) {
        Byte state = ClientRegenHighlights.state(dimension.location(), chunkX, chunkZ);
        if (state == null) {
            return null;
        }
        int color = color(state);
        return new int[] {color, color, color, color, color};
    }

    @Override
    public int[] getChunkHighlitColor(ResourceKey<Level> dimension, int chunkX, int chunkZ) {
        Byte state = ClientRegenHighlights.state(dimension.location(), chunkX, chunkZ);
        if (state == null) {
            return null;
        }
        int fill = color(state);
        int border = borderColor(state);
        boolean west = isHighlit(dimension, chunkX - 1, chunkZ);
        boolean east = isHighlit(dimension, chunkX + 1, chunkZ);
        boolean north = isHighlit(dimension, chunkX, chunkZ - 1);
        boolean south = isHighlit(dimension, chunkX, chunkZ + 1);
        for (int y = 0; y < 16; y++) {
            for (int x = 0; x < 16; x++) {
                boolean edge = (!west && x == 0) || (!east && x == 15)
                    || (!north && y == 0) || (!south && y == 15);
                setResult(x, y, edge ? border : fill);
            }
        }
        return resultStore;
    }

    private static boolean isHighlit(ResourceKey<Level> dimension, int chunkX, int chunkZ) {
        return ClientRegenHighlights.state(dimension.location(), chunkX, chunkZ) != null;
    }

    @Override
    public boolean chunkIsHighlit(ResourceKey<Level> dimension, int chunkX, int chunkZ) {
        return isHighlit(dimension, chunkX, chunkZ);
    }

    @Override
    public boolean regionHasHighlights(ResourceKey<Level> dimension, int regionX, int regionZ) {
        // A region side is 32 chunks (8 tile chunks of 4x4).
        for (int dx = 0; dx < 32; dx++) {
            for (int dz = 0; dz < 32; dz++) {
                if (ClientRegenHighlights.state(dimension.location(), regionX * 32 + dx, regionZ * 32 + dz) != null) {
                    return true;
                }
            }
        }
        return false;
    }

    @Override
    public int calculateRegionHash(ResourceKey<Level> dimension, int regionX, int regionZ) {
        int hash = ClientRegenHighlights.version();
        for (int dx = 0; dx < 32; dx++) {
            for (int dz = 0; dz < 32; dz++) {
                Byte state = ClientRegenHighlights.state(dimension.location(), regionX * 32 + dx, regionZ * 32 + dz);
                if (state != null) {
                    hash = 31 * hash + (dx * 32 + dz) * 31 + state;
                }
            }
        }
        return hash;
    }

    @Override
    public Component getChunkHighlightSubtleTooltip(ResourceKey<Level> dimension, int chunkX, int chunkZ) {
        return tooltip(dimension, chunkX, chunkZ);
    }

    @Override
    public Component getChunkHighlightBluntTooltip(ResourceKey<Level> dimension, int chunkX, int chunkZ) {
        return tooltip(dimension, chunkX, chunkZ);
    }

    @Override
    public void addMinimapBlockHighlightTooltips(List<Component> tooltips, ResourceKey<Level> dimension,
                                                 int blockX, int blockZ, int scale) {
    }

    private static Component tooltip(ResourceKey<Level> dimension, int chunkX, int chunkZ) {
        Byte state = ClientRegenHighlights.state(dimension.location(), chunkX, chunkZ);
        if (state == null) {
            return null;
        }
        return state == RegenHighlightsPayload.STATE_ERASED
            ? Component.translatable("modpack_core.highlight.erased").withStyle(ChatFormatting.GREEN)
            : Component.translatable("modpack_core.highlight.pending").withStyle(ChatFormatting.GOLD);
    }

    private static int color(byte state) {
        return state == RegenHighlightsPayload.STATE_ERASED ? ERASED_FILL : PENDING_FILL;
    }

    private static int borderColor(byte state) {
        return state == RegenHighlightsPayload.STATE_ERASED ? ERASED_BORDER : PENDING_BORDER;
    }
}
