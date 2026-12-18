package com.concerrox.modpackcore.integration;

import com.concerrox.modpackcore.mixin.ServerChunkCacheAccessor;
import com.concerrox.modpackcore.network.RegenHighlightsPayload;
import com.mojang.logging.LogUtils;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.village.poi.PoiManager;
import net.minecraft.world.entity.ai.village.poi.PoiRecord;
import net.minecraft.world.level.ChunkPos;
import net.neoforged.neoforge.network.PacketDistributor;
import org.slf4j.Logger;

/**
 * Reflective bridge to C2ME's chunk system rewrite.
 * <p>
 * C2ME replaces the vanilla chunk system with its own FlowSched-based scheduler and makes the
 * vanilla chunk maps a throttled compatibility layer. A loaded chunk is pinned by the ticket
 * graph and inter-chunk dependency tickets, so it cannot be dropped back to an unloaded state
 * on demand. Regeneration is therefore deferred to the next natural unload: the chunk is
 * marked, and once C2ME unloads it on its own (releasing all of its bookkeeping), its saved
 * data is erased so the next load generates it from scratch.
 */
public final class C2MEChunkSystemIntegration {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String CHUNK_SYSTEM_ACCESS_CLASS =
        "com.ishland.c2me.rewrites.chunksystem.common.ducks.IChunkSystemAccess";
    private static final List<Pending> PENDING = new ArrayList<>();
    private static final List<Pending> WAITING_RELOAD = new ArrayList<>();

    private static Class<?> chunkSystemAccessClass;
    private static Method getChunkSystemMethod;
    private static Method getHolderMethod;
    private static Method getStatusMethod;
    private static Method getTargetStatusMethod;
    private static Method getFlagsMethod;
    private static Field ticketsField;
    private static Method getTicketsForStatusMethod;
    private static Class<?> itemStatusClass;
    private static Object[] allStatuses;
    private static Method ordinalMethod;
    private static int blockTickingOrdinal;
    private static boolean unavailable;
    private static int debugTicks;

    private C2MEChunkSystemIntegration() {
    }

    /**
     * Returns whether C2ME currently manages the chunk system of the given chunk map.
     */
    public static boolean isActive(ChunkMap chunkMap) {
        return ensureInitialized() && getChunkSystem(chunkMap) != null;
    }

    /**
     * Marks a chunk for regeneration: its saved data is erased once C2ME naturally unloads
     * it, so the next load generates it from scratch. If the chunk is not loaded right now
     * the saved data is erased immediately.
     */
    public static CompletableFuture<Boolean> markForRegeneration(ServerLevel level, ChunkPos pos) {
        if (!ensureInitialized()) {
            return CompletableFuture.completedFuture(false);
        }
        ChunkMap chunkMap = level.getChunkSource().chunkMap;
        Object chunkSystem = getChunkSystem(chunkMap);
        if (chunkSystem == null) {
            return CompletableFuture.completedFuture(false);
        }
        Pending pending = new Pending(level, chunkMap, chunkSystem, pos);
        if (pending.holder() == null) {
            erase(level, pos);
            WAITING_RELOAD.add(pending);
            LOGGER.info("C2ME regen: chunk {} was not loaded, marked and saved data erased", pos);
            broadcastHighlights(level.getServer());
            return CompletableFuture.completedFuture(true);
        }
        PENDING.add(pending);
        LOGGER.info("C2ME regen: marked chunk {} for regeneration on its next unload", pos);
        broadcastHighlights(level.getServer());
        return CompletableFuture.completedFuture(true);
    }

    /**
     * Advances pending regenerations once per server tick on the server thread: erases the
     * saved data of chunks that C2ME has unloaded since they were marked, and announces
     * regenerated chunks once they are loaded again.
     */
    public static void tick(MinecraftServer server) {
        if (!PENDING.isEmpty()) {
            Iterator<Pending> iterator = PENDING.iterator();
            while (iterator.hasNext()) {
                Pending pending = iterator.next();
                if (pending.server != server) {
                    continue;
                }
                if (pending.holder() == null) {
                    erase(pending.level, pending.pos);
                    LOGGER.info("C2ME regen: chunk {} unloaded, saved data erased", pending.pos);
                    server.getPlayerList().broadcastSystemMessage(
                        Component.translatable("modpack_core.command.regen.unloaded",
                            pending.pos.x, pending.pos.z), false);
                    WAITING_RELOAD.add(pending);
                    iterator.remove();
                    broadcastHighlights(server);
                }
            }
            debugTicks++;
            if (debugTicks % 20 == 0) {
                for (Pending pending : PENDING) {
                    if (pending.server == server) {
                        LOGGER.info("C2ME regen debug: pending {} holder={}", pending.pos,
                            pending.describe());
                    }
                }
                LOGGER.info("C2ME regen debug: lowLevels {}", lowLevels());
            }
        }
        if (!WAITING_RELOAD.isEmpty()) {
            Iterator<Pending> iterator = WAITING_RELOAD.iterator();
            while (iterator.hasNext()) {
                Pending pending = iterator.next();
                if (pending.server != server) {
                    continue;
                }
                if (pending.isRegenerated()) {
                    LOGGER.info("C2ME regen: chunk {} regenerated", pending.pos);
                    server.getPlayerList().broadcastSystemMessage(
                        Component.translatable("modpack_core.command.regen.regenerated",
                            pending.pos.x, pending.pos.z), false);
                    iterator.remove();
                    broadcastHighlights(server);
                }
            }
        }
    }

