package com.etherloom.modules.lantern.item;

import com.etherloom.modules.lantern.component.EtherAmalgamComponent;
import com.etherloom.modules.lantern.component.LanternComponents;
import com.etherloom.modules.lantern.component.LanternFuelComponent;
import com.etherloom.modules.lantern.fuel.LanternFuelRegistry;
import com.etherloom.modules.lantern.fuel.LanternFuelType;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

import java.util.List;
import java.util.Optional;

/**
 * Attuned Light-Domain Lantern bound to a specific {@link LanternFuelType}.
 * <p>
 * Refueling methods:
 * <ul>
 *   <li>Crafting table fueling ({@code LanternFuelingRecipe})</li>
 *   <li>Sneak + Right-click quick refueling from inventory/offhand</li>
 *   <li>Automatic refueling when upgraded with an {@code AutoRefuelCoreItem}</li>
 * </ul>
 */
public class DomainLanternItem extends Item {

    private final String boundFuelId;

    public DomainLanternItem(String boundFuelId, Properties properties) {
        super(properties);
        this.boundFuelId = boundFuelId;
    }

    public String getBoundFuelId() {
        return boundFuelId;
    }

    public boolean isOmniLantern() {
        return "omni".equals(boundFuelId);
    }

    public Optional<LanternFuelType> getBoundFuelType() {
        return LanternFuelRegistry.findById(boundFuelId);
    }

    public boolean supportsFuel(LanternFuelType fuelType) {
        return boundFuelId.equals(fuelType.id());
    }

    public static LanternFuelComponent getFuelData(ItemStack stack) {
        return stack.getOrDefault(LanternComponents.LANTERN_FUEL.get(), LanternFuelComponent.EMPTY);
    }

    public static void setFuelData(ItemStack stack, LanternFuelComponent component) {
        stack.set(LanternComponents.LANTERN_FUEL.get(), component);
    }

    public static boolean isActiveLantern(ItemStack stack) {
        return stack.getItem() instanceof DomainLanternItem && getFuelData(stack).isActive();
    }

    /**
     * Builds a pre-filled stack of a standard attuned lantern (e.g. for Creative Mode tabs).
     */
    public static ItemStack createPrefilledStack(DomainLanternItem lanternItem, boolean enabled, boolean autoRefuel) {
        ItemStack stack = new ItemStack(lanternItem);
        lanternItem.getBoundFuelType().ifPresent(fuel -> {
            List<String> effects = lanternItem.isOmniLantern() ? LanternFuelRegistry.allBaseFuelIds() : List.of();
            setFuelData(
                    stack,
                    new LanternFuelComponent(fuel.id(), fuel.maxFuelTicks(), fuel.maxFuelTicks(), enabled, autoRefuel, effects)
            );
        });
        return stack;
    }

    @Override
    public boolean shouldCauseReequipAnimation(ItemStack oldStack, ItemStack newStack, boolean slotChanged) {
        return slotChanged || !ItemStack.isSameItem(oldStack, newStack);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);

        if (player.isShiftKeyDown()) {
            boolean refueled = tryQuickRefuelFromInventory(level, player, stack, hand);
            if (refueled) {
                return InteractionResultHolder.sidedSuccess(stack, level.isClientSide());
            }
        }

        LanternFuelComponent data = getFuelData(stack);
        if (!data.hasFuel()) {
            if (!level.isClientSide()) {
                Component fuelName = getBoundFuelType()
                        .map(LanternFuelType::displayName)
                        .orElse(Component.literal(boundFuelId));
                player.displayClientMessage(
                        Component.translatable("message.etherloom.lantern.empty_typed", fuelName).withStyle(ChatFormatting.GRAY),
                        true
                );
                level.playSound(null, player.getX(), player.getY(), player.getZ(),
                        SoundEvents.LANTERN_HIT, SoundSource.PLAYERS, 0.5f, 0.7f);
            }
            return InteractionResultHolder.fail(stack);
        }

