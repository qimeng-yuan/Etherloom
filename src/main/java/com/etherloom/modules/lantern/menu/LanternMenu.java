package com.etherloom.modules.lantern.menu;

import com.etherloom.modules.lantern.component.EtherAmalgamComponent;
import com.etherloom.modules.lantern.component.LanternFuelComponent;
import com.etherloom.modules.lantern.domain.LanternDomainTicker;
import com.etherloom.modules.lantern.fuel.LanternFuelRegistry;
import com.etherloom.modules.lantern.fuel.LanternFuelType;
import com.etherloom.modules.lantern.item.DomainLanternItem;
import com.etherloom.modules.lantern.item.EtherAmalgamItem;
import com.etherloom.modules.lantern.network.LanternStateSyncPayload;
import net.minecraft.ChatFormatting;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.List;
import java.util.Optional;

/**
 * Portable container menu for inspecting and managing any equipped Domain Lantern
 * (Mainhand, Offhand, Curios Belt, or Accessories Belt).
 * <p>
 * Supports toggling power, adding fuel (+1 / fill max), extracting unused fuel (-1 / amalgam),
 * replacing fuel (with automatic refund of unused fuel), clearing leftover fuel, and cycling
 * between multiple equipped lanterns.
 */
public class LanternMenu extends AbstractContainerMenu {

    public static final int GUI_WIDTH = 224;
    public static final int GUI_HEIGHT = 242;

    public static final int FUEL_SLOT_X = 16;
    public static final int FUEL_SLOT_Y = 128;
    public static final int INV_START_X = 31;
    public static final int INV_START_Y = 160;
    public static final int HOTBAR_Y = 218;

    private static final int OMNI_EXTRACT_CHUNK_TICKS = 12_000; // 10:00 per extract click

    private final Player player;
    private final SimpleContainer fuelContainer = new SimpleContainer(1);

    private int selectedIndex;
    private int equippedCount;
    private ItemStack clientSyncedLantern = ItemStack.EMPTY;
    private String lastFeedbackKey = "";
    private long feedbackTimestampMs = 0L;

    /**
     * Client-side constructor invoked by {@code IMenuTypeExtension}.
     */
    public LanternMenu(int containerId, Inventory playerInventory, RegistryFriendlyByteBuf buf) {
        this(containerId, playerInventory, buf.readVarInt());
        this.equippedCount = buf.readVarInt();
        this.clientSyncedLantern = ItemStack.OPTIONAL_STREAM_CODEC.decode(buf);
    }

