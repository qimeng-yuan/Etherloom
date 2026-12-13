package com.etherloom.modules.lantern.network;

import com.etherloom.core.ModConstants;
import com.etherloom.modules.lantern.client.LanternClientHandlers;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * S2C payload triggering the iconic Totem-of-Undying screen pop-up animation rendered
 * with the player's own {@code SoulstoneCharmItem} texture.
 */
public record SoulstoneCharmActivatePayload(ItemStack charmStack) implements CustomPacketPayload {

    public static final Type<SoulstoneCharmActivatePayload> TYPE = new Type<>(ModConstants.id("soulstone_charm_activate"));

    public static final StreamCodec<RegistryFriendlyByteBuf, SoulstoneCharmActivatePayload> STREAM_CODEC = StreamCodec.composite(
            ItemStack.OPTIONAL_STREAM_CODEC, SoulstoneCharmActivatePayload::charmStack,
            SoulstoneCharmActivatePayload::new
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handleOnClient(SoulstoneCharmActivatePayload payload, IPayloadContext context) {
        context.enqueueWork(() -> LanternClientHandlers.handleSoulstoneCharmActivate(payload));
    }
}