        boolean nextState = !data.enabled();
        if (!level.isClientSide()) {
            setFuelData(stack, data.withEnabled(nextState));
            level.playSound(
                    null, player.getX(), player.getY(), player.getZ(),
                    nextState ? SoundEvents.FLINTANDSTEEL_USE : SoundEvents.FIRE_EXTINGUISH,
                    SoundSource.PLAYERS,
                    0.7f,
                    nextState ? 1.15f : 1.0f
            );
            String key = nextState ? "message.etherloom.lantern.enabled" : "message.etherloom.lantern.disabled";
            player.displayClientMessage(
                    Component.translatable(key).withStyle(nextState ? ChatFormatting.GOLD : ChatFormatting.GRAY),
                    true
            );
        }

        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide());
    }

    private boolean tryQuickRefuelFromInventory(Level level, Player player, ItemStack lanternStack, InteractionHand hand) {
        LanternFuelComponent current = getFuelData(lanternStack);

        InteractionHand otherHand = hand == InteractionHand.MAIN_HAND ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
        ItemStack otherHandStack = player.getItemInHand(otherHand);
        if (tryConsumeFuelStack(level, player, lanternStack, current, otherHandStack)) {
            return true;
        }

        for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
            ItemStack invStack = player.getInventory().getItem(i);
            if (invStack == lanternStack) {
                continue;
            }
            if (tryConsumeFuelStack(level, player, lanternStack, current, invStack)) {
                return true;
            }
        }
        return false;
    }

    private boolean tryConsumeFuelStack(
            Level level,
            Player player,
            ItemStack lanternStack,
            LanternFuelComponent current,
            ItemStack candidate
    ) {
        Optional<LanternFuelType> optionalFuel = LanternFuelRegistry.findByIngredient(candidate);
        if (optionalFuel.isEmpty()) {
            return false;
        }

        LanternFuelType fuel = optionalFuel.get();
        if (!supportsFuel(fuel)) {
            return false;
        }

        LanternFuelComponent updated;
        if (isOmniLantern()) {
            EtherAmalgamComponent amalgam = EtherAmalgamItem.getAmalgamData(candidate);
            if (!canAcceptOmniFuel(current, amalgam, fuel.maxFuelTicks())) {
                return false;
            }
            updated = current.addOmniFuel(amalgam.effects(), amalgam.burnTicks(), fuel.maxFuelTicks());
        } else {
            if (!canAcceptFuel(current, fuel)) {
                return false;
            }
            updated = current.addFuel(fuel.id(), fuel.ticksPerIngredient(), fuel.maxFuelTicks());
        }

        if (!level.isClientSide()) {
            setFuelData(lanternStack, updated);
            if (!player.getAbilities().instabuild) {
                candidate.shrink(1);
            }
            level.playSound(
                    null, player.getX(), player.getY(), player.getZ(),
                    SoundEvents.BUNDLE_INSERT,
                    SoundSource.PLAYERS,
                    0.8f,
                    1.1f
            );
            player.displayClientMessage(
                    Component.translatable("message.etherloom.lantern.refueled", fuel.displayName())
                            .withStyle(Style.EMPTY.withColor(fuel.colorRgb())),
                    true
            );
        }
        return true;
    }

    public boolean canAcceptFuel(LanternFuelComponent current, LanternFuelType incoming) {
        if (!supportsFuel(incoming) || incoming.isOmniOnly()) {
            return false;
        }
        if (!current.hasFuel()) {
            return true;
        }
        return current.fuelTicks() < incoming.maxFuelTicks();
    }

    /**
     * Allows refueling an Omni Lantern with a valid Ether Amalgam if empty,
     * topping up an identical effect combination when not full, or switching to a new
     * effect combination whenever the lantern is extinguished.
     */
    public boolean canAcceptOmniFuel(LanternFuelComponent current, EtherAmalgamComponent amalgam, int maxFuelTicks) {
        if (!isOmniLantern() || !amalgam.isValid()) {
            return false;
        }
        if (!current.hasFuel()) {
            return true;
        }
        if (current.activeEffects().equals(amalgam.effects())) {
            return current.fuelTicks() < maxFuelTicks;
        }
        return !current.enabled();
    }

    @Override
    public boolean isBarVisible(ItemStack stack) {
        return getFuelData(stack).hasFuel();
    }

    @Override
    public int getBarWidth(ItemStack stack) {
        LanternFuelComponent data = getFuelData(stack);
        return Math.round(data.fuelRatio() * 13.0f);
    }

    @Override
    public int getBarColor(ItemStack stack) {
        return getBoundFuelType()
                .map(LanternFuelType::colorRgb)
                .orElse(0xFFFFFF);
    }

    @Override
    public boolean isFoil(ItemStack stack) {
        return getFuelData(stack).isActive() || super.isFoil(stack);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        LanternFuelComponent data = getFuelData(stack);
        Optional<LanternFuelType> fuelOpt = getBoundFuelType();

        if (!data.hasFuel()) {
            tooltip.add(Component.translatable("tooltip.etherloom.lantern.no_fuel").withStyle(ChatFormatting.DARK_GRAY));
        } else {
            Component statusText = data.enabled()
                    ? Component.translatable("tooltip.etherloom.lantern.state_on").withStyle(ChatFormatting.GREEN)
                    : Component.translatable("tooltip.etherloom.lantern.state_off").withStyle(ChatFormatting.GRAY);
            tooltip.add(Component.translatable("tooltip.etherloom.lantern.state", statusText).withStyle(ChatFormatting.GRAY));
            tooltip.add(Component.translatable("tooltip.etherloom.lantern.remaining", formatTicks(data.fuelTicks()))
                    .withStyle(ChatFormatting.GRAY));
        }

        if (fuelOpt.isPresent()) {
            LanternFuelType fuel = fuelOpt.get();
            Component coloredFuelName = fuel.displayName().copy().withStyle(Style.EMPTY.withColor(fuel.colorRgb()));
            tooltip.add(Component.translatable("tooltip.etherloom.lantern.fuel_type", coloredFuelName).withStyle(ChatFormatting.GRAY));

            if (isOmniLantern()) {
                appendOmniEffectTooltips(data, tooltip);
            } else {
                tooltip.add(fuel.effectSummary().copy().withStyle(ChatFormatting.AQUA));
            }
        }

        if (data.autoRefuel()) {
            tooltip.add(Component.translatable("tooltip.etherloom.lantern.auto_refuel_on").withStyle(ChatFormatting.GOLD));
        }

        tooltip.add(Component.translatable("tooltip.etherloom.lantern.hint_use").withStyle(ChatFormatting.DARK_GRAY));
        tooltip.add(Component.translatable("tooltip.etherloom.lantern.hint_slot").withStyle(ChatFormatting.DARK_GRAY));

        super.appendHoverText(stack, context, tooltip, flag);
    }

    private static void appendOmniEffectTooltips(LanternFuelComponent data, List<Component> tooltip) {
        if (!data.hasFuel() || data.activeEffects().isEmpty()) {
            tooltip.add(Component.translatable("tooltip.etherloom.omni_lantern.dynamic_hint").withStyle(ChatFormatting.AQUA));
            return;
        }

        MutableComponent activeNames = Component.empty();
        for (int i = 0; i < data.activeEffects().size(); i++) {
            String effectId = data.activeEffects().get(i);
            Optional<LanternFuelType> subFuelOpt = LanternFuelRegistry.findById(effectId);
            if (subFuelOpt.isEmpty()) {
                continue;
            }
            LanternFuelType subFuel = subFuelOpt.get();
            if (i > 0) {
                activeNames.append(Component.literal(" / ").withStyle(ChatFormatting.DARK_GRAY));
            }
            activeNames.append(subFuel.shortName().copy().withStyle(Style.EMPTY.withColor(subFuel.colorRgb())));
        }

        tooltip.add(Component.translatable("tooltip.etherloom.omni_lantern.loaded_effects", activeNames)
                .withStyle(ChatFormatting.GRAY));

        for (String effectId : data.activeEffects()) {
            LanternFuelRegistry.findById(effectId)
                    .ifPresent(subFuel -> tooltip.add(
                            Component.literal("• ").withStyle(Style.EMPTY.withColor(subFuel.colorRgb()))
                                    .append(subFuel.effectSummary().copy().withStyle(ChatFormatting.AQUA))
                    ));
        }
    }

    public static String formatTicks(int ticks) {
        int totalSeconds = Math.max(0, ticks / 20);
        int minutes = totalSeconds / 60;
        int seconds = totalSeconds % 60;
        return String.format("%d:%02d", minutes, seconds);
    }
}
