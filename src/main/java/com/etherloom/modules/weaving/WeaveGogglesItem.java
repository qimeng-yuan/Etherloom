package com.etherloom.modules.weaving;

import com.etherloom.core.compat.AccessoryCompat;
import com.etherloom.modules.lantern.client.LanternClientHandlers;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Equipable;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

import java.util.List;

/**
 * Headwear accessory (fits in both vanilla Helmet slot and Curios/Accessories head slots)
 * that reveals color-coded 3D woven block outlines even while not holding the {@link LawShuttleItem}.
 * Toggled at any time via the dedicated Weave Vision keybinding.
 */
public class WeaveGogglesItem extends Item implements Equipable {

    public WeaveGogglesItem(Properties properties) {
        super(properties);
    }

    @Override
    public EquipmentSlot getEquipmentSlot() {
        return EquipmentSlot.HEAD;
    }

    @Override
    public Holder<SoundEvent> getEquipSound() {
        return SoundEvents.ARMOR_EQUIP_GOLD;
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        if (player.isShiftKeyDown()) {
            if (level.isClientSide()) {
                LanternClientHandlers.openWeaveVisionScreen();
            }
            return InteractionResultHolder.sidedSuccess(player.getItemInHand(hand), level.isClientSide());
        }
        return swapWithEquipmentSlot(this, level, player, hand);
    }

    /**
     * Returns true if {@code entity} wears Weave Goggles in either the vanilla Helmet slot
     * or a Curios / Accessories headwear slot.
     */
    public static boolean isWornBy(LivingEntity entity) {
        if (entity == null) {
            return false;
        }
        if (entity.getItemBySlot(EquipmentSlot.HEAD).getItem() instanceof WeaveGogglesItem) {
            return true;
        }
        return AccessoryCompat.hasEquippedInAccessorySlot(entity, stack -> stack.getItem() instanceof WeaveGogglesItem);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("tooltip.etherloom.weave_goggles.desc").withStyle(ChatFormatting.AQUA));
        tooltip.add(Component.translatable(
                "tooltip.etherloom.weave_goggles.key",
                Component.keybind("key.etherloom.toggle_weave_vision").withStyle(ChatFormatting.YELLOW),
                Component.keybind("key.etherloom.toggle_weave_vision").withStyle(ChatFormatting.YELLOW)
        ).withStyle(ChatFormatting.GRAY));
    }
}
