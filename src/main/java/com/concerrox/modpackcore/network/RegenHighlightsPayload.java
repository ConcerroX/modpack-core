package com.concerrox.modpackcore.network;

import com.concerrox.modpackcore.ModpackCore;
import com.concerrox.modpackcore.client.ClientRegenHighlights;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.ChunkPos;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * Full snapshot of the chunks currently marked for regeneration. Sent from the
 * server to all clients whenever the set changes so the world map can highlight
 * them.
 */
public record RegenHighlightsPayload(List<Entry> entries) implements CustomPacketPayload {
    public static final Type<RegenHighlightsPayload> TYPE =
        new Type<>(ResourceLocation.fromNamespaceAndPath(ModpackCore.MOD_ID, "regen_highlights"));

    public static final StreamCodec<FriendlyByteBuf, RegenHighlightsPayload> STREAM_CODEC = StreamCodec.of(
        (buf, payload) -> {
            buf.writeVarInt(payload.entries.size());
            for (Entry entry : payload.entries) {
                buf.writeResourceLocation(entry.dimension());
                buf.writeLong(entry.pos().toLong());
                buf.writeByte(entry.state());
            }
        },
        buf -> {
            int size = buf.readVarInt();
            List<Entry> entries = new ArrayList<>(size);
            for (int i = 0; i < size; i++) {
                ResourceLocation dimension = buf.readResourceLocation();
                long packedPos = buf.readLong();
                byte state = buf.readByte();
                entries.add(new Entry(dimension, new ChunkPos(packedPos), state));
            }
            return new RegenHighlightsPayload(List.copyOf(entries));
        });

    public static final byte STATE_PENDING = 0;
    public static final byte STATE_ERASED = 1;

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(RegenHighlightsPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> ClientRegenHighlights.replace(payload.entries));
    }

    public record Entry(ResourceLocation dimension, ChunkPos pos, byte state) {
    }
}