    /**
     * Server-side constructor.
     */
    public LanternMenu(int containerId, Inventory playerInventory, int initialIndex) {
        super(LanternMenus.LANTERN_MENU.get(), containerId);
        this.player = playerInventory.player;
        this.selectedIndex = Math.max(0, initialIndex);

        List<ItemStack> equipped = LanternDomainTicker.findAllEquippedLanternsInternal(player);
        this.equippedCount = equipped.size();
        if (!equipped.isEmpty()) {
            this.selectedIndex = Math.min(this.selectedIndex, equipped.size() - 1);
            this.clientSyncedLantern = equipped.get(this.selectedIndex).copy();
        }

        // Slot 0: Dedicated fuel input slot
        this.addSlot(new Slot(fuelContainer, 0, FUEL_SLOT_X, FUEL_SLOT_Y) {
            @Override
            public boolean mayPlace(ItemStack stack) {
                return isValidFuelForCurrentLantern(stack);
            }
        });

        // Slots 1..27: Player inventory (3x9)
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                this.addSlot(new Slot(playerInventory, col + row * 9 + 9, INV_START_X + col * 18, INV_START_Y + row * 18));
            }
        }

        // Slots 28..36: Player hotbar (1x9)
        for (int col = 0; col < 9; col++) {
            this.addSlot(new Slot(playerInventory, col, INV_START_X + col * 18, HOTBAR_Y));
        }
    }

    public static void openFirstEquipped(ServerPlayer player) {
        List<ItemStack> equipped = LanternDomainTicker.findAllEquippedLanterns(player);
        if (equipped.isEmpty()) {
            player.displayClientMessage(
                    Component.translatable("message.etherloom.gui.no_lantern").withStyle(ChatFormatting.GRAY),
                    true
            );
            return;
        }
        openAtIndex(player, 0);
    }

    public static void openForStack(ServerPlayer player, ItemStack targetStack) {
        List<ItemStack> equipped = LanternDomainTicker.findAllEquippedLanterns(player);
        int idx = 0;
        for (int i = 0; i < equipped.size(); i++) {
            if (equipped.get(i) == targetStack) {
                idx = i;
                break;
            }
        }
        openAtIndex(player, idx);
    }

    public static void openAtIndex(ServerPlayer player, int index) {
        List<ItemStack> equipped = LanternDomainTicker.findAllEquippedLanterns(player);
        if (equipped.isEmpty()) {
            return;
        }
        int clampedIndex = Math.max(0, Math.min(index, equipped.size() - 1));
        ItemStack initialStack = equipped.get(clampedIndex).copy();

        player.openMenu(
                new SimpleMenuProvider(
                        (windowId, inv, p) -> new LanternMenu(windowId, inv, clampedIndex),
                        Component.translatable("gui.etherloom.lantern.title")
                ),
                buf -> {
                    buf.writeVarInt(clampedIndex);
                    buf.writeVarInt(equipped.size());
                    ItemStack.OPTIONAL_STREAM_CODEC.encode(buf, initialStack);
                }
        );
    }

    public ItemStack getDisplayLantern() {
        if (player.level().isClientSide()) {
            return clientSyncedLantern;
        }
        return resolveServerLantern().orElse(ItemStack.EMPTY);
    }

    public int getSelectedIndex() {
        return selectedIndex;
    }

    public int getEquippedCount() {
        return equippedCount;
    }

    public ItemStack getFuelSlotStack() {
        return fuelContainer.getItem(0);
    }

    public String getLastFeedbackKey() {
        return lastFeedbackKey;
    }

    public long getFeedbackTimestampMs() {
        return feedbackTimestampMs;
    }

    public void applyClientSync(int selectedIndex, int equippedCount, ItemStack lanternStack, String feedbackKey) {
        this.selectedIndex = selectedIndex;
        this.equippedCount = equippedCount;
        this.clientSyncedLantern = lanternStack;
        if (feedbackKey != null && !feedbackKey.isEmpty()) {
            this.lastFeedbackKey = feedbackKey;
            this.feedbackTimestampMs = System.currentTimeMillis();
        }
    }

    private Optional<ItemStack> resolveServerLantern() {
        List<ItemStack> equipped = LanternDomainTicker.findAllEquippedLanternsInternal(player);
        this.equippedCount = equipped.size();
        if (equipped.isEmpty()) {
            return Optional.empty();
        }
        if (this.selectedIndex >= equipped.size()) {
            this.selectedIndex = equipped.size() - 1;
        }
        return Optional.of(equipped.get(this.selectedIndex));
    }

    private boolean isValidFuelForCurrentLantern(ItemStack candidate) {
        if (candidate.isEmpty()) {
            return false;
        }
        ItemStack lanternStack = getDisplayLantern();
        if (!(lanternStack.getItem() instanceof DomainLanternItem lanternItem)) {
            return false;
        }
        Optional<LanternFuelType> fuelOpt = LanternFuelRegistry.findByIngredient(candidate);
        if (fuelOpt.isEmpty() || !lanternItem.supportsFuel(fuelOpt.get())) {
            return false;
        }
        if (lanternItem.isOmniLantern()) {
            return EtherAmalgamItem.getAmalgamData(candidate).isValid();
        }
        return true;
    }

    public void handleAction(ServerPlayer serverPlayer, Action action) {
        List<ItemStack> equipped = LanternDomainTicker.findAllEquippedLanterns(serverPlayer);
        this.equippedCount = equipped.size();
        if (equipped.isEmpty()) {
            serverPlayer.closeContainer();
            return;
        }

        if (action == Action.PREV_LANTERN) {
            this.selectedIndex = (this.selectedIndex - 1 + equipped.size()) % equipped.size();
            syncToClient(serverPlayer, "");
            return;
        }
        if (action == Action.NEXT_LANTERN) {
            this.selectedIndex = (this.selectedIndex + 1) % equipped.size();
            syncToClient(serverPlayer, "");
            return;
        }

        if (this.selectedIndex >= equipped.size()) {
            this.selectedIndex = equipped.size() - 1;
        }

        ItemStack lanternStack = equipped.get(this.selectedIndex);
        if (!(lanternStack.getItem() instanceof DomainLanternItem lanternItem)) {
            return;
        }
        Optional<LanternFuelType> fuelTypeOpt = lanternItem.getBoundFuelType();
        if (fuelTypeOpt.isEmpty()) {
            return;
        }
        LanternFuelType fuelType = fuelTypeOpt.get();

        String feedback = switch (action) {
            case TOGGLE_POWER -> handleTogglePower(serverPlayer, lanternStack);
            case ADD_ONE -> handleAddFuel(serverPlayer, lanternStack, lanternItem, fuelType, false);
            case FILL_MAX -> handleAddFuel(serverPlayer, lanternStack, lanternItem, fuelType, true);
            case EXTRACT_ONE -> handleExtractFuel(serverPlayer, lanternStack, lanternItem, fuelType);
            case REPLACE_FUEL -> handleReplaceFuel(serverPlayer, lanternStack, lanternItem, fuelType);
            case CLEAR_FUEL -> handleClearFuel(serverPlayer, lanternStack);
            default -> "";
        };

        broadcastChanges();
        syncToClient(serverPlayer, feedback);
    }

    private String handleTogglePower(ServerPlayer player, ItemStack lanternStack) {
        LanternFuelComponent data = DomainLanternItem.getFuelData(lanternStack);
        if (!data.hasFuel()) {
            playSound(player, SoundEvents.LANTERN_HIT, 0.5f, 0.7f);
            return "gui.etherloom.lantern.feedback.no_fuel";
        }
        boolean next = !data.enabled();
        DomainLanternItem.setFuelData(lanternStack, data.withEnabled(next));
        playSound(player, next ? SoundEvents.FLINTANDSTEEL_USE : SoundEvents.FIRE_EXTINGUISH, 0.65f, next ? 1.15f : 1.0f);
        return next ? "gui.etherloom.lantern.feedback.lit" : "gui.etherloom.lantern.feedback.extinguished";
    }

    private String handleAddFuel(
            ServerPlayer player,
            ItemStack lanternStack,
            DomainLanternItem lanternItem,
            LanternFuelType fuelType,
            boolean fillMax
    ) {
        int addedCount = 0;
        boolean creative = player.getAbilities().instabuild;

        while (true) {
            LanternFuelComponent current = DomainLanternItem.getFuelData(lanternStack);
            if (current.hasFuel() && current.fuelTicks() >= fuelType.maxFuelTicks()) {
                break;
            }

            ItemStack source = findMatchingFuelSource(player, lanternItem, fuelType, current);
            if (source.isEmpty()) {
                break;
            }

            LanternFuelComponent nextData;
            if (lanternItem.isOmniLantern()) {
                EtherAmalgamComponent amalgam = EtherAmalgamItem.getAmalgamData(source);
                if (!amalgam.isValid()) {
                    break;
                }
                // Only add if empty or matching effect set; use Replace for different effects
                if (current.hasFuel() && !current.activeEffects().equals(amalgam.effects())) {
                    return addedCount > 0
                            ? "gui.etherloom.lantern.feedback.added"
                            : "gui.etherloom.lantern.feedback.use_replace";
                }
                nextData = current.addOmniFuel(amalgam.effects(), amalgam.burnTicks(), fuelType.maxFuelTicks());
            } else {
                nextData = current.addFuel(fuelType.id(), fuelType.ticksPerIngredient(), fuelType.maxFuelTicks());
            }

            DomainLanternItem.setFuelData(lanternStack, nextData);
            if (!creative) {
                source.shrink(1);
            }
            addedCount++;
            if (!fillMax) {
                break;
            }
        }

        if (addedCount > 0) {
            playSound(player, SoundEvents.BUNDLE_INSERT, 0.7f, 1.1f);
            return "gui.etherloom.lantern.feedback.added";
        }

        LanternFuelComponent after = DomainLanternItem.getFuelData(lanternStack);
        if (after.hasFuel() && after.fuelTicks() >= fuelType.maxFuelTicks()) {
            return "gui.etherloom.lantern.feedback.full";
        }
        return "gui.etherloom.lantern.feedback.need_fuel";
    }

    private String handleExtractFuel(
            ServerPlayer player,
            ItemStack lanternStack,
            DomainLanternItem lanternItem,
            LanternFuelType fuelType
    ) {
        LanternFuelComponent current = DomainLanternItem.getFuelData(lanternStack);
        if (!current.hasFuel()) {
            return "gui.etherloom.lantern.feedback.no_fuel";
        }

        if (lanternItem.isOmniLantern()) {
            if (current.activeEffects().isEmpty()) {
                return "gui.etherloom.lantern.feedback.no_fuel";
            }
            int extractTicks = Math.min(current.fuelTicks(), OMNI_EXTRACT_CHUNK_TICKS);
            ItemStack refund = EtherAmalgamItem.createStack(current.activeEffects(), extractTicks);
            DomainLanternItem.setFuelData(lanternStack, current.consumeTicks(extractTicks));
            giveOrDrop(player, refund);
            playSound(player, SoundEvents.BUNDLE_REMOVE_ONE, 0.75f, 1.05f);
            return "gui.etherloom.lantern.feedback.extracted";
        }

        int unitTicks = fuelType.ticksPerIngredient();
        if (current.fuelTicks() < unitTicks) {
            return "gui.etherloom.lantern.feedback.less_than_unit";
        }

        ItemStack refund = fuelType.createRefundItem();
        if (refund.isEmpty()) {
            return "gui.etherloom.lantern.feedback.no_fuel";
        }

        DomainLanternItem.setFuelData(lanternStack, current.consumeTicks(unitTicks));
        giveOrDrop(player, refund);
        playSound(player, SoundEvents.BUNDLE_REMOVE_ONE, 0.75f, 1.05f);
        return "gui.etherloom.lantern.feedback.extracted";
    }

    private String handleReplaceFuel(
            ServerPlayer player,
            ItemStack lanternStack,
            DomainLanternItem lanternItem,
            LanternFuelType fuelType
    ) {
        ItemStack slotStack = fuelContainer.getItem(0);
        if (slotStack.isEmpty() || !isValidFuelForCurrentLantern(slotStack)) {
            return "gui.etherloom.lantern.feedback.put_fuel_in_slot";
        }

        LanternFuelComponent current = DomainLanternItem.getFuelData(lanternStack);

        // Refund any unused fuel before loading the new fuel
        if (current.hasFuel()) {
            if (lanternItem.isOmniLantern() && !current.activeEffects().isEmpty()) {
                giveOrDrop(player, EtherAmalgamItem.createStack(current.activeEffects(), current.fuelTicks()));
            } else {
                int fullUnits = current.fuelTicks() / fuelType.ticksPerIngredient();
                if (fullUnits > 0) {
                    ItemStack refund = fuelType.createRefundItem();
                    if (!refund.isEmpty()) {
                        refund.setCount(fullUnits);
                        giveOrDrop(player, refund);
                    }
                }
            }
        }

        LanternFuelComponent cleared = current.emptyKeepingUpgrades();
        LanternFuelComponent replaced;

        if (lanternItem.isOmniLantern()) {
            EtherAmalgamComponent amalgam = EtherAmalgamItem.getAmalgamData(slotStack);
            if (!amalgam.isValid()) {
                return "gui.etherloom.lantern.feedback.put_fuel_in_slot";
            }
            replaced = cleared.addOmniFuel(amalgam.effects(), amalgam.burnTicks(), fuelType.maxFuelTicks());
        } else {
            replaced = cleared.addFuel(fuelType.id(), fuelType.ticksPerIngredient(), fuelType.maxFuelTicks());
        }

        // Keep lit state if the lantern was previously lit
        if (current.enabled() && replaced.hasFuel()) {
            replaced = replaced.withEnabled(true);
        }

        DomainLanternItem.setFuelData(lanternStack, replaced);
        if (!player.getAbilities().instabuild) {
            slotStack.shrink(1);
        }

        playSound(player, SoundEvents.AMETHYST_BLOCK_RESONATE, 0.7f, 1.2f);
        return "gui.etherloom.lantern.feedback.replaced";
    }

    private String handleClearFuel(ServerPlayer player, ItemStack lanternStack) {
        LanternFuelComponent current = DomainLanternItem.getFuelData(lanternStack);
        if (!current.hasFuel()) {
            return "gui.etherloom.lantern.feedback.no_fuel";
        }
        DomainLanternItem.setFuelData(lanternStack, current.emptyKeepingUpgrades());
        playSound(player, SoundEvents.FIRE_EXTINGUISH, 0.65f, 0.9f);
        return "gui.etherloom.lantern.feedback.cleared";
    }

    private ItemStack findMatchingFuelSource(
            ServerPlayer player,
            DomainLanternItem lanternItem,
            LanternFuelType fuelType,
            LanternFuelComponent current
    ) {
        // 1. Prefer the dedicated Fuel Input Slot
        ItemStack slotStack = fuelContainer.getItem(0);
        if (matchesForAdd(slotStack, lanternItem, fuelType, current)) {
            return slotStack;
        }

        // 2. Fallback to player inventory if Fuel Input Slot is empty
        if (slotStack.isEmpty()) {
            for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
                ItemStack invStack = player.getInventory().getItem(i);
                if (matchesForAdd(invStack, lanternItem, fuelType, current)) {
                    return invStack;
                }
            }
        }
        return ItemStack.EMPTY;
    }

    private boolean matchesForAdd(
            ItemStack candidate,
            DomainLanternItem lanternItem,
            LanternFuelType fuelType,
            LanternFuelComponent current
    ) {
        if (candidate.isEmpty() || !fuelType.matchesIngredient(candidate)) {
            return false;
        }
        if (lanternItem.isOmniLantern()) {
            EtherAmalgamComponent amalgam = EtherAmalgamItem.getAmalgamData(candidate);
            if (!amalgam.isValid()) {
                return false;
            }
            return !current.hasFuel() || current.activeEffects().equals(amalgam.effects());
        }
        return true;
    }

    private void giveOrDrop(ServerPlayer player, ItemStack stack) {
        if (stack.isEmpty()) {
            return;
        }
        player.getInventory().placeItemBackInInventory(stack);
    }

    private void playSound(ServerPlayer player, net.minecraft.sounds.SoundEvent sound, float volume, float pitch) {
        player.level().playSound(null, player.getX(), player.getY(), player.getZ(), sound, SoundSource.PLAYERS, volume, pitch);
    }

    private void syncToClient(ServerPlayer player, String feedbackKey) {
        List<ItemStack> equipped = LanternDomainTicker.findAllEquippedLanterns(player);
        this.equippedCount = equipped.size();
        ItemStack stack = equipped.isEmpty()
                ? ItemStack.EMPTY
                : equipped.get(Math.min(this.selectedIndex, equipped.size() - 1)).copy();
        PacketDistributor.sendToPlayer(player, new LanternStateSyncPayload(this.selectedIndex, this.equippedCount, stack, feedbackKey));
    }

    @Override
    public void broadcastChanges() {
        super.broadcastChanges();
        if (player instanceof ServerPlayer serverPlayer && serverPlayer.tickCount % 5 == 0) {
            // Keep fuel bar live while open if lantern is actively burning
            syncToClient(serverPlayer, "");
        }
    }

    @Override
    public ItemStack quickMoveStack(Player player, int slotIndex) {
        Slot slot = this.slots.get(slotIndex);
        if (!slot.hasItem()) {
            return ItemStack.EMPTY;
        }

        ItemStack stackInSlot = slot.getItem();
        ItemStack original = stackInSlot.copy();

        if (slotIndex == 0) {
            if (!this.moveItemStackTo(stackInSlot, 1, 37, true)) {
                return ItemStack.EMPTY;
            }
        } else {
            if (isValidFuelForCurrentLantern(stackInSlot)) {
                if (!this.moveItemStackTo(stackInSlot, 0, 1, false)) {
                    return ItemStack.EMPTY;
                }
            } else if (slotIndex < 28) {
                if (!this.moveItemStackTo(stackInSlot, 28, 37, false)) {
                    return ItemStack.EMPTY;
                }
            } else if (!this.moveItemStackTo(stackInSlot, 1, 28, false)) {
                return ItemStack.EMPTY;
            }
        }

        if (stackInSlot.isEmpty()) {
            slot.set(ItemStack.EMPTY);
        } else {
            slot.setChanged();
        }

        return original;
    }

    @Override
    public void removed(Player player) {
        super.removed(player);
        this.clearContainer(player, this.fuelContainer);
    }

    @Override
    public boolean stillValid(Player player) {
        return !LanternDomainTicker.findAllEquippedLanternsInternal(player).isEmpty();
    }

    public enum Action {
        TOGGLE_POWER(0),
        ADD_ONE(1),
        FILL_MAX(2),
        EXTRACT_ONE(3),
        REPLACE_FUEL(4),
        CLEAR_FUEL(5),
        PREV_LANTERN(6),
        NEXT_LANTERN(7);

        private final int id;

        Action(int id) {
            this.id = id;
        }

        public int id() {
            return id;
        }

        public static Action fromId(int id) {
            for (Action action : values()) {
                if (action.id == id) {
                    return action;
                }
            }
            return null;
        }
    }
}