    /**
     * Sends the current regeneration highlights to a single player.
     */
    public static void syncHighlightsTo(Entity entity) {
        if (entity instanceof ServerPlayer player) {
            PacketDistributor.sendToPlayer(player, new RegenHighlightsPayload(snapshot()));
        }
    }

    private static void broadcastHighlights(MinecraftServer server) {
        if (server.getPlayerList().getPlayers().isEmpty()) {
            return;
        }
        PacketDistributor.sendToAllPlayers(new RegenHighlightsPayload(snapshot()));
    }

    private static List<RegenHighlightsPayload.Entry> snapshot() {
        List<RegenHighlightsPayload.Entry> entries = new ArrayList<>();
        for (Pending pending : PENDING) {
            entries.add(new RegenHighlightsPayload.Entry(
                pending.level.dimension().location(), pending.pos, RegenHighlightsPayload.STATE_PENDING));
        }
        for (Pending pending : WAITING_RELOAD) {
            entries.add(new RegenHighlightsPayload.Entry(
                pending.level.dimension().location(), pending.pos, RegenHighlightsPayload.STATE_ERASED));
        }
        return List.copyOf(entries);
    }

    private static void erase(ServerLevel level, ChunkPos pos) {
        ChunkMap chunkMap = level.getChunkSource().chunkMap;
        chunkMap.flushWorker();
        chunkMap.write(pos, null).join();
        chunkMap.flushWorker();
        ServerChunkCache source = level.getChunkSource();
        ((ServerChunkCacheAccessor) source).modpackcore$clearCache();
        clearPoi(source, pos);
    }

    private static void clearPoi(ServerChunkCache source, ChunkPos pos) {
        PoiManager poi = source.getPoiManager();
        List<BlockPos> stale = poi.getInChunk(type -> true, pos, PoiManager.Occupancy.ANY)
            .map(PoiRecord::getPos)
            .toList();
        stale.forEach(poi::remove);
        poi.flush(pos);
    }

    private static final class Pending {
        private final MinecraftServer server;
        private final ServerLevel level;
        private final ChunkMap chunkMap;
        private final Object chunkSystem;
        private final ChunkPos pos;

        private Pending(ServerLevel level, ChunkMap chunkMap, Object chunkSystem, ChunkPos pos) {
            this.server = level.getServer();
            this.level = level;
            this.chunkMap = chunkMap;
            this.chunkSystem = chunkSystem;
            this.pos = pos;
        }

        private Object holder() {
            try {
                return getHolderMethod.invoke(chunkSystem, pos);
            } catch (ReflectiveOperationException | RuntimeException e) {
                LOGGER.error("Unable to read C2ME chunk holder for {}", pos, e);
                return null;
            }
        }

        private boolean isRegenerated() {
            Object holder = holder();
            if (holder == null) {
                return false;
            }
            try {
                Object status = getStatusMethod.invoke(holder);
                return (Integer) ordinalMethod.invoke(status) >= blockTickingOrdinal;
            } catch (ReflectiveOperationException | RuntimeException e) {
                LOGGER.error("Unable to read C2ME chunk status for {}", pos, e);
                return false;
            }
        }

