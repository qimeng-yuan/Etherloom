package com.etherloom.modules.weaving;

import com.etherloom.core.compat.SophisticatedBackpackCompat;
import com.etherloom.core.config.EtherloomConfig;
import com.etherloom.modules.lantern.network.LanternNetwork;
import com.etherloom.modules.weaving.compat.create.CreateWeavingCompat;
import com.etherloom.modules.weaving.network.LawShuttleBackpackSyncPayload;
import com.etherloom.modules.weaving.network.LawWeaveBlockSyncPayload;
import com.etherloom.modules.weaving.network.LawWeaveChunkSyncPayload;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.monster.EnderMan;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityMobGriefingEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.event.level.ChunkEvent;
import net.minecraftforge.event.level.ChunkWatchEvent;
import net.minecraftforge.event.level.ExplosionEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.IEventBus;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Central fast-lookup hub and lifecycle manager for world-space woven Block Laws and
 * per-block Weave Veil concealment ownership.
 * <p>
 * Maintains lock-free O(1) mirrors of non-empty chunks on both server and client backed by
 * persistent {@link ChunkLawWeaveData} chunk attachments, with instant light-engine refresh,
 * explosion/griefing protection, survival thread &amp; veil refund on block break, per-player
 * server-filtered concealment syncing (with live OP/config updates), and zero overhead for
 * untouched chunks.
 */
public final class LawWeaveManager {

    public static final byte VEIL_NONE = 0;
    public static final byte VEIL_VISIBLE = 1;
    public static final byte VEIL_HIDDEN = 2;

    private static final int CONFIG_ONLY_MASK_SENTINEL = -1;

    private static final Map<ResourceKey<Level>, Map<Long, Integer>> SERVER_CACHE = new ConcurrentHashMap<>();
    private static final Map<ResourceKey<Level>, Map<Long, UUID>> SERVER_VEIL_CACHE = new ConcurrentHashMap<>();
    private static final Map<UUID, Integer> LAST_PLAYER_VISIBILITY_STATE = new ConcurrentHashMap<>();

    private static final Map<Long, Integer> CLIENT_CACHE = new ConcurrentHashMap<>();
    private static final Map<Long, Byte> CLIENT_VEIL_CACHE = new ConcurrentHashMap<>();
    private static volatile ResourceKey<Level> clientDimension = null;
    private static volatile boolean clientVeilAffectsOps = false;

    private LawWeaveManager() {
    }

    public static void registerGameEvents(IEventBus gameEventBus) {
        gameEventBus.addListener(EventPriority.NORMAL, false, ChunkEvent.Load.class, LawWeaveManager::onChunkLoad);
        gameEventBus.addListener(EventPriority.NORMAL, false, ChunkEvent.Unload.class, LawWeaveManager::onChunkUnload);
        gameEventBus.addListener(EventPriority.NORMAL, false, ChunkWatchEvent.Watch.class, LawWeaveManager::onChunkWatchSent);
        gameEventBus.addListener(EventPriority.HIGH, false, ExplosionEvent.Detonate.class, LawWeaveManager::onExplosionDetonate);
        gameEventBus.addListener(EventPriority.NORMAL, false, BlockEvent.BreakEvent.class, LawWeaveManager::onBlockBreak);
        gameEventBus.addListener(EventPriority.NORMAL, false, EntityMobGriefingEvent.class, LawWeaveManager::onEndermanGrief);
        gameEventBus.addListener(EventPriority.NORMAL, false, TickEvent.PlayerTickEvent.class, LawWeaveManager::onPlayerTick);
        gameEventBus.addListener(EventPriority.NORMAL, false, PlayerEvent.PlayerLoggedOutEvent.class, event -> {
            if (event.getEntity() != null) {
                LAST_PLAYER_VISIBILITY_STATE.remove(event.getEntity().getUUID());
            }
        });
        gameEventBus.addListener(EventPriority.NORMAL, false, ServerStoppingEvent.class, event -> {
            SERVER_CACHE.clear();
            SERVER_VEIL_CACHE.clear();
            LAST_PLAYER_VISIBILITY_STATE.clear();
        });
    }

