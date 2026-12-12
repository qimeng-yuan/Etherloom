package com.etherloom.modules.lantern.item;

import com.etherloom.modules.lantern.component.LanternComponents;
import com.etherloom.modules.lantern.component.LanternFuelComponent;
import com.etherloom.modules.lantern.fuel.LanternFuelRegistry;
import com.etherloom.modules.lantern.fuel.LanternFuelType;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.inventory.StackReference;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.tooltip.TooltipType;
import net.minecraft.screen.slot.Slot;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Style;
import net.minecraft.text.Text;
import net.minecraft.util.ClickType;
import net.minecraft.util.Formatting;
import net.minecraft.util.Hand;
import net.minecraft.util.TypedActionResult;
import net.minecraft.world.World;

import java.util.List;
import java.util.Optional;

/**
 * Portable Light-Domain Lantern.
 * <p>
 * Supports:
 * <ul>
 *   <li>Dynamic naming when fueled (e.g. "光域提灯·魂火")</li>
 *   <li>Suppressing first-person hand bobbing when fuel ticks update</li>
 *   <li>Crafting table fueling, inventory right-click fueling, and Sneak + Right-click quick refueling</li>
 *   <li>Auto-Refuel Core upgrade via crafting</li>
 *   <li>Equipping in Offhand, Mainhand, Curios {@code belt}, or Trinkets {@code legs/belt}</li>
 * </ul>
 */
public class DomainLanternItem extends Item {

    public DomainLanternItem(Settings settings) {
        super(settings);
    }

    public static LanternFuelComponent getFuelData(ItemStack stack) {
        return stack.getOrDefault(LanternComponents.LANTERN_FUEL, LanternFuelComponent.EMPTY);
    }

    public static void setFuelData(ItemStack stack, LanternFuelComponent component) {
        stack.set(LanternComponents.LANTERN_FUEL, component);
    }

    public static boolean isActiveLantern(ItemStack stack) {
        return stack.getItem() instanceof DomainLanternItem && getFuelData(stack).isActive();
    }

    /**
     * Determines whether this lantern item accepts a given fuel type.
     * Standard lanterns accept base fuels; {@link OmniDomainLanternItem} accepts omni fuel.
     */
    public boolean supportsFuel(LanternFuelType fuelType) {
        return !fuelType.isOmniOnly();
    }

    /**
     * Helper to construct a fully fueled lantern stack (e.g. for Creative Mode tabs).
     */
    public static ItemStack createPrefilledStack(Item lanternItem, LanternFuelType fuelType, boolean enabled, boolean autoRefuel) {
        ItemStack stack = new ItemStack(lanternItem);
        setFuelData(stack, new LanternFuelComponent(
                fuelType.id(),
                fuelType.maxFuelTicks(),
                fuelType.maxFuelTicks(),
                enabled,
                autoRefuel
        ));
        return stack;
    }

    public static ItemStack createPrefilledStack(LanternFuelType fuelType, boolean enabled) {
        Item target = fuelType.isOmniOnly() ? LanternItems.OMNI_DOMAIN_LANTERN : LanternItems.DOMAIN_LANTERN;
        return createPrefilledStack(target, fuelType, enabled, false);
    }

    /**
     * Prevents vanilla's held-item re-equip bobbing animation whenever fuel ticks
     * or enabled state update on the same lantern stack.
     */
    @Override
    public boolean allowComponentsUpdateAnimation(PlayerEntity player, Hand hand, ItemStack oldStack, ItemStack newStack) {
        if (oldStack.isOf(this) && newStack.isOf(this)) {
            LanternFuelComponent oldData = getFuelData(oldStack);
            LanternFuelComponent newData = getFuelData(newStack);
            if (oldData.fuelId().equals(newData.fuelId())) {
                return false;
            }
        }
        return true;
    }

    /**
     * Dynamically formats fueled lantern names as "光域提灯·xxx" (e.g. "光域提灯·魂火").
     */
    @Override
    public Text getName(ItemStack stack) {
        LanternFuelComponent data = getFuelData(stack);
        if (data.hasFuel()) {
            Optional<LanternFuelType> fuelOpt = LanternFuelRegistry.findById(data.fuelId());
            if (fuelOpt.isPresent()) {
                return Text.translatable(this.getTranslationKey() + ".named", fuelOpt.get().shortName());
            }
        }
        return super.getName(stack);
    }

