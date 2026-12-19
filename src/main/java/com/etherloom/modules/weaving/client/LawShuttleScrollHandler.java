package com.etherloom.modules.weaving.client;

import com.etherloom.core.ModConstants;
import com.etherloom.core.registry.EtherloomSounds;
import com.etherloom.modules.lantern.network.LanternNetwork;
import com.etherloom.modules.weaving.LawShuttleItem;
import com.etherloom.modules.weaving.LawTrait;
import com.etherloom.modules.weaving.WeavingComponents.ShuttleConfig;
import com.etherloom.modules.weaving.network.LawShuttleControlPayload;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Handles modifier + mouse-wheel hotkeys while holding a {@link LawShuttleItem}:
 * <ul>
 *   <li>{@code Ctrl + Scroll}: Cycles through the player's customized quick-select Law wheel.</li>
 *   <li>{@code Shift + Scroll}: Cycles Shuttle modes (Weave / Extract / Strip).</li>
 * </ul>
 */
@Mod.EventBusSubscriber(modid = ModConstants.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class LawShuttleScrollHandler {

    private LawShuttleScrollHandler() {
    }

    @SubscribeEvent
    public static void onMouseScroll(InputEvent.MouseScrollingEvent event) {
        double delta = event.getScrollDelta();
        if (delta == 0.0) {
            return;
        }
        boolean ctrl = Screen.hasControlDown();
        boolean shift = Screen.hasShiftDown();
        if (!ctrl && !shift) {
            return;
        }

        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.screen != null) {
            return;
        }

        InteractionHand hand = null;
        ItemStack shuttle = player.getMainHandItem();
        if (shuttle.getItem() instanceof LawShuttleItem) {
            hand = InteractionHand.MAIN_HAND;
        } else {
            shuttle = player.getOffhandItem();
            if (shuttle.getItem() instanceof LawShuttleItem) {
                hand = InteractionHand.OFF_HAND;
            }
        }
        if (hand == null) {
            return;
        }

        int step = delta > 0.0 ? -1 : 1;
        ShuttleConfig cur = LawShuttleItem.getConfig(shuttle);
        ShuttleConfig updated;

        if (ctrl) {
            updated = cur.cycleSelectedTrait(step);
            if (updated.mode() == ShuttleConfig.MODE_STRIP) {
                updated = updated.withMode(ShuttleConfig.MODE_WEAVE);
            }
            LawTrait chosen = updated.selectedTrait();
            mc.getSoundManager().play(SimpleSoundInstance.forUI(EtherloomSounds.UI_CLICK.get(), 1.18f, 0.42f));
            player.displayClientMessage(
                    Component.translatable("message.etherloom.weaving.trait_switched", chosen.displayName())
                            .withStyle(Style.EMPTY.withColor(chosen.colorRgb())),
                    true
            );
        } else {
            updated = cur.cycleMode(step);
            mc.getSoundManager().play(SimpleSoundInstance.forUI(EtherloomSounds.UI_CLICK.get(), 1.04f, 0.42f));
            player.displayClientMessage(
                    Component.translatable("message.etherloom.weaving.mode_switched",
                                    LawShuttleItem.modeDisplayName(updated.mode()))
                            .withStyle(ChatFormatting.AQUA),
                    true
            );
        }

        LawShuttleItem.setConfig(shuttle, updated);
        LanternNetwork.sendToServer(new LawShuttleControlPayload(
                hand.ordinal(),
                updated.mode(),
                updated.selectedTraitId(),
                updated.areaBrush3x3(),
                updated.showOverlay(),
                updated.quickSelectMask()
        ));
        event.setCanceled(true);
    }
}
