package com.concerrox.modpackcore.integration;

import com.mojang.logging.LogUtils;
import java.lang.reflect.Array;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import net.minecraft.server.level.ChunkHolder;
import net.minecraft.server.level.ChunkLevel;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.FullChunkStatus;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import org.slf4j.Logger;

/**
 * Reflective bridge to C2ME's chunk system rewrite.
 * <p>
 * C2ME replaces the vanilla chunk system with its own FlowSched-based scheduler and makes the
 * vanilla chunk maps a throttled compatibility layer. Its chunk status is held up by dependency
 * tickets between neighboring chunks, so a single chunk cannot be dropped to an unloaded status
 * while its neighbors are loaded. Regeneration therefore rewinds the chunk's status back to
 * {@code DEFERRED} while keeping the ticket targets untouched, wipes the chunk state and the
 * saved data, and lets C2ME's scheduler advance the chunk back up: it re-reads the (now empty)
 * data, runs world generation and sends the new chunk to clients.
 */
public final class C2MEChunkSystemIntegration {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String CHUNK_SYSTEM_ACCESS_CLASS =
        "com.ishland.c2me.rewrites.chunksystem.common.ducks.IChunkSystemAccess";
    private static final Set<ChunkPos> REGENERATING = ConcurrentHashMap.newKeySet();
    private static final ThreadLocal<Boolean> ALLOW_SET_LEVEL = ThreadLocal.withInitial(() -> false);

    private static Class<?> chunkSystemAccessClass;
    private static Class<?> itemStatusClass;
    private static Class<?> chunkStateClass;
    private static Class<?> newChunkStatusClass;
    private static Class<?> schedulerClass;
    private static Method getChunkSystemMethod;
    private static Method getHolderMethod;
    private static Method getStatusMethod;
    private static Method getPrevMethod;
    private static Method setStatusMethod;
    private static Method markDirtyMethod;
    private static Method getDependenciesMethod;
    private static Method removeDependencyTicketMethod;
    private static Method setDependenciesMethod;
    private static Method flushDependencyCacheMethod;
    private static Field consumptionsField;
    private static Object[] allStatuses;
    private static Object deferredStatus;
    private static Class<?> keyStatusPairClass;
    private static Constructor<?> chunkStateConstructor;
    private static boolean unavailable;

    private C2MEChunkSystemIntegration() {
    }

    /**
     * Returns whether C2ME currently manages the chunk system of the given chunk map.
     */
    public static boolean isActive(ChunkMap chunkMap) {
        return ensureInitialized() && getChunkSystem(chunkMap) != null;
    }

    /**
     * Returns whether the given chunk is currently being regenerated. Checked by the C2ME
     * mixins while the chunk is being rebuilt.
     */
    public static boolean isRegenerating(ChunkPos pos) {
        return REGENERATING.contains(pos);
    }

    /**
     * Whether the current thread may drive {@code TheChunkSystem.vanillaIf$setLevel} while a
     * chunk is being regenerated. Distance manager updates are ignored during the window.
     */
    public static boolean isSetLevelAllowed() {
        return ALLOW_SET_LEVEL.get();
    }

    /**
     * Regenerates a chunk through C2ME's chunk system. The chunk's status is rewound to
     * {@code DEFERRED} (its ticket targets are left alone), its chunk state is cleared and its
     * saved data is erased. C2ME's scheduler then advances it back up to block ticking, which
     * reads the empty data and generates the chunk anew.
     */
    public static CompletableFuture<Boolean> regenerate(ServerLevel level, ChunkPos pos) {
        if (!ensureInitialized()) {
            return CompletableFuture.completedFuture(false);
        }
        try {
            ChunkMap chunkMap = level.getChunkSource().chunkMap;
            Object chunkSystem = getChunkSystem(chunkMap);
            if (chunkSystem == null) {
                return CompletableFuture.completedFuture(false);
            }
            Object backing = getHolderMethod.invoke(chunkSystem, pos);
            if (backing == null) {
                LOGGER.error("C2ME has no holder for chunk {}", pos);
                return CompletableFuture.completedFuture(false);
            }

            REGENERATING.add(pos);
            resetTicketConsumptions(backing);
            int currentOrdinal = getOrdinal(getStatusMethod.invoke(backing));
            rewindToDeferred(backing);
            releaseDependencies(backing, chunkSystem, currentOrdinal);
            clearChunkState(backing);

            chunkMap.flushWorker();
            chunkMap.write(pos, null).join();
            chunkMap.flushWorker();

            markDirtyMethod.invoke(backing, chunkSystem);

            Object holder = chunkMap.getVisibleChunkIfPresent(pos.toLong());
            if (!(holder instanceof ChunkHolder chunkHolder)) {
                REGENERATING.remove(pos);
                LOGGER.error("C2ME lost the holder for chunk {} while regenerating", pos);
                return CompletableFuture.completedFuture(false);
            }
            return chunkHolder.getTickingChunkFuture().thenApplyAsync(result -> {
                REGENERATING.remove(pos);
                if (!result.isSuccess()) {
                    LOGGER.error("C2ME worldgen failed for chunk {}: {}", pos, result.getError());
                    return false;
                }
                return true;
            }, level.getServer());
        } catch (ReflectiveOperationException | RuntimeException e) {
            REGENERATING.remove(pos);
            LOGGER.error("Unable to drive the C2ME chunk system for chunk {}", pos, e);
            return CompletableFuture.completedFuture(false);
        }
    }

