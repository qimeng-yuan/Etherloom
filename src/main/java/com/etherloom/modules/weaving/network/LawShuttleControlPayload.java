package com.etherloom.modules.weaving.network;

import com.etherloom.core.ModConstants;
import com.etherloom.modules.weaving.LawShuttleItem;
import com.etherloom.modules.weaving.WeavingComponents.ShuttleConfig;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * C2S payload sent from {@code LawShuttleScreen} when the player updates mode, selected trait,
 * 3x3 area brush, or 3D weave-line overlay settings on their held {@link LawShuttleItem}.
 */
public record LawShuttleControlPayload(
        int handOrdinal,
        int mode,
        String traitId,
        boolean areaBrush3x3,
        boolean showOverlay
) implements CustomPacketPayload {

    public static final Type<LawShuttleControlPayload> TYPE = new Type<>(ModConstants.id("law_shuttle_control"));

    public static final StreamCodec<RegistryFriendlyByteBuf, LawShuttleControlPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, LawShuttleControlPayload::handOrdinal,
            ByteBufCodecs.VAR_INT, LawShuttleControlPayload::mode,
            ByteBufCodecs.stringUtf8(32), LawShuttleControlPayload::traitId,
            ByteBufCodecs.BOOL, LawShuttleControlPayload::areaBrush3x3,
            ByteBufCodecs.BOOL, LawShuttleControlPayload::showOverlay,
            LawShuttleControlPayload::new
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handleOnServer(LawShuttleControlPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (!(context.player() instanceof ServerPlayer player)) {
                return;
            }
            InteractionHand hand = payload.handOrdinal() == 1 ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
            ItemStack stack = player.getItemInHand(hand);
            if (!(stack.getItem() instanceof LawShuttleItem)) {
                // Fallback: check the other hand in case player swapped hands
                InteractionHand other = hand == InteractionHand.MAIN_HAND ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
                stack = player.getItemInHand(other);
                if (!(stack.getItem() instanceof LawShuttleItem)) {
                    return;
                }
            }
            ShuttleConfig updated = new ShuttleConfig(
                    payload.mode(),
                    payload.traitId(),
                    payload.areaBrush3x3(),
                    payload.showOverlay()
            );
            LawShuttleItem.setConfig(stack, updated);
        });
    }
}