        private String describe() {
            Object holder = holder();
            if (holder == null) {
                return "null";
            }
            try {
                Object status = getStatusMethod.invoke(holder);
                Object target = getTargetStatusMethod.invoke(holder);
                Object flags = getFlagsMethod.invoke(holder);
                StringBuilder tickets = new StringBuilder();
                Object ticketSet = ticketsField.get(holder);
                for (Object st : allStatuses) {
                    Object set = getTicketsForStatusMethod.invoke(ticketSet, st);
                    if (!((Set<?>) set).isEmpty()) {
                        tickets.append(st).append('[');
                        for (Object ticket : (Set<?>) set) {
                            Object type = ticket.getClass().getMethod("getType").invoke(ticket);
                            Object desc = type.getClass().getMethod("getDescription").invoke(type);
                            tickets.append(desc).append(':')
                                .append(ticket.getClass().getMethod("getSource").invoke(ticket)).append(' ');
                        }
                        tickets.append(']');
                    }
                }
                return "status=" + status + " target=" + target + " flags=" + flags + " tickets=" + tickets
                    + " managed=" + managedLevel(holder) + " tracker=" + trackerLevel()
                    + " neighbors=" + neighborLevels() + " vanillaTickets=" + vanillaTickets()
                    + " chain=" + traceChain();
            } catch (ReflectiveOperationException | RuntimeException e) {
                return "err " + e;
            }
        }

        private String traceChain() {
            try {
                Object levels = levelsMap();
                Method get = levels.getClass().getMethod("get", long.class);
                StringBuilder builder = new StringBuilder();
                int cx = pos.x;
                int cz = pos.z;
                int cur = (Integer) get.invoke(levels, new ChunkPos(cx, cz).toLong());
                builder.append('[').append(cx).append(',').append(cz).append("]=").append(cur);
                for (int step = 0; step < 40 && cur < 45; step++) {
                    int bestDx = 0;
                    int bestDz = 0;
                    int best = cur;
                    for (int dx = -1; dx <= 1; dx++) {
                        for (int dz = -1; dz <= 1; dz++) {
                            if (dx == 0 && dz == 0) {
                                continue;
                            }
                            int lv = (Integer) get.invoke(levels,
                                new ChunkPos(cx + dx, cz + dz).toLong());
                            if (lv < best) {
                                best = lv;
                                bestDx = dx;
                                bestDz = dz;
                            }
                        }
                    }
                    if (best == cur) {
                        break;
                    }
                    cx += bestDx;
                    cz += bestDz;
                    cur = best;
                    builder.append(" -> [").append(cx).append(',').append(cz).append("]=").append(cur);
                }
                return builder.toString();
            } catch (ReflectiveOperationException | RuntimeException e) {
                return "err " + e;
            }
        }

        private String vanillaTickets() {
            try {
                Object distanceManager = chunkMap.getDistanceManager();
                Field tf = distanceManager.getClass().getSuperclass().getDeclaredField("tickets");
                tf.setAccessible(true);
                Object map = tf.get(distanceManager);
                Method get = map.getClass().getMethod("get", long.class);
                Object set = get.invoke(map, pos.toLong());
                if (set == null) {
                    return "none";
                }
                StringBuilder builder = new StringBuilder();
                for (Object ticket : (Iterable<?>) set) {
                    Object type = ticket.getClass().getMethod("getType").invoke(ticket);
                    Object level = ticket.getClass().getMethod("getTicketLevel").invoke(ticket);
                    Object key = ticket.getClass().getMethod("getKey").invoke(ticket);
                    builder.append(type).append('/').append(level).append('/').append(key).append(' ');
                }
                return builder.toString();
            } catch (ReflectiveOperationException | RuntimeException e) {
                return "err " + e;
            }
        }

        private String neighborLevels() {
            try {
                Object levels = levelsMap();
                Method get = levels.getClass().getMethod("get", long.class);
                StringBuilder builder = new StringBuilder();
                for (int dx = -1; dx <= 1; dx++) {
                    for (int dz = -1; dz <= 1; dz++) {
                        if (dx == 0 && dz == 0) {
                            continue;
                        }
                        builder.append(dx).append(',').append(dz).append('=')
                            .append(get.invoke(levels, new ChunkPos(pos.x + dx, pos.z + dz).toLong())).append(' ');
                    }
                }
                return builder.toString();
            } catch (ReflectiveOperationException | RuntimeException e) {
                return "err " + e;
            }
        }

        private Object levelsMap() throws ReflectiveOperationException {
            Object distanceManager = chunkMap.getDistanceManager();
            Field tf = distanceManager.getClass().getSuperclass().getDeclaredField("ticketTracker");
            tf.setAccessible(true);
            Object tracker = tf.get(distanceManager);
            Field lf = tracker.getClass().getDeclaredField("c2me$levels");
            lf.setAccessible(true);
            return lf.get(tracker);
        }

