package com.etherloom.modules.lantern.item;

import com.etherloom.core.registry.EtherloomSounds;
import com.etherloom.modules.lantern.component.EtherAmalgamComponent;
import com.etherloom.modules.lantern.component.LanternComponents;
import com.etherloom.modules.lantern.component.LanternFuelComponent;
import com.etherloom.modules.lantern.component.LanternPotionComponent;
import com.etherloom.modules.lantern.component.LanternUpgradeComponent;
import com.etherloom.modules.lantern.component.LanternVerdantComponent;
import com.etherloom.modules.lantern.domain.LanternGuiController;
import com.etherloom.modules.lantern.fuel.LanternFuelRegistry;
import com.etherloom.modules.lantern.fuel.LanternFuelType;
import com.etherloom.modules.lantern.fuel.impl.VerdantDomainFuel;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.capabilities.Capabilities;

import java.util.List;
import java.util.Optional;

/**
 * Attuned Light-Domain Lantern bound to a specific {@link LanternFuelType}.
 * <ul>
 *   <li>Right-click: toggle ON / OFF</li>
 *   <li>Sneak + Right-click (or keybind V): open the standalone modern Lantern Control GUI</li>
 *   <li>Hover tooltip: strictly minimal; full details, upgrades, and tuning live inside the GUI</li>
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

    public boolean isSkyLantern() {
        return "sky".equals(boundFuelId);
    }

    public boolean isPotionLantern() {
        return "potion".equals(boundFuelId);
    }

    public boolean isVerdantLantern() {
        return "verdant".equals(boundFuelId);
    }

    public boolean hasSkyFlightModule(ItemStack stack) {
        return isSkyLantern() || (isOmniLantern() && getUpgradeData(stack).skyInstalled());
    }

    public boolean hasPotionModule(ItemStack stack) {
        return isPotionLantern() || (isOmniLantern() && getUpgradeData(stack).potionInstalled());
    }

    public boolean hasVerdantModule(ItemStack stack) {
        return isVerdantLantern() || (isOmniLantern() && getVerdantData(stack).installed());
    }

    /**
     * Passive armor granted while equipped in hand or any accessory slot:
     * +1 Armor for normal attuned lanterns, +2 Armor for Domain Lantern · Omni.
     */
    public int getArmorBonus() {
        return isOmniLantern() ? 2 : 1;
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

    public static LanternUpgradeComponent getUpgradeData(ItemStack stack) {
        return stack.getOrDefault(LanternComponents.LANTERN_UPGRADES.get(), LanternUpgradeComponent.DEFAULT);
    }

    public static void setUpgradeData(ItemStack stack, LanternUpgradeComponent component) {
        stack.set(LanternComponents.LANTERN_UPGRADES.get(), component);
    }

    public static LanternPotionComponent getPotionData(ItemStack stack) {
        return stack.getOrDefault(LanternComponents.LANTERN_POTIONS.get(), LanternPotionComponent.EMPTY);
    }

    public static void setPotionData(ItemStack stack, LanternPotionComponent component) {
        stack.set(LanternComponents.LANTERN_POTIONS.get(), component);
    }

    public static LanternVerdantComponent getVerdantData(ItemStack stack) {
        return stack.getOrDefault(LanternComponents.LANTERN_VERDANT.get(), LanternVerdantComponent.DEFAULT);
    }

    public static void setVerdantData(ItemStack stack, LanternVerdantComponent component) {
        stack.set(LanternComponents.LANTERN_VERDANT.get(), component);
    }

    public static boolean isActiveLantern(ItemStack stack) {
        return stack.getItem() instanceof DomainLanternItem && getFuelData(stack).isActive();
    }

    public static boolean isOmniEffectEnabled(ItemStack stack, String effectId) {
        return getUpgradeData(stack).isEffectEnabled(effectId);
    }

    public static ItemStack createPrefilledStack(DomainLanternItem lanternItem, boolean enabled, boolean autoRefuel) {
        ItemStack stack = new ItemStack(lanternItem);
        lanternItem.getBoundFuelType().ifPresent(fuel -> {
            if (lanternItem.isSkyLantern()) {
                setFuelData(
                        stack,
                        new LanternFuelComponent(fuel.id(), fuel.maxFuelTicks(), fuel.maxFuelTicks(), enabled, autoRefuel, List.of(), true, false, 0)
                );
                return;
            }
            if (lanternItem.isOmniLantern()) {
                // Creative Omni Lantern showcase always includes ALL effects & modules (Base 4 + Sky + Potion + Verdant)
                List<String> effects = LanternFuelRegistry.allBaseFuelIds();
                int skyCap = LanternUpgradeComponent.maxSkyFlightTicks(0);
                setFuelData(
                        stack,
                        new LanternFuelComponent(fuel.id(), fuel.maxFuelTicks(), fuel.maxFuelTicks(), enabled, autoRefuel, effects, true, false, skyCap)
                );
                setUpgradeData(
                        stack,
                        LanternUpgradeComponent.DEFAULT
                                .withSkyInstalled(true, 0)
                                .withPotionInstalled(true, 0, 0)
                );
                setPotionData(stack, LanternPotionComponent.EMPTY);
                setVerdantData(stack, LanternVerdantComponent.DEFAULT.withInstalled(true));
                return;
            }
            setFuelData(
                    stack,
                    new LanternFuelComponent(fuel.id(), fuel.maxFuelTicks(), fuel.maxFuelTicks(), enabled, autoRefuel, List.of(), true, false, 0)
            );
        });
        return stack;
    }

    @Override
    public boolean shouldCauseReequipAnimation(ItemStack oldStack, ItemStack newStack, boolean slotChanged) {
        return slotChanged || !ItemStack.isSameItem(oldStack, newStack);
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        Player player = context.getPlayer();
        ItemStack stack = context.getItemInHand();
        Level level = context.getLevel();
        if (player != null && player.isShiftKeyDown() && hasVerdantModule(stack)) {
            BlockPos pos = context.getClickedPos();
            Direction face = context.getClickedFace();
            boolean hasHandler = level.getCapability(Capabilities.ItemHandler.BLOCK, pos, face) != null
                    || level.getCapability(Capabilities.ItemHandler.BLOCK, pos, null) != null;
            if (hasHandler) {
                if (!level.isClientSide() && level instanceof ServerLevel serverLevel) {
                    if (VerdantDomainFuel.resolveContainerAt(serverLevel, pos, face) != null) {
                        String dimId = serverLevel.dimension().location().toString();
                        LanternVerdantComponent next = getVerdantData(stack).withBoundChest(dimId, pos, face);
                        setVerdantData(stack, next);
                        Component blockName = serverLevel.getBlockState(pos).getBlock().getName();
                        player.displayClientMessage(
                                Component.translatable(
                                        "message.etherloom.verdant.chest_bound",
                                        blockName, pos.getX(), pos.getY(), pos.getZ()
                                ).withStyle(ChatFormatting.GREEN),
                                true
                        );
                        serverLevel.playSound(
                                null, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5,
                                EtherloomSounds.LANTERN_TYPE_SWITCH.get(),
                                SoundSource.PLAYERS,
                                0.65f,
                                1.15f
                        );
                        serverLevel.sendParticles(
                                ParticleTypes.HAPPY_VILLAGER,
                                pos.getX() + 0.5, pos.getY() + 0.85, pos.getZ() + 0.5,
                                8, 0.35, 0.25, 0.35, 0.02
                        );
                    }
                }
                return InteractionResult.sidedSuccess(level.isClientSide());
            }
        }
        return super.useOn(context);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);

        // Sneak + Right-click opens the standalone modern Lantern Control GUI
        if (player.isShiftKeyDown()) {
            if (!level.isClientSide() && player instanceof ServerPlayer serverPlayer) {
                LanternGuiController.openForStack(serverPlayer, stack);
            }
            return InteractionResultHolder.sidedSuccess(stack, level.isClientSide());
        }

        LanternFuelComponent data = getFuelData(stack);
        if (isSkyLantern()) {
            if (!data.autoRefuel()) {
                if (!level.isClientSide()) {
                    player.displayClientMessage(
                            Component.translatable("message.etherloom.sky.need_core").withStyle(ChatFormatting.RED),
                            true
                    );
                    level.playSound(null, player.getX(), player.getY(), player.getZ(),
                            SoundEvents.LANTERN_HIT, SoundSource.PLAYERS, 0.5f, 0.7f);
                }
                return InteractionResultHolder.fail(stack);
            }
            boolean nextState = !data.enabled();
            if (!level.isClientSide()) {
                LanternUpgradeComponent u = getUpgradeData(stack);
                int cap = u.isSkyPermanent() ? 4_800 : LanternUpgradeComponent.maxSkyFlightTicks(u.skyLevel());
                int ticks = u.isSkyPermanent() ? cap : data.fuelTicks();
                setFuelData(stack, data.withSkyState(ticks, cap, nextState));
                level.playSound(
                        null, player.getX(), player.getY(), player.getZ(),
                        nextState ? EtherloomSounds.LANTERN_IGNITE.get() : EtherloomSounds.LANTERN_EXTINGUISH.get(),
                        SoundSource.PLAYERS,
                        0.75f,
                        nextState ? 1.08f : 1.0f
                );
                String key = nextState ? "message.etherloom.lantern.enabled" : "message.etherloom.lantern.disabled";
                player.displayClientMessage(
                        Component.translatable(key).withStyle(nextState ? ChatFormatting.AQUA : ChatFormatting.GRAY),
                        true
                );
            }
            return InteractionResultHolder.sidedSuccess(stack, level.isClientSide());
        }

        boolean omniHasSky = isOmniLantern() && getUpgradeData(stack).skyInstalled();
        if (!data.hasFuel() && !omniHasSky) {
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
            setFuelData(stack, omniHasSky ? data.withEnabledForce(nextState) : data.withEnabled(nextState));
            level.playSound(
                    null, player.getX(), player.getY(), player.getZ(),
                    nextState ? EtherloomSounds.LANTERN_IGNITE.get() : EtherloomSounds.LANTERN_EXTINGUISH.get(),
                    SoundSource.PLAYERS,
                    0.75f,
                    nextState ? 1.02f : 1.0f
            );
            String key = nextState ? "message.etherloom.lantern.enabled" : "message.etherloom.lantern.disabled";
            player.displayClientMessage(
                    Component.translatable(key).withStyle(nextState ? ChatFormatting.GOLD : ChatFormatting.GRAY),
                    true
            );
        }

        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide());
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
     * Strict rule: Omni Lantern accepts Ether Amalgam ONLY when empty OR when adding an
     * amalgam with the exact same effect set (must clear fuel before switching effects).
     */
    public boolean canAcceptOmniFuel(LanternFuelComponent current, EtherAmalgamComponent amalgam, int maxFuelTicks) {
        if (!isOmniLantern() || !amalgam.isValid()) {
            return false;
        }
        if (!current.hasFuel()) {
            return true;
        }
        return current.activeEffects().equals(amalgam.effects()) && current.fuelTicks() < maxFuelTicks;
    }

    @Override
    public boolean isBarVisible(ItemStack stack) {
        LanternFuelComponent data = getFuelData(stack);
        if (isSkyLantern()) {
            return data.autoRefuel() && (data.fuelTicks() > 0 || getUpgradeData(stack).isSkyPermanent());
        }
        return data.hasFuel();
    }

    @Override
    public int getBarWidth(ItemStack stack) {
        if (isSkyLantern() && getUpgradeData(stack).isSkyPermanent()) {
            return 13;
        }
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
        LanternFuelComponent data = getFuelData(stack);
        if (isSkyLantern()) {
            return (data.enabled() && data.autoRefuel() && (data.fuelTicks() > 0 || getUpgradeData(stack).isSkyPermanent()))
                    || super.isFoil(stack);
        }
        if (isOmniLantern() && getUpgradeData(stack).skyInstalled() && data.enabled()) {
            return true;
        }
        return data.isActive() || super.isFoil(stack);
    }

    /**
     * Minimal hover tooltip: displays only status + remaining time, compact Omni tags,
     * upgrade badges, and a single-line hint to open the standalone GUI.
     */
    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        LanternFuelComponent data = getFuelData(stack);

        if (isSkyLantern()) {
            LanternUpgradeComponent upgrades = getUpgradeData(stack);
            if (!data.autoRefuel()) {
                tooltip.add(Component.translatable("tooltip.etherloom.sky.no_core").withStyle(ChatFormatting.RED));
            } else if (upgrades.isSkyPermanent()) {
                MutableComponent line = data.enabled()
                        ? Component.literal("● ").withStyle(ChatFormatting.AQUA)
                                .append(Component.translatable("tooltip.etherloom.lantern.state_on").withStyle(ChatFormatting.AQUA))
                        : Component.literal("○ ").withStyle(ChatFormatting.GRAY)
                                .append(Component.translatable("tooltip.etherloom.lantern.state_off").withStyle(ChatFormatting.GRAY));
                line.append(Component.literal(" · ").withStyle(ChatFormatting.DARK_GRAY))
                        .append(Component.translatable("tooltip.etherloom.sky.permanent").withStyle(ChatFormatting.AQUA));
                tooltip.add(line);
            } else {
                int cap = LanternUpgradeComponent.maxSkyFlightTicks(upgrades.skyLevel());
                MutableComponent line = data.enabled()
                        ? Component.literal("● ").withStyle(ChatFormatting.GREEN)
                                .append(Component.translatable("tooltip.etherloom.lantern.state_on").withStyle(ChatFormatting.GREEN))
                        : Component.literal("○ ").withStyle(ChatFormatting.GRAY)
                                .append(Component.translatable("tooltip.etherloom.lantern.state_off").withStyle(ChatFormatting.GRAY));
                line.append(Component.literal(" · " + formatSeconds(data.fuelTicks()) + " / " + formatSeconds(cap))
                        .withStyle(ChatFormatting.GRAY));
                tooltip.add(line);
            }

            if (data.autoRefuel()) {
                tooltip.add(Component.translatable("tooltip.etherloom.sky.core_installed").withStyle(ChatFormatting.AQUA));
            }
            if (data.backpackLink()) {
                tooltip.add(Component.translatable("tooltip.etherloom.lantern.backpack_linked").withStyle(ChatFormatting.GOLD));
            }
            tooltip.add(Component.translatable("tooltip.etherloom.lantern.armor_bonus", getArmorBonus()).withStyle(ChatFormatting.BLUE));
            Component toggleKey = Component.keybind("key.etherloom.toggle_lantern").withStyle(ChatFormatting.GRAY);
            Component openKey = Component.keybind("key.etherloom.open_lantern_gui").withStyle(ChatFormatting.GRAY);
            tooltip.add(Component.translatable("tooltip.etherloom.lantern.open_gui_hint", toggleKey, openKey).withStyle(ChatFormatting.DARK_GRAY));
            super.appendHoverText(stack, context, tooltip, flag);
            return;
        }

        LanternUpgradeComponent upgrades = getUpgradeData(stack);
        LanternVerdantComponent verdant = getVerdantData(stack);
        boolean omniHasSky = isOmniLantern() && upgrades.skyInstalled();
        boolean omniHasPotion = isOmniLantern() && upgrades.potionInstalled();
        boolean omniHasVerdant = isOmniLantern() && verdant.installed();

        if (!data.hasFuel()) {
            if (omniHasSky) {
                MutableComponent line = data.enabled()
                        ? Component.literal("● ").withStyle(ChatFormatting.AQUA)
                                .append(Component.translatable("tooltip.etherloom.lantern.state_on").withStyle(ChatFormatting.AQUA))
                        : Component.literal("○ ").withStyle(ChatFormatting.GRAY)
                                .append(Component.translatable("tooltip.etherloom.lantern.state_off").withStyle(ChatFormatting.GRAY));
                String skyText = upgrades.isSkyPermanent()
                        ? Component.translatable("tooltip.etherloom.sky.permanent").getString()
                        : formatSeconds(data.skyTicks()) + " / " + formatSeconds(LanternUpgradeComponent.maxSkyFlightTicks(upgrades.skyLevel()));
                line.append(Component.literal(" · " + skyText).withStyle(ChatFormatting.GRAY));
                tooltip.add(line);
            } else {
                tooltip.add(Component.translatable("tooltip.etherloom.lantern.compact_empty").withStyle(ChatFormatting.DARK_GRAY));
            }
        } else {
            MutableComponent line = data.enabled()
                    ? Component.literal("● ").withStyle(ChatFormatting.GREEN)
                            .append(Component.translatable("tooltip.etherloom.lantern.state_on").withStyle(ChatFormatting.GREEN))
                    : Component.literal("○ ").withStyle(ChatFormatting.GRAY)
                            .append(Component.translatable("tooltip.etherloom.lantern.state_off").withStyle(ChatFormatting.GRAY));
            line.append(Component.literal(" · " + formatTicks(data.fuelTicks())).withStyle(ChatFormatting.GRAY));
            tooltip.add(line);
        }

        if (isPotionLantern()) {
            LanternPotionComponent potions = getPotionData(stack);
            int pCount = potions.playerPotions().size();
            int eCount = potions.enemyPotions().size();
            if (pCount > 0 || eCount > 0) {
                tooltip.add(Component.translatable("tooltip.etherloom.potion.loaded_counts", pCount, eCount)
                        .withStyle(ChatFormatting.LIGHT_PURPLE));
            }
        }

        if (isVerdantLantern() && verdant.hasBoundChest()) {
            BlockPos bp = verdant.boundPos();
            tooltip.add(Component.translatable("tooltip.etherloom.verdant.bound_chest", bp.getX(), bp.getY(), bp.getZ())
                    .withStyle(ChatFormatting.GREEN));
        }

        if (isOmniLantern() && ((data.hasFuel() && !data.activeEffects().isEmpty()) || omniHasSky || omniHasPotion || omniHasVerdant)) {
            MutableComponent compactEffects = Component.empty();
            int appended = 0;
            if (data.hasFuel()) {
                for (String effId : data.activeEffects()) {
                    Optional<LanternFuelType> subOpt = LanternFuelRegistry.findById(effId);
                    if (subOpt.isEmpty()) {
                        continue;
                    }
                    LanternFuelType sub = subOpt.get();
                    if (appended++ > 0) {
                        compactEffects.append(Component.literal(" / ").withStyle(ChatFormatting.DARK_GRAY));
                    }
                    boolean enabled = upgrades.isEffectEnabled(effId);
                    Style style = enabled
                            ? Style.EMPTY.withColor(sub.colorRgb())
                            : Style.EMPTY.withColor(ChatFormatting.DARK_GRAY).withStrikethrough(true);
                    compactEffects.append(sub.shortName().copy().withStyle(style));
                }
            }
            if (omniHasSky) {
                Optional<LanternFuelType> skyOpt = LanternFuelRegistry.findById("sky");
                if (skyOpt.isPresent()) {
                    LanternFuelType sky = skyOpt.get();
                    if (appended++ > 0) {
                        compactEffects.append(Component.literal(" / ").withStyle(ChatFormatting.DARK_GRAY));
                    }
                    boolean enabled = upgrades.isEffectEnabled("sky");
                    Style style = enabled
                            ? Style.EMPTY.withColor(sky.colorRgb())
                            : Style.EMPTY.withColor(ChatFormatting.DARK_GRAY).withStrikethrough(true);
                    compactEffects.append(sky.shortName().copy().withStyle(style));
                }
            }
            if (omniHasPotion) {
                Optional<LanternFuelType> potOpt = LanternFuelRegistry.findById("potion");
                if (potOpt.isPresent()) {
                    LanternFuelType pot = potOpt.get();
                    LanternPotionComponent potions = getPotionData(stack);
                    if (appended > 0) {
                        compactEffects.append(Component.literal(" / ").withStyle(ChatFormatting.DARK_GRAY));
                    }
                    boolean enabled = potions.playerModuleEnabled() || (upgrades.isPotionEnemyUnlocked() && potions.enemyModuleEnabled());
                    Style style = enabled
                            ? Style.EMPTY.withColor(pot.colorRgb())
                            : Style.EMPTY.withColor(ChatFormatting.DARK_GRAY).withStrikethrough(true);
                    compactEffects.append(pot.shortName().copy().withStyle(style));
                    appended++;
                }
            }
            if (omniHasVerdant) {
                Optional<LanternFuelType> verdOpt = LanternFuelRegistry.findById("verdant");
                if (verdOpt.isPresent()) {
                    LanternFuelType verd = verdOpt.get();
                    if (appended > 0) {
                        compactEffects.append(Component.literal(" / ").withStyle(ChatFormatting.DARK_GRAY));
                    }
                    boolean enabled = upgrades.isEffectEnabled("verdant") && verdant.hasAnyFeatureEnabled();
                    Style style = enabled
                            ? Style.EMPTY.withColor(verd.colorRgb())
                            : Style.EMPTY.withColor(ChatFormatting.DARK_GRAY).withStrikethrough(true);
                    compactEffects.append(verd.shortName().copy().withStyle(style));
                }
            }
            tooltip.add(Component.translatable("tooltip.etherloom.omni_lantern.loaded_effects", compactEffects)
                    .withStyle(ChatFormatting.GRAY));
        }

        if (data.autoRefuel()) {
            tooltip.add(Component.translatable("tooltip.etherloom.lantern.compact_auto").withStyle(ChatFormatting.GOLD));
        }
        if (data.backpackLink()) {
            tooltip.add(Component.translatable("tooltip.etherloom.lantern.backpack_linked").withStyle(ChatFormatting.GOLD));
        }

        tooltip.add(Component.translatable("tooltip.etherloom.lantern.armor_bonus", getArmorBonus()).withStyle(ChatFormatting.BLUE));

        Component toggleKey = Component.keybind("key.etherloom.toggle_lantern").withStyle(ChatFormatting.GRAY);
        Component openKey = Component.keybind("key.etherloom.open_lantern_gui").withStyle(ChatFormatting.GRAY);
        tooltip.add(Component.translatable("tooltip.etherloom.lantern.open_gui_hint", toggleKey, openKey).withStyle(ChatFormatting.DARK_GRAY));
        super.appendHoverText(stack, context, tooltip, flag);
    }

    public static String formatTicks(int ticks) {
        int totalSeconds = Math.max(0, ticks / 20);
        int minutes = totalSeconds / 60;
        int seconds = totalSeconds % 60;
        return String.format("%d:%02d", minutes, seconds);
    }

    public static String formatSeconds(int ticks) {
        int totalSeconds = Math.max(0, (ticks + 19) / 20);
        return totalSeconds + "s";
    }
}