    @Override
    public TypedActionResult<ItemStack> use(World world, PlayerEntity user, Hand hand) {
        ItemStack stack = user.getStackInHand(hand);

        if (user.isSneaking()) {
            boolean refueled = tryQuickRefuelFromInventory(world, user, stack, hand);
            if (refueled) {
                return TypedActionResult.success(stack, world.isClient());
            }
        }

        LanternFuelComponent data = getFuelData(stack);
        if (!data.hasFuel()) {
            if (!world.isClient()) {
                user.sendMessage(Text.translatable(getEmptyMessageKey()).formatted(Formatting.GRAY), true);
                world.playSound(null, user.getX(), user.getY(), user.getZ(),
                        SoundEvents.BLOCK_LANTERN_HIT, SoundCategory.PLAYERS, 0.5f, 0.7f);
            }
            return TypedActionResult.fail(stack);
        }

        boolean nextState = !data.enabled();
        if (!world.isClient()) {
            setFuelData(stack, data.withEnabled(nextState));
            world.playSound(
                    null, user.getX(), user.getY(), user.getZ(),
                    nextState ? SoundEvents.ITEM_FLINTANDSTEEL_USE : SoundEvents.BLOCK_FIRE_EXTINGUISH,
                    SoundCategory.PLAYERS,
                    0.7f,
                    nextState ? 1.15f : 1.0f
            );
            String key = nextState ? "message.etherloom.lantern.enabled" : "message.etherloom.lantern.disabled";
            user.sendMessage(Text.translatable(key).formatted(nextState ? Formatting.GOLD : Formatting.GRAY), true);
        }

        return TypedActionResult.success(stack, world.isClient());
    }

    protected String getEmptyMessageKey() {
        return "message.etherloom.lantern.empty";
    }

    /**
     * Bundle-style refueling: right-click a lantern in your inventory while holding a valid
     * fuel item on your cursor to load fuel directly.
     */
    @Override
    public boolean onClicked(
            ItemStack lanternStack,
            ItemStack cursorStack,
            Slot slot,
            ClickType clickType,
            PlayerEntity player,
            StackReference cursorStackReference
    ) {
        if (clickType != ClickType.RIGHT || !slot.canTakeItems(player) || cursorStack.isEmpty()) {
            return false;
        }

        Optional<LanternFuelType> optionalFuel = LanternFuelRegistry.findByIngredient(cursorStack);
        if (optionalFuel.isEmpty()) {
            return false;
        }

        LanternFuelType fuel = optionalFuel.get();
        LanternFuelComponent current = getFuelData(lanternStack);

        if (!canAcceptFuel(current, fuel)) {
            return false;
        }

        if (!player.getWorld().isClient()) {
            setFuelData(lanternStack, current.addFuel(fuel.id(), fuel.ticksPerIngredient(), fuel.maxFuelTicks()));
            if (!player.getAbilities().creativeMode) {
                cursorStack.decrement(1);
            }
            player.getWorld().playSound(
                    null, player.getX(), player.getY(), player.getZ(),
                    SoundEvents.ITEM_BUNDLE_INSERT,
                    SoundCategory.PLAYERS,
                    0.8f,
                    1.0f + player.getWorld().getRandom().nextFloat() * 0.25f
            );
        }
        return true;
    }

    private boolean tryQuickRefuelFromInventory(World world, PlayerEntity player, ItemStack lanternStack, Hand hand) {
        LanternFuelComponent current = getFuelData(lanternStack);

        Hand otherHand = hand == Hand.MAIN_HAND ? Hand.OFF_HAND : Hand.MAIN_HAND;
        ItemStack otherHandStack = player.getStackInHand(otherHand);
        if (tryConsumeFuelStack(world, player, lanternStack, current, otherHandStack)) {
            return true;
        }

        for (int i = 0; i < player.getInventory().size(); i++) {
            ItemStack invStack = player.getInventory().getStack(i);
            if (invStack == lanternStack) {
                continue;
            }
            if (tryConsumeFuelStack(world, player, lanternStack, current, invStack)) {
                return true;
            }
        }
        return false;
    }