        private Object managedLevel(Object holder) {
            try {
                Object chunkSystem = this.chunkSystem;
                Object map = chunkSystem.getClass().getDeclaredField("managedTickets");
                ((Field) map).setAccessible(true);
                Object managed = ((Field) map).get(chunkSystem);
                return managed.getClass().getMethod("get", long.class).invoke(managed, pos.toLong());
            } catch (ReflectiveOperationException | RuntimeException e) {
                return "err " + e;
            }
        }

        private Object trackerLevel() {
            try {
                Object distanceManager = chunkMap.getDistanceManager();
                Field tf = distanceManager.getClass().getSuperclass().getDeclaredField("ticketTracker");
                tf.setAccessible(true);
                Object tracker = tf.get(distanceManager);
                Field lf = tracker.getClass().getDeclaredField("c2me$levels");
                lf.setAccessible(true);
                Object levels = lf.get(tracker);
                return levels.getClass().getMethod("get", long.class).invoke(levels, pos.toLong());
            } catch (ReflectiveOperationException | RuntimeException e) {
                return "err " + e;
            }
        }
    }

    private static String lowLevels() {
        try {
            // Reuse the level map from the first pending chunk's chunk map.
            for (Pending pending : PENDING) {
                Object levels = pending.levelsMap();
                int size = (Integer) levels.getClass().getMethod("size").invoke(levels);
                StringBuilder builder = new StringBuilder("size=").append(size).append(' ');
                Object entrySet = levels.getClass().getMethod("long2IntEntrySet").invoke(levels);
                int shown = 0;
                for (Object entry : (Iterable<?>) entrySet) {
                    Method getLongKey = entry.getClass().getMethod("getLongKey");
                    Method getIntValue = entry.getClass().getMethod("getIntValue");
                    getLongKey.setAccessible(true);
                    getIntValue.setAccessible(true);
                    Object key = getLongKey.invoke(entry);
                    Object value = getIntValue.invoke(entry);
                    builder.append(new ChunkPos((Long) key)).append('=').append(value).append(' ');
                    if (++shown >= 24) {
                        break;
                    }
                }
                return builder.toString();
            }
            return "no-pending";
        } catch (ReflectiveOperationException | RuntimeException e) {
            return "err " + e;
        }
    }

    private static Object getChunkSystem(ChunkMap chunkMap) {
        if (chunkSystemAccessClass == null || !chunkSystemAccessClass.isInstance(chunkMap)) {
            return null;
        }
        try {
            return getChunkSystemMethod.invoke(chunkMap);
        } catch (ReflectiveOperationException | RuntimeException e) {
            LOGGER.warn("Unable to read the C2ME chunk system from {}", chunkMap, e);
            return null;
        }
    }

    private static boolean ensureInitialized() {
        if (unavailable) {
            return false;
        }
        if (chunkSystemAccessClass != null) {
            return true;
        }
        try {
            chunkSystemAccessClass = Class.forName(CHUNK_SYSTEM_ACCESS_CLASS);
            getChunkSystemMethod = chunkSystemAccessClass.getMethod("c2me$getTheChunkSystem");
            Class<?> schedulerClass =
                Class.forName("com.ishland.flowsched.scheduler.StatusAdvancingScheduler");
            Class<?> itemHolderClass =
                Class.forName("com.ishland.flowsched.scheduler.ItemHolder");
            Class<?> itemStatusClassInit =
                Class.forName("com.ishland.flowsched.scheduler.ItemStatus");
            itemStatusClass = itemStatusClassInit;
            Class<?> newChunkStatusClass =
                Class.forName("com.ishland.c2me.rewrites.chunksystem.common.NewChunkStatus");
            getHolderMethod = schedulerClass.getMethod("getHolder", Object.class);
            getStatusMethod = itemHolderClass.getMethod("getStatus");
            getTargetStatusMethod = itemHolderClass.getMethod("getTargetStatus");
            getFlagsMethod = itemHolderClass.getMethod("getFlags");
            ticketsField = itemHolderClass.getDeclaredField("tickets");
            ticketsField.setAccessible(true);
            getTicketsForStatusMethod = Class.forName("com.ishland.flowsched.scheduler.TicketSet")
                .getMethod("getTicketsForStatus", itemStatusClass);
            allStatuses = (Object[]) newChunkStatusClass.getField("ALL_STATUSES").get(null);
            ordinalMethod = itemStatusClass.getMethod("ordinal");
            Object blockTicking = newChunkStatusClass.getField("BLOCK_TICKING").get(null);
            blockTickingOrdinal = (Integer) ordinalMethod.invoke(blockTicking);
            return true;
        } catch (ReflectiveOperationException e) {
            LOGGER.debug("C2ME chunk system rewrite is not available, using the vanilla regeneration path", e);
            unavailable = true;
            return false;
        }
    }
}
