package com.etherloom.modules.weaving;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.FishingRodItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

import java.util.List;

/**
 * Emerald Fishing Rod (128 durability):
 * <ul>
 *   <li>20% shorter fishing wait time (stacks with Lure)</li>
 *   <li>+20% chance to catch rare treasure loot (stacks with Luck of the Sea)</li>
 *   <li>Supports all vanilla fishing rod enchantments and inherits enchantments from the input rod</li>
 * </ul>
 */
public class EmeraldFishingRodItem extends FishingRodItem {

    public static final String EMERALD_ROD_HOOK_TAG = "EtherloomEmeraldRod";

    public EmeraldFishingRodItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        boolean wasFishing = player.fishing != null;
        InteractionResultHolder<ItemStack> result = super.use(level, player, hand);
        if (!wasFishing && !level.isClientSide() && player.fishing != null) {
            player.fishing.getPersistentData().putBoolean(EMERALD_ROD_HOOK_TAG, true);
        }
        return result;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("tooltip.etherloom.emerald_fishing_rod.desc").withStyle(ChatFormatting.GREEN));
    }
}
