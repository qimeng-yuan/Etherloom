package com.etherloom.modules.lantern.domain;

import com.etherloom.core.advancement.EtherloomTriggers;
import com.etherloom.core.registry.EtherloomSounds;
import com.etherloom.modules.lantern.block.LanternPedestalBlockEntity;
import com.etherloom.modules.lantern.item.DomainLanternItem;
import com.etherloom.modules.lantern.item.PedestalPowerCoreItem;
import com.etherloom.modules.lantern.network.PedestalControlPayload;
import com.etherloom.modules.lantern.network.PedestalGuiSyncPayload;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;

/**
 * Server-authoritative controller for the standalone 60 FPS {@code LanternPedestalScreen}.
 */
public final class PedestalGuiController {

    private static final double MAX_INTERACT_DIST_SQ = 64.0; // 8 blocks

    private PedestalGuiController() {
    }

    public static void openPedestalGui(ServerPlayer player, BlockPos pos) {
        LanternPedestalBlockEntity be = resolveValidPedestal(player, pos);
        if (be == null) {
            return;
        }
        sendSync(player, pos, be, true, "");
    }

    public static void handleControl(ServerPlayer player, PedestalControlPayload payload) {
        Action action = Action.fromId(payload.actionId());
        if (action == null) {
            return;
        }
        BlockPos pos = payload.pedestalPos();
        LanternPedestalBlockEntity be = resolveValidPedestal(player, pos);
        if (be == null) {
            PacketDistributor.sendToPlayer(player, new PedestalGuiSyncPayload(
                    false, pos, ItemStack.EMPTY, ItemStack.EMPTY, true, false, "__CLOSE__"
            ));
            return;
        }

        if (action == Action.SYNC_POLL) {
            sendSync(player, pos, be, false, "");
            return;
        }

        if (action == Action.OPEN_LANTERN_GUI) {
            if (!be.hasLantern()) {
                playSound(player, SoundEvents.LANTERN_HIT, 0.5f, 0.75f);
                sendSync(player, pos, be, false, "gui.etherloom.pedestal.feedback.no_lantern");
                return;
            }
            LanternGuiController.openForPedestal(player, pos);
            return;
        }

        String feedback = switch (action) {
            case MOUNT_LANTERN -> handleMountLantern(player, be, payload.arg1());
            case REMOVE_LANTERN -> handleRemoveLantern(player, be);
            case INSERT_CORE -> handleInsertCore(player, be, payload.arg1());
            case REMOVE_CORE -> handleRemoveCore(player, be);
            case TOGGLE_SHOW_RANGE -> handleToggleShowRange(player, be);
            default -> "";
        };

        player.inventoryMenu.broadcastChanges();
        sendSync(player, pos, be, false, feedback);
    }

    private static String handleMountLantern(ServerPlayer player, LanternPedestalBlockEntity be, int invSlot) {
        if (invSlot < 0 || invSlot >= player.getInventory().getContainerSize()) {
            return "";
        }
        ItemStack candidate = player.getInventory().getItem(invSlot);
        if (candidate.isEmpty() || !LanternPedestalBlockEntity.canMountLantern(candidate)) {
            playSound(player, SoundEvents.LANTERN_HIT, 0.5f, 0.75f);
            return "gui.etherloom.pedestal.feedback.unsupported";
        }
        ItemStack toMount = candidate.copyWithCount(1);
        ItemStack previous = be.swapLantern(toMount);
        if (!player.getAbilities().instabuild) {
            candidate.shrink(1);
        }
        if (!previous.isEmpty()) {
            player.getInventory().placeItemBackInInventory(previous);
        }
        playSound(player, EtherloomSounds.LANTERN_IGNITE.get(), 0.7f, 1.05f);
        if (toMount.getItem() instanceof DomainLanternItem dl
                && dl.hasVerdantModule(toMount)
                && DomainLanternItem.getVerdantData(toMount).hasBoundChest()) {
            EtherloomTriggers.award(player, EtherloomTriggers.VERDANT_PEDESTAL_CHEST);
        }
        if (be.hasCore()) {
            EtherloomTriggers.award(player, EtherloomTriggers.PEDESTAL_ETERNAL);
        }
        return be.hasMatchingPermanentCore()
                ? "gui.etherloom.pedestal.feedback.mounted_permanent"
                : "gui.etherloom.pedestal.feedback.mounted";
    }

