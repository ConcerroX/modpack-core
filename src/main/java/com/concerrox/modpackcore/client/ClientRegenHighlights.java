package com.concerrox.modpackcore.client;

import com.concerrox.modpackcore.network.RegenHighlightsPayload;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import xaero.map.MapProcessor;
import xaero.map.WorldMapSession;
import xaero.map.highlight.DimensionHighlighterHandler;
import xaero.map.world.MapDimension;

/**
 * Client-side mirror of the chunks marked for regeneration. Filled by the
 * network snapshot and read by the Xaero's World Map highlighter.
 */
public final class ClientRegenHighlights {
    private static final Map<ResourceLocation, Map<Long, Byte>> HIGHLIGHTS = new HashMap<>();
    private static volatile int version;

    private ClientRegenHighlights() {
    }

    public static void replace(List<RegenHighlightsPayload.Entry> entries) {
        HIGHLIGHTS.clear();
        for (RegenHighlightsPayload.Entry entry : entries) {
            HIGHLIGHTS.computeIfAbsent(entry.dimension(), key -> new HashMap<>())
                .put(entry.pos().toLong(), entry.state());
        }
        version++;
        invalidateXaeroRegions(entries);
    }

    /**
     * Tells Xaero's World Map that the highlight hashes of the affected regions changed so
     * it repaints them, mirroring what the claim integration does when claims change.
     */
    private static void invalidateXaeroRegions(List<RegenHighlightsPayload.Entry> entries) {
        if (entries.isEmpty()) {
            return;
        }
        WorldMapSession session = WorldMapSession.getCurrentSession();
        if (session == null) {
            return;
        }
        MapProcessor processor = session.getMapProcessor();
        if (processor == null) {
            return;
        }
        for (RegenHighlightsPayload.Entry entry : entries) {
            ResourceKey<Level> dimensionKey = ResourceKey.create(Registries.DIMENSION, entry.dimension());
            MapDimension dimension = processor.getMapWorld().getDimension(dimensionKey);
            if (dimension == null) {
                continue;
            }
            DimensionHighlighterHandler handler = dimension.getHighlightHandler();
            int regionX = entry.pos().x >> 5;
            int regionZ = entry.pos().z >> 5;
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    handler.clearCachedHash(regionX + dx, regionZ + dz);
                }
            }
        }
    }

    /**
     * Returns the highlight state of the chunk, or {@code null} when it is not highlighted.
     */
    public static Byte state(ResourceLocation dimension, int chunkX, int chunkZ) {
        Map<Long, Byte> chunks = HIGHLIGHTS.get(dimension);
        if (chunks == null) {
            return null;
        }
        return chunks.get(new ChunkPos(chunkX, chunkZ).toLong());
    }

    public static int version() {
        return version;
    }
}