    private static void rewindToDeferred(Object backing) throws ReflectiveOperationException {
        Object status = getStatusMethod.invoke(backing);
        while (status != deferredStatus && !status.equals(deferredStatus)) {
            Object prev = getPrevMethod.invoke(status);
            setStatusMethod.invoke(backing, prev, true);
            status = prev;
        }
    }

    private static int getOrdinal(Object status) throws ReflectiveOperationException {
        return (Integer) status.getClass().getMethod("ordinal").invoke(status);
    }

    private static void releaseDependencies(Object backing, Object chunkSystem, int fromOrdinal)
        throws ReflectiveOperationException {
        int deferredOrdinal = getOrdinal(deferredStatus);
        for (int i = fromOrdinal; i > deferredOrdinal; i--) {
            Object status = allStatuses[i];
            Object deps = getDependenciesMethod.invoke(backing, status);
            if (deps == null) {
                continue;
            }
            for (Object pair : (Object[]) deps) {
                Object key = pair.getClass().getMethod("key").invoke(pair);
                Object depStatus = pair.getClass().getMethod("status").invoke(pair);
                removeDependencyTicketMethod.invoke(backing, key, depStatus);
            }
            setDependenciesMethod.invoke(backing, status, null);
        }
        flushDependencyCacheMethod.invoke(backing, chunkSystem);
    }

    @SuppressWarnings("unchecked")
    private static void clearChunkState(Object backing) throws ReflectiveOperationException {
        Field itemField = backing.getClass().getDeclaredField("item");
        itemField.setAccessible(true);
        Object itemRef = itemField.get(backing);
        ((AtomicReference<Object>) itemRef)
            .set(chunkStateConstructor.newInstance(null, null, null, false));
    }

    private static void resetTicketConsumptions(Object backing) throws ReflectiveOperationException {
        forEachTicket(backing, ticket -> {
            try {
                consumptionsField.setInt(ticket, 1);
            } catch (IllegalAccessException e) {
                throw new RuntimeException(e);
            }
        });
    }

    private static void forEachTicket(Object backing, Consumer<Object> action)
        throws ReflectiveOperationException {
        Field ticketsField = backing.getClass().getDeclaredField("tickets");
        ticketsField.setAccessible(true);
        Object tickets = ticketsField.get(backing);
        Object[] all = allStatuses;
        Method forStatus = tickets.getClass().getMethod("getTicketsForStatus", itemStatusClass);
        for (Object st : all) {
            Object set = forStatus.invoke(tickets, st);
            for (Object ticket : (Set<?>) set) {
                action.accept(ticket);
            }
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
            Class<?> chunkSystemClass =
                Class.forName("com.ishland.c2me.rewrites.chunksystem.common.TheChunkSystem");
            schedulerClass =
                Class.forName("com.ishland.flowsched.scheduler.StatusAdvancingScheduler");
            itemStatusClass = Class.forName("com.ishland.flowsched.scheduler.ItemStatus");
            Class<?> itemHolderClass = Class.forName("com.ishland.flowsched.scheduler.ItemHolder");
            Class<?> itemTicketClass = Class.forName("com.ishland.flowsched.scheduler.ItemTicket");
            newChunkStatusClass =
                Class.forName("com.ishland.c2me.rewrites.chunksystem.common.NewChunkStatus");
            chunkStateClass =
                Class.forName("com.ishland.c2me.rewrites.chunksystem.common.ChunkState");
            keyStatusPairClass = Class.forName("com.ishland.flowsched.scheduler.KeyStatusPair");
            allStatuses = (Object[]) newChunkStatusClass.getField("ALL_STATUSES").get(null);

            getHolderMethod = schedulerClass.getMethod("getHolder", Object.class);
            getStatusMethod = itemHolderClass.getMethod("getStatus");
            getPrevMethod = itemStatusClass.getMethod("getPrev");
            setStatusMethod = itemHolderClass.getMethod("setStatus", itemStatusClass, boolean.class);
            markDirtyMethod = itemHolderClass.getMethod("markDirty", schedulerClass);
            getDependenciesMethod = itemHolderClass.getMethod("getDependencies", itemStatusClass);
            removeDependencyTicketMethod =
                itemHolderClass.getMethod("removeDependencyTicket", Object.class, itemStatusClass);
            setDependenciesMethod = itemHolderClass.getMethod(
                "setDependencies", itemStatusClass, Array.newInstance(keyStatusPairClass, 0).getClass());
            flushDependencyCacheMethod =
                itemHolderClass.getMethod("flushDependencyCache0", schedulerClass);
            consumptionsField = itemTicketClass.getDeclaredField("consumptions");
            consumptionsField.setAccessible(true);
            deferredStatus = newChunkStatusClass.getField("DEFERRED").get(null);
            chunkStateConstructor = chunkStateClass.getConstructor(
                ChunkAccess.class, ProtoChunk.class, ChunkStatus.class, boolean.class);
            return true;
        } catch (ClassNotFoundException | NoSuchMethodException | NoSuchFieldException
                 | IllegalAccessException e) {
            LOGGER.debug("C2ME chunk system rewrite is not available, using the vanilla regeneration path", e);
            unavailable = true;
            return false;
        }
    }
}