    private static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END
                || !(event.player instanceof ServerPlayer player)
                || (player.tickCount % 20) != 0) {
            return;
        }
        // Live resync whenever OP permissions or weaving_veil.affects_ops config changes
        boolean affectsOps = EtherloomConfig.isWeaveVeilAffectsOps();
        boolean canOpBypass = !affectsOps && player.hasPermissions(2);
        int stateCode = (canOpBypass ? 1 : 0) | (affectsOps ? 2 : 0);
        Integer prev = LAST_PLAYER_VISIBILITY_STATE.put(player.getUUID(), stateCode);
        if (prev == null || prev != stateCode) {
            resyncVeilsForPlayer(player, affectsOps);
        }

        if (!SophisticatedBackpackCompat.isLoaded()) {
            return;
        }
        ItemStack main = player.getMainHandItem();
        ItemStack off = player.getOffhandItem();
        boolean linkedHeld = (main.getItem() instanceof LawShuttleItem && LawShuttleItem.getConfig(main).backpackLinked())
                || (off.getItem() instanceof LawShuttleItem && LawShuttleItem.getConfig(off).backpackLinked());
        if (linkedHeld) {
            LawShuttleBackpackSyncPayload.sendTo(player);
        }
    }

    /**
     * Immediately resynchronizes veiled blocks and the {@code affects_ops} flag to every online player
     * after a server-side config command toggles Weave Veil OP visibility.
     */
    public static void resyncAllVeils(MinecraftServer server) {
        if (server == null) {
            return;
        }
        boolean affectsOps = EtherloomConfig.isWeaveVeilAffectsOps();
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            boolean canOpBypass = !affectsOps && player.hasPermissions(2);
            int stateCode = (canOpBypass ? 1 : 0) | (affectsOps ? 2 : 0);
            LAST_PLAYER_VISIBILITY_STATE.put(player.getUUID(), stateCode);
            resyncVeilsForPlayer(player, affectsOps);
        }
    }

    private static void resyncVeilsForPlayer(ServerPlayer player, boolean affectsOps) {
        if (!(player.level() instanceof ServerLevel serverLevel)) {
            return;
        }
        // Always update the client's server-synced affectsOps flag (used by Create contraption overlays)
        LanternNetwork.sendToPlayer(
                player,
                new LawWeaveBlockSyncPayload(BlockPos.ZERO, CONFIG_ONLY_MASK_SENTINEL, VEIL_NONE, affectsOps)
        );
        Map<Long, UUID> veilMap = SERVER_VEIL_CACHE.get(serverLevel.dimension());
        Map<Long, Integer> maskMap = SERVER_CACHE.get(serverLevel.dimension());
        if (veilMap == null || veilMap.isEmpty() || maskMap == null || maskMap.isEmpty()) {
            return;
        }
        int viewChunks = Math.max(8, serverLevel.getServer().getPlayerList().getViewDistance() + 2);
        int maxDist = viewChunks * 16;
        int maxDistSq = maxDist * maxDist;
        int px = player.blockPosition().getX();
        int pz = player.blockPosition().getZ();
        for (Map.Entry<Long, UUID> entry : veilMap.entrySet()) {
            long packed = entry.getKey();
            int bx = BlockPos.getX(packed);
            int bz = BlockPos.getZ(packed);
            int dx = bx - px;
            int dz = bz - pz;
            if (dx * dx + dz * dz > maxDistSq) {
                continue;
            }
            int mask = maskMap.getOrDefault(packed, 0);
            if (mask == 0) {
                continue;
            }
            byte veilState = computeVeilStateFor(player, entry.getValue());
            LanternNetwork.sendToPlayer(
                    player,
                    new LawWeaveBlockSyncPayload(BlockPos.of(packed), mask, veilState, affectsOps)
            );
        }
    }

    // ==================== VEIL VISIBILITY PREDICATES ====================

    /**
     * Server-authoritative check for whether a veiled block owned by {@code veilOwner}
     * is hidden from inspection (Jade, Weave Goggles, Law Shuttle Vision, Pointer HUD) by {@code viewer}.
     */
    public static boolean isConcealedFrom(@Nullable Player viewer, @Nullable UUID veilOwner) {
        if (veilOwner == null) {
            return false;
        }
        if (viewer == null) {
            return true;
        }
        if (veilOwner.equals(viewer.getUUID())) {
            return false;
        }
        if (!EtherloomConfig.isWeaveVeilAffectsOps() && viewer.hasPermissions(2)) {
            return false;
        }
        return true;
    }

    public static byte computeVeilStateFor(@Nullable ServerPlayer viewer, @Nullable UUID veilOwner) {
        if (veilOwner == null) {
            return VEIL_NONE;
        }
        return isConcealedFrom(viewer, veilOwner) ? VEIL_HIDDEN : VEIL_VISIBLE;
    }

    /**
     * Client-side check for Create contraption blocks synced via contraption entity NBT.
     * Uses the server-synchronized {@code clientVeilAffectsOps} flag.
     */
    public static boolean isClientContraptionHidden(@Nullable Player localPlayer, @Nullable UUID veilOwner) {
        if (veilOwner == null) {
            return false;
        }
        if (localPlayer == null) {
            return true;
        }
        if (veilOwner.equals(localPlayer.getUUID())) {
            return false;
        }
        if (!clientVeilAffectsOps && localPlayer.hasPermissions(2)) {
            return false;
        }
        return true;
    }

    public static boolean isClientHidden(long packedPos) {
        return CLIENT_VEIL_CACHE.getOrDefault(packedPos, VEIL_NONE) == VEIL_HIDDEN;
    }

    public static boolean isClientHidden(@Nullable BlockPos pos) {
        return pos != null && isClientHidden(pos.asLong());
    }

    public static boolean isClientVeiledVisible(long packedPos) {
        return CLIENT_VEIL_CACHE.getOrDefault(packedPos, VEIL_NONE) == VEIL_VISIBLE;
    }

    public static boolean isClientVeiledVisible(@Nullable BlockPos pos) {
        return pos != null && isClientVeiledVisible(pos.asLong());
    }

    /**
     * Client-side inspection query used by Jade, Weave Goggles, Shuttle Vision, and Pointer HUD.
     * Returns {@code 0} for blocks concealed from the local player while leaving {@link #getMask}
     * intact for client physics &amp; lighting prediction.
     */
    public static int getClientInspectableMask(@Nullable BlockGetter getter, @Nullable BlockPos pos) {
        if (pos == null || isClientHidden(pos)) {
            return 0;
        }
        return getMask(getter, pos);
    }

    public static List<LawTrait> getClientInspectableTraits(@Nullable BlockGetter getter, @Nullable BlockPos pos) {
        return LawTrait.fromMask(getClientInspectableMask(getter, pos));
    }

    // ==================== FAST QUERIES (CALLED BY MIXINS) ====================

    public static int getMask(@Nullable BlockGetter getter, @Nullable BlockPos pos) {
        if (getter == null || pos == null) {
            return 0;
        }
        if (CreateWeavingCompat.isLoaded()) {
            int contraptionMask = CreateWeavingCompat.tryGetContraptionWorldMask(getter, pos);
            if (contraptionMask >= 0) {
                return contraptionMask;
            }
        }
        long packed = pos.asLong();
        if (getter instanceof Level level) {
            if (level.isClientSide()) {
                return CLIENT_CACHE.getOrDefault(packed, 0);
            }
            Map<Long, Integer> dimMap = SERVER_CACHE.get(level.dimension());
            return dimMap == null ? 0 : dimMap.getOrDefault(packed, 0);
        }
        if (getter instanceof LevelChunk chunk) {
            Level lvl = chunk.getLevel();
            if (lvl != null) {
                if (lvl.isClientSide()) {
                    return CLIENT_CACHE.getOrDefault(packed, 0);
                }
                Map<Long, Integer> dimMap = SERVER_CACHE.get(lvl.dimension());
                return dimMap == null ? 0 : dimMap.getOrDefault(packed, 0);
            }
            return 0;
        }
        // Never leak client cache into worldgen, empty getters, or server mob pathfinding
        if (getter instanceof net.minecraft.world.level.EmptyBlockGetter
                || getter instanceof net.minecraft.server.level.WorldGenRegion
                || getter instanceof net.minecraft.world.level.PathNavigationRegion) {
            return 0;
        }
        // Fallback for client RenderChunkRegion / Sodium LevelSlice lighting passes
        if (!CLIENT_CACHE.isEmpty()) {
            return CLIENT_CACHE.getOrDefault(packed, 0);
        }
        return 0;
    }

    public static boolean hasTrait(@Nullable BlockGetter getter, @Nullable BlockPos pos, LawTrait trait) {
        int mask = getMask(getter, pos);
        return (mask & trait.bitMask()) != 0;
    }

    public static List<LawTrait> getTraits(@Nullable BlockGetter getter, @Nullable BlockPos pos) {
        return LawTrait.fromMask(getMask(getter, pos));
    }

    public static Map<Long, Integer> getClientCacheSnapshot() {
        return Collections.unmodifiableMap(CLIENT_CACHE);
    }

    public static void clearClientCache() {
        CLIENT_CACHE.clear();
        CLIENT_VEIL_CACHE.clear();
        clientDimension = null;
        clientVeilAffectsOps = false;
    }

    // ==================== SERVER MUTATIONS ====================

    /**
     * Adds one {@link LawTrait} onto the block at {@code pos}, enforcing max traits per block,
     * persisting into the chunk attachment, updating lighting, and syncing to tracking clients.
     */
    public static WeaveResult addTrait(ServerLevel level, BlockPos pos, LawTrait trait) {
        if (!level.isLoaded(pos) || level.getBlockState(pos).isAir()) {
            return WeaveResult.INVALID_BLOCK;
        }
        LevelChunk chunk = level.getChunkAt(pos);
        DimensionLawWeaveSavedData saved = DimensionLawWeaveSavedData.get(level);
        ChunkLawWeaveData data = saved.getOrCreateChunk(chunk.getPos());
        long packed = pos.asLong();
        int curMask = data.getMask(packed);
        if ((curMask & trait.bitMask()) != 0) {
            return WeaveResult.ALREADY_PRESENT;
        }
        if (Integer.bitCount(curMask) >= LawTrait.MAX_TRAITS_PER_BLOCK) {
            return WeaveResult.MAX_TRAITS_REACHED;
        }

        int newMask = curMask | trait.bitMask();
        UUID curVeil = data.getVeilOwner(packed);
        applyServerState(level, chunk, pos, curMask, newMask, curVeil);
        return WeaveResult.SUCCESS;
    }

    /**
     * Applies or removes a Weave Veil on a woven block at {@code pos} and syncs per-player visibility.
     */
    public static boolean setVeilOwner(ServerLevel level, BlockPos pos, @Nullable UUID owner) {
        if (!level.isLoaded(pos)) {
            return false;
        }
        LevelChunk chunk = level.getChunkAt(pos);
        ChunkLawWeaveData data = DimensionLawWeaveSavedData.get(level).getChunk(chunk.getPos());
        if (data == null) {
            return false;
        }
        long packed = pos.asLong();
        int curMask = data.getMask(packed);
        if (curMask == 0) {
            return false;
        }
        applyServerState(level, chunk, pos, curMask, curMask, owner);
        return true;
    }

    @Nullable
    public static UUID getServerVeilOwner(ServerLevel level, BlockPos pos) {
        Map<Long, UUID> veilMap = SERVER_VEIL_CACHE.get(level.dimension());
        return veilMap == null ? null : veilMap.get(pos.asLong());
    }

    /**
     * Removes ALL woven traits (and any Weave Veil) from {@code pos}, returning both removed traits
     * and whether a veil was present for survival refund.
     */
    public static ClearResult clearAllWithVeil(ServerLevel level, BlockPos pos) {
        if (!level.isLoaded(pos)) {
            return ClearResult.EMPTY;
        }
        LevelChunk chunk = level.getChunkAt(pos);
        ChunkLawWeaveData data = DimensionLawWeaveSavedData.get(level).getChunk(chunk.getPos());
        if (data == null) {
            return ClearResult.EMPTY;
        }
        long packed = pos.asLong();
        int oldMask = data.getMask(packed);
        if (oldMask == 0) {
            return ClearResult.EMPTY;
        }
        boolean hadVeil = data.getVeilOwner(packed) != null;
        applyServerState(level, chunk, pos, oldMask, 0, null);
        return new ClearResult(LawTrait.fromMask(oldMask), hadVeil);
    }

    public static List<LawTrait> clearAllTraits(ServerLevel level, BlockPos pos) {
        return clearAllWithVeil(level, pos).traits();
    }

    /**
     * Lock-free O(1) server cache query for hot block-change hooks.
     */
    public static int getServerMaskFast(ServerLevel level, BlockPos pos) {
        Map<Long, Integer> dimMap = SERVER_CACHE.get(level.dimension());
        return dimMap == null ? 0 : dimMap.getOrDefault(pos.asLong(), 0);
    }

    /**
     * Atomically detaches and clears the woven trait bitmask AND any Weave Veil owner from {@code pos}
     * (e.g., when a block is picked up by a piston, falling block, or Create contraption).
     */
    public static DetachedLaw detachLaw(ServerLevel level, BlockPos pos) {
        if (!level.isLoaded(pos)) {
            return DetachedLaw.EMPTY;
        }
        LevelChunk chunk = level.getChunkAt(pos);
        ChunkLawWeaveData data = DimensionLawWeaveSavedData.get(level).getChunk(chunk.getPos());
        if (data == null) {
            return DetachedLaw.EMPTY;
        }
        long packed = pos.asLong();
        int oldMask = data.getMask(packed);
        if (oldMask == 0) {
            return DetachedLaw.EMPTY;
        }
        UUID oldVeil = data.getVeilOwner(packed);
        applyServerState(level, chunk, pos, oldMask, 0, null);
        return new DetachedLaw(oldMask, oldVeil);
    }

    public static int detachMask(ServerLevel level, BlockPos pos) {
        return detachLaw(level, pos).mask();
    }

    /**
     * Attaches a carried woven trait bitmask and optional Weave Veil owner onto the block now occupying {@code pos}.
     */
    public static boolean attachLaw(ServerLevel level, BlockPos pos, int mask, @Nullable UUID veilOwner) {
        if (mask == 0 || !level.isLoaded(pos) || level.getBlockState(pos).isAir()) {
            return false;
        }
        LevelChunk chunk = level.getChunkAt(pos);
        ChunkLawWeaveData data = DimensionLawWeaveSavedData.get(level).getOrCreateChunk(chunk.getPos());
        int oldMask = data.getMask(pos.asLong());
        applyServerState(level, chunk, pos, oldMask, mask, veilOwner);
        return true;
    }

    public static boolean attachMask(ServerLevel level, BlockPos pos, int mask) {
        return attachLaw(level, pos, mask, null);
    }

    /**
     * Drops all Law Threads corresponding to {@code mask} into the world at {@code pos}.
     */
    public static void popTraitThreads(ServerLevel level, BlockPos pos, int mask) {
        popDetachedResources(level, pos, mask, null);
    }

    /**
     * Drops all Law Threads corresponding to {@code mask} into the world at {@code pos}.
     * Weave Veil durability is intentionally not refunded when detached.
     */
    public static void popDetachedResources(ServerLevel level, BlockPos pos, int mask, @Nullable UUID veilOwner) {
        if (mask != 0) {
            for (LawTrait trait : LawTrait.fromMask(mask)) {
                Block.popResource(level, pos, new ItemStack(trait.threadItem()));
            }
        }
    }

    /**
     * Called whenever a block state changes in a {@link LevelChunk} on the server.
     * Preserves traits &amp; veil when only block properties change on the same block type, and cleans up
     * (refunding threads &amp; veil when broken into air/fluid) if an external source breaks or replaces the block.
     */
    public static void onBlockStateReplaced(
            ServerLevel level,
            BlockPos pos,
            BlockState oldState,
            BlockState newState,
            boolean isMoving
    ) {
        int mask = getServerMaskFast(level, pos);
        if (mask == 0) {
            return;
        }
        if (oldState.is(newState.getBlock())) {
            return;
        }
        DetachedLaw removed = detachLaw(level, pos);
        if (!removed.isEmpty() && !isMoving && (newState.isAir() || !newState.getFluidState().isEmpty())) {
            popDetachedResources(level, pos, removed.mask(), removed.veilOwner());
        }
    }

    private static void applyServerState(
            ServerLevel level,
            LevelChunk chunk,
            BlockPos pos,
            int oldMask,
            int newMask,
            @Nullable UUID newVeilOwner
    ) {
        long packed = pos.asLong();
        UUID effectiveVeil = newMask == 0 ? null : newVeilOwner;
        DimensionLawWeaveSavedData saved = DimensionLawWeaveSavedData.get(level);
        ChunkLawWeaveData data = saved.getOrCreateChunk(chunk.getPos());
        data.setMask(packed, newMask);
        data.setVeilOwner(packed, effectiveVeil);
        saved.cleanupIfEmpty(chunk.getPos());

        Map<Long, Integer> dimMap = SERVER_CACHE.computeIfAbsent(level.dimension(), k -> new ConcurrentHashMap<>());
        Map<Long, UUID> veilMap = SERVER_VEIL_CACHE.computeIfAbsent(level.dimension(), k -> new ConcurrentHashMap<>());
        if (newMask == 0) {
            dimMap.remove(packed);
            veilMap.remove(packed);
        } else {
            dimMap.put(packed, newMask);
            if (effectiveVeil == null) {
                veilMap.remove(packed);
            } else {
                veilMap.put(packed, effectiveVeil);
            }
        }

        boolean lightChanged = ((oldMask ^ newMask) & LawTrait.GLOWING.bitMask()) != 0;
        if (lightChanged) {
            level.getChunkSource().getLightEngine().checkBlock(pos);
        }

        syncSingleBlockToTrackers(level, chunk.getPos(), pos, newMask, effectiveVeil);
    }

    private static void syncSingleBlockToTrackers(
            ServerLevel level,
            ChunkPos chunkPos,
            BlockPos pos,
            int mask,
            @Nullable UUID veilOwner
    ) {
        boolean affectsOps = EtherloomConfig.isWeaveVeilAffectsOps();
        for (ServerPlayer tracker : level.getChunkSource().chunkMap.getPlayers(chunkPos, false)) {
            byte veilState = computeVeilStateFor(tracker, veilOwner);
            LanternNetwork.sendToPlayer(
                    tracker,
                    new LawWeaveBlockSyncPayload(pos, mask, veilState, affectsOps)
            );
        }
    }

    // ==================== CLIENT SYNC HANDLERS ====================

    public static void applyClientSingleUpdate(
            Level clientLevel,
            BlockPos pos,
            int newMask,
            byte veilState,
            boolean veilAffectsOps
    ) {
        clientVeilAffectsOps = veilAffectsOps;
        if (newMask == CONFIG_ONLY_MASK_SENTINEL) {
            return;
        }
        if (clientDimension != null && !clientDimension.equals(clientLevel.dimension())) {
            CLIENT_CACHE.clear();
            CLIENT_VEIL_CACHE.clear();
        }
        clientDimension = clientLevel.dimension();

        long packed = pos.asLong();
        int oldMask = CLIENT_CACHE.getOrDefault(packed, 0);
        if (newMask == 0) {
            CLIENT_CACHE.remove(packed);
            CLIENT_VEIL_CACHE.remove(packed);
        } else {
            CLIENT_CACHE.put(packed, newMask);
            if (veilState == VEIL_NONE) {
                CLIENT_VEIL_CACHE.remove(packed);
            } else {
                CLIENT_VEIL_CACHE.put(packed, veilState);
            }
        }

        boolean lightChanged = ((oldMask ^ newMask) & LawTrait.GLOWING.bitMask()) != 0;
        if (lightChanged) {
            clientLevel.getChunkSource().getLightEngine().checkBlock(pos);
        }
    }

    public static void applyClientChunkSync(
            Level clientLevel,
            int chunkX,
            int chunkZ,
            List<LawWeaveChunkSyncPayload.SyncEntry> entries,
            boolean veilAffectsOps
    ) {
        clientVeilAffectsOps = veilAffectsOps;
        if (clientDimension != null && !clientDimension.equals(clientLevel.dimension())) {
            CLIENT_CACHE.clear();
            CLIENT_VEIL_CACHE.clear();
        }
        clientDimension = clientLevel.dimension();

        // Remove stale entries inside this chunk first
        purgeChunkFromMap(CLIENT_CACHE, chunkX, chunkZ);
        purgeChunkFromMap(CLIENT_VEIL_CACHE, chunkX, chunkZ);

        BlockPos.MutableBlockPos mutable = new BlockPos.MutableBlockPos();
        for (LawWeaveChunkSyncPayload.SyncEntry e : entries) {
            if (e.traitMask() != 0) {
                CLIENT_CACHE.put(e.packedPos(), e.traitMask());
                if (e.veilState() != VEIL_NONE) {
                    CLIENT_VEIL_CACHE.put(e.packedPos(), e.veilState());
                }
                if ((e.traitMask() & LawTrait.GLOWING.bitMask()) != 0) {
                    mutable.set(e.packedPos());
                    clientLevel.getChunkSource().getLightEngine().checkBlock(mutable.immutable());
                }
            }
        }
    }

    // ==================== LIFECYCLE & WORLD EVENTS ====================

    private static void onChunkLoad(ChunkEvent.Load event) {
        if (!(event.getLevel() instanceof ServerLevel serverLevel)) {
            return;
        }
        if (!(event.getChunk() instanceof LevelChunk chunk)) {
            return;
        }
        DimensionLawWeaveSavedData saved = DimensionLawWeaveSavedData.get(serverLevel);
        ChunkLawWeaveData data = saved.getChunk(chunk.getPos());
        if (data == null || data.isEmpty()) {
            return;
        }
        Map<Long, Integer> dimMap = SERVER_CACHE.computeIfAbsent(serverLevel.dimension(), k -> new ConcurrentHashMap<>());
        Map<Long, UUID> veilMap = SERVER_VEIL_CACHE.computeIfAbsent(serverLevel.dimension(), k -> new ConcurrentHashMap<>());
        List<BlockPos> glowingToRefresh = new ArrayList<>();
        List<Long> stale = new ArrayList<>();

        for (ChunkLawWeaveData.Entry e : data.toEntries()) {
            BlockPos pos = BlockPos.of(e.packedPos());
            if (chunk.getBlockState(pos).isAir()) {
                stale.add(e.packedPos());
            } else {
                dimMap.put(e.packedPos(), e.traitMask());
                e.veilOwner().ifPresent(uuid -> veilMap.put(e.packedPos(), uuid));
                if ((e.traitMask() & LawTrait.GLOWING.bitMask()) != 0) {
                    glowingToRefresh.add(pos);
                }
            }
        }
        if (!stale.isEmpty()) {
            for (long p : stale) {
                data.remove(p);
            }
            saved.cleanupIfEmpty(chunk.getPos());
        }
        for (BlockPos glowPos : glowingToRefresh) {
            serverLevel.getChunkSource().getLightEngine().checkBlock(glowPos);
        }
    }

    private static void onChunkUnload(ChunkEvent.Unload event) {
        if (!(event.getChunk() instanceof LevelChunk chunk)) {
            return;
        }
        ChunkPos cp = chunk.getPos();
        if (event.getLevel() instanceof ServerLevel serverLevel) {
            Map<Long, Integer> dimMap = SERVER_CACHE.get(serverLevel.dimension());
            if (dimMap != null && !dimMap.isEmpty()) {
                purgeChunkFromMap(dimMap, cp.x, cp.z);
            }
            Map<Long, UUID> veilMap = SERVER_VEIL_CACHE.get(serverLevel.dimension());
            if (veilMap != null && !veilMap.isEmpty()) {
                purgeChunkFromMap(veilMap, cp.x, cp.z);
            }
        } else if (event.getLevel().isClientSide()) {
            if (!CLIENT_CACHE.isEmpty()) {
                purgeChunkFromMap(CLIENT_CACHE, cp.x, cp.z);
            }
            if (!CLIENT_VEIL_CACHE.isEmpty()) {
                purgeChunkFromMap(CLIENT_VEIL_CACHE, cp.x, cp.z);
            }
        }
    }

    private static void onChunkWatchSent(ChunkWatchEvent.Watch event) {
        LevelChunk chunk = event.getChunk();
        ServerLevel serverLevel = event.getLevel();
        ChunkLawWeaveData data = DimensionLawWeaveSavedData.get(serverLevel).getChunk(chunk.getPos());
        if (data == null || data.isEmpty()) {
            return;
        }
        ServerPlayer player = event.getPlayer();
        List<ChunkLawWeaveData.Entry> raw = data.toEntries();
        List<LawWeaveChunkSyncPayload.SyncEntry> syncEntries = new ArrayList<>(raw.size());
        for (ChunkLawWeaveData.Entry e : raw) {
            byte veilState = computeVeilStateFor(player, e.veilOwner().orElse(null));
            syncEntries.add(new LawWeaveChunkSyncPayload.SyncEntry(e.packedPos(), e.traitMask(), veilState));
        }
        ChunkPos cp = chunk.getPos();
        LanternNetwork.sendToPlayer(
                player,
                new LawWeaveChunkSyncPayload(cp.x, cp.z, syncEntries, EtherloomConfig.isWeaveVeilAffectsOps())
        );
    }

    private static void onExplosionDetonate(ExplosionEvent.Detonate event) {
        if (!(event.getLevel() instanceof ServerLevel serverLevel)) {
            return;
        }
        Map<Long, Integer> dimMap = SERVER_CACHE.get(serverLevel.dimension());
        if (dimMap == null || dimMap.isEmpty()) {
            return;
        }
        List<BlockPos> affected = event.getAffectedBlocks();
        Iterator<BlockPos> it = affected.iterator();
        while (it.hasNext()) {
            BlockPos pos = it.next();
            int mask = dimMap.getOrDefault(pos.asLong(), 0);
            if ((mask & LawTrait.BLASTPROOF.bitMask()) != 0) {
                it.remove();
            } else if (mask != 0) {
                // Non-blastproof woven block will be destroyed: clear & drop its threads cleanly (veil not refunded)
                ClearResult cleared = clearAllWithVeil(serverLevel, pos);
                for (LawTrait t : cleared.traits()) {
                    Block.popResource(serverLevel, pos, new ItemStack(t.threadItem()));
                }
            }
        }
    }

    private static void onBlockBreak(BlockEvent.BreakEvent event) {
        if (event.isCanceled() || !(event.getLevel() instanceof ServerLevel serverLevel)) {
            return;
        }
        BlockPos pos = event.getPos();
        ClearResult cleared = clearAllWithVeil(serverLevel, pos);
        if (cleared.traits().isEmpty() && !cleared.hadVeil()) {
            return;
        }
        boolean creative = event.getPlayer() != null && event.getPlayer().isCreative();
        if (!creative) {
            for (LawTrait trait : cleared.traits()) {
                Block.popResource(serverLevel, pos, new ItemStack(trait.threadItem()));
            }
        }
    }

    private static void onEndermanGrief(EntityMobGriefingEvent event) {
        if (!(event.getEntity() instanceof EnderMan enderman)) {
            return;
        }
        if (!(enderman.level() instanceof ServerLevel serverLevel)) {
            return;
        }
        Map<Long, Integer> dimMap = SERVER_CACHE.get(serverLevel.dimension());
        if (dimMap == null || dimMap.isEmpty()) {
            return;
        }
        BlockPos center = enderman.blockPosition();
        for (int dx = -2; dx <= 2; dx++) {
            for (int dy = 0; dy <= 3; dy++) {
                for (int dz = -2; dz <= 2; dz++) {
                    int mask = dimMap.getOrDefault(BlockPos.asLong(center.getX() + dx, center.getY() + dy, center.getZ() + dz), 0);
                    if ((mask & LawTrait.BLASTPROOF.bitMask()) != 0) {
                        event.setResult(Event.Result.DENY);
                        return;
                    }
                }
            }
        }
    }

    private static void purgeChunkFromMap(Map<Long, ?> map, int chunkX, int chunkZ) {
        map.keySet().removeIf(packed -> {
            int bx = BlockPos.getX(packed);
            int bz = BlockPos.getZ(packed);
            return (bx >> 4) == chunkX && (bz >> 4) == chunkZ;
        });
    }

    public record DetachedLaw(int mask, @Nullable UUID veilOwner) {
        public static final DetachedLaw EMPTY = new DetachedLaw(0, null);

        public boolean isEmpty() {
            return mask == 0;
        }
    }

    public record ClearResult(List<LawTrait> traits, boolean hadVeil) {
        public static final ClearResult EMPTY = new ClearResult(List.of(), false);
    }

    public enum WeaveResult {
        SUCCESS,
        ALREADY_PRESENT,
        MAX_TRAITS_REACHED,
        INVALID_BLOCK
    }
}