    private boolean tryConsumeFuelStack(
            World world,
            PlayerEntity player,
            ItemStack lanternStack,
            LanternFuelComponent current,
            ItemStack candidate
    ) {
        Optional<LanternFuelType> optionalFuel = LanternFuelRegistry.findByIngredient(candidate);
        if (optionalFuel.isEmpty()) {
            return false;
        }

        LanternFuelType fuel = optionalFuel.get();
        if (!canAcceptFuel(current, fuel)) {
            return false;
        }

        if (!world.isClient()) {
            setFuelData(lanternStack, current.addFuel(fuel.id(), fuel.ticksPerIngredient(), fuel.maxFuelTicks()));
            if (!player.getAbilities().creativeMode) {
                candidate.decrement(1);
            }
            world.playSound(
                    null, player.getX(), player.getY(), player.getZ(),
                    SoundEvents.ITEM_BUNDLE_INSERT,
                    SoundCategory.PLAYERS,
                    0.8f,
                    1.1f
            );
            player.sendMessage(
                    Text.translatable("message.etherloom.lantern.refueled", fuel.displayName())
                            .setStyle(Style.EMPTY.withColor(fuel.colorRgb())),
                    true
            );
        }
        return true;
    }

    /**
     * Allows topping up matching supported fuel if not full, or switching to a different
     * supported fuel whenever the lantern is empty or turned off.
     */
    public boolean canAcceptFuel(LanternFuelComponent current, LanternFuelType incoming) {
        if (!supportsFuel(incoming)) {
            return false;
        }
        if (!current.hasFuel()) {
            return true;
        }
        if (current.fuelId().equals(incoming.id())) {
            return current.fuelTicks() < incoming.maxFuelTicks();
        }
        return !current.enabled();
    }

    @Override
    public boolean isItemBarVisible(ItemStack stack) {
        return getFuelData(stack).hasFuel();
    }

    @Override
    public int getItemBarStep(ItemStack stack) {
        LanternFuelComponent data = getFuelData(stack);
        return Math.round(data.fuelRatio() * 13.0f);
    }

    @Override
    public int getItemBarColor(ItemStack stack) {
        LanternFuelComponent data = getFuelData(stack);
        return LanternFuelRegistry.findById(data.fuelId())
                .map(LanternFuelType::colorRgb)
                .orElse(0xFFFFFF);
    }

    @Override
    public boolean hasGlint(ItemStack stack) {
        return getFuelData(stack).isActive() || super.hasGlint(stack);
    }

    @Override
    public void appendTooltip(ItemStack stack, TooltipContext context, List<Text> tooltip, TooltipType type) {
        LanternFuelComponent data = getFuelData(stack);

        if (!data.hasFuel()) {
            tooltip.add(Text.translatable(getNoFuelTooltipKey()).formatted(Formatting.DARK_GRAY));
        } else {
            Optional<LanternFuelType> fuelOpt = LanternFuelRegistry.findById(data.fuelId());
            Text statusText = data.enabled()
                    ? Text.translatable("tooltip.etherloom.lantern.state_on").formatted(Formatting.GREEN)
                    : Text.translatable("tooltip.etherloom.lantern.state_off").formatted(Formatting.GRAY);
            tooltip.add(Text.translatable("tooltip.etherloom.lantern.state", statusText).formatted(Formatting.GRAY));

            if (fuelOpt.isPresent()) {
                LanternFuelType fuel = fuelOpt.get();
                Text coloredFuelName = fuel.displayName().copy().setStyle(Style.EMPTY.withColor(fuel.colorRgb()));
                tooltip.add(Text.translatable("tooltip.etherloom.lantern.fuel_type", coloredFuelName).formatted(Formatting.GRAY));
                tooltip.add(Text.translatable("tooltip.etherloom.lantern.remaining", formatTicks(data.fuelTicks()))
                        .formatted(Formatting.GRAY));
                tooltip.add(fuel.effectSummary().copy().formatted(Formatting.AQUA));
            }
        }

        if (data.autoRefuel()) {
            tooltip.add(Text.translatable("tooltip.etherloom.lantern.auto_refuel_on").formatted(Formatting.GOLD));
        }

        tooltip.add(Text.translatable("tooltip.etherloom.lantern.hint_use").formatted(Formatting.DARK_GRAY));
        tooltip.add(Text.translatable("tooltip.etherloom.lantern.hint_slot").formatted(Formatting.DARK_GRAY));

        super.appendTooltip(stack, context, tooltip, type);
    }

    protected String getNoFuelTooltipKey() {
        return "tooltip.etherloom.lantern.no_fuel";
    }

    private static String formatTicks(int ticks) {
        int totalSeconds = Math.max(0, ticks / 20);
        int minutes = totalSeconds / 60;
        int seconds = totalSeconds % 60;
        return String.format("%d:%02d", minutes, seconds);
    }
}