    private static String handleRemoveLantern(ServerPlayer player, LanternPedestalBlockEntity be) {
        if (!be.hasLantern()) {
            return "";
        }
        ItemStack removed = be.extractLantern();
        if (!removed.isEmpty()) {
            player.getInventory().placeItemBackInInventory(removed);
        }
        playSound(player, EtherloomSounds.LANTERN_REFUEL.get(), 0.65f, 0.88f);
        return "gui.etherloom.pedestal.feedback.lantern_removed";
    }

    private static String handleInsertCore(ServerPlayer player, LanternPedestalBlockEntity be, int invSlot) {
        if (invSlot < 0 || invSlot >= player.getInventory().getContainerSize()) {
            return "";
        }
        ItemStack candidate = player.getInventory().getItem(invSlot);
        if (candidate.isEmpty() || !(candidate.getItem() instanceof PedestalPowerCoreItem)) {
            return "";
        }
        ItemStack toInsert = candidate.copyWithCount(1);
        ItemStack previous = be.swapCore(toInsert);
        if (!player.getAbilities().instabuild) {
            candidate.shrink(1);
        }
        if (!previous.isEmpty()) {
            player.getInventory().placeItemBackInInventory(previous);
        }
        playSound(player, EtherloomSounds.LANTERN_UPGRADE.get(), 0.7f, 1.08f);
        EtherloomTriggers.award(player, EtherloomTriggers.PEDESTAL_ETERNAL);
        if (be.hasLantern()) {
            return be.hasMatchingPermanentCore()
                    ? "gui.etherloom.pedestal.feedback.core_active"
                    : "gui.etherloom.pedestal.feedback.core_mismatch";
        }
        return "gui.etherloom.pedestal.feedback.core_inserted";
    }

    private static String handleRemoveCore(ServerPlayer player, LanternPedestalBlockEntity be) {
        if (!be.hasCore()) {
            return "";
        }
        ItemStack removed = be.extractCore();
        if (!removed.isEmpty()) {
            player.getInventory().placeItemBackInInventory(removed);
        }
        playSound(player, EtherloomSounds.UI_CLICK.get(), 0.6f, 0.9f);
        return "gui.etherloom.pedestal.feedback.core_removed";
    }

    private static String handleToggleShowRange(ServerPlayer player, LanternPedestalBlockEntity be) {
        boolean next = be.toggleShowRange();
        playSound(player, EtherloomSounds.UI_CLICK.get(), 0.55f, next ? 1.12f : 0.92f);
        return next
                ? "gui.etherloom.pedestal.feedback.range_on"
                : "gui.etherloom.pedestal.feedback.range_off";
    }

    @Nullable
    public static LanternPedestalBlockEntity resolveValidPedestal(ServerPlayer player, BlockPos pos) {
        if (player == null || pos == null) {
            return null;
        }
        ServerLevel level = player.serverLevel();
        if (!level.isLoaded(pos) || player.distanceToSqr(Vec3.atCenterOf(pos)) > MAX_INTERACT_DIST_SQ) {
            return null;
        }
        return level.getBlockEntity(pos) instanceof LanternPedestalBlockEntity be ? be : null;
    }

    private static void sendSync(
            ServerPlayer player,
            BlockPos pos,
            LanternPedestalBlockEntity be,
            boolean openIfClosed,
            String feedbackKey
    ) {
        PacketDistributor.sendToPlayer(player, new PedestalGuiSyncPayload(
                openIfClosed,
                pos,
                be.getLantern().copy(),
                be.getCore().copy(),
                be.isRedstonePaused(),
                be.isShowRange(),
                feedbackKey
        ));
    }

    private static void playSound(ServerPlayer player, net.minecraft.sounds.SoundEvent sound, float volume, float pitch) {
        player.level().playSound(null, player.getX(), player.getY(), player.getZ(), sound, SoundSource.PLAYERS, volume, pitch);
    }

    public enum Action {
        SYNC_POLL(0),
        MOUNT_LANTERN(1),
        REMOVE_LANTERN(2),
        INSERT_CORE(3),
        REMOVE_CORE(4),
        OPEN_LANTERN_GUI(5),
        TOGGLE_SHOW_RANGE(6);

        private final int id;

        Action(int id) {
            this.id = id;
        }

        public int id() {
            return id;
        }

        @Nullable
        public static Action fromId(int id) {
            for (Action a : values()) {
                if (a.id == id) {
                    return a;
                }
            }
            return null;
        }
    }
}
