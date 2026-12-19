package com.etherloom.modules.weaving.network;

import com.etherloom.modules.weaving.LawShuttleItem;
import com.etherloom.modules.weaving.WeavingComponents.ShuttleConfig;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

public record LawShuttleControlPayload(
        int handOrdinal,
        int mode,
        String traitId,
        boolean areaBrush3x3,
        boolean showOverlay,
        int quickSelectMask
) {

    public static void encode(LawShuttleControlPayload msg, FriendlyByteBuf buf) {
        buf.writeVarInt(msg.handOrdinal());
        buf.writeVarInt(msg.mode());
        buf.writeUtf(msg.traitId() == null ? "" : msg.traitId(), 32);
        buf.writeBoolean(msg.areaBrush3x3());
        buf.writeBoolean(msg.showOverlay());
        buf.writeVarInt(msg.quickSelectMask());
    }

    public static LawShuttleControlPayload decode(FriendlyByteBuf buf) {
        return new LawShuttleControlPayload(
                buf.readVarInt(),
                buf.readVarInt(),
                buf.readUtf(32),
                buf.readBoolean(),
                buf.readBoolean(),
                buf.readVarInt()
        );
    }

    public static void handle(LawShuttleControlPayload payload, Supplier<NetworkEvent.Context> ctxSupplier) {
        NetworkEvent.Context ctx = ctxSupplier.get();
        ctx.enqueueWork(() -> {
            ServerPlayer player = ctx.getSender();
            if (player == null) {
                return;
            }
            InteractionHand hand = payload.handOrdinal() == 1 ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
            ItemStack stack = player.getItemInHand(hand);
            if (!(stack.getItem() instanceof LawShuttleItem)) {
                InteractionHand other = hand == InteractionHand.MAIN_HAND ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
                stack = player.getItemInHand(other);
                if (!(stack.getItem() instanceof LawShuttleItem)) {
                    return;
                }
            }
            boolean backpackLinked = LawShuttleItem.getConfig(stack).backpackLinked();
            ShuttleConfig updated = new ShuttleConfig(
                    payload.mode(),
                    payload.traitId(),
                    payload.areaBrush3x3(),
                    payload.showOverlay(),
                    backpackLinked,
                    payload.quickSelectMask()
            );
            LawShuttleItem.setConfig(stack, updated);
        });
        ctx.setPacketHandled(true);
    }
}
