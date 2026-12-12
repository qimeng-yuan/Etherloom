package com.etherloom.modules.lantern.network;

import com.etherloom.core.ModConstants;
import com.etherloom.modules.lantern.menu.LanternMenu;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * S2C payload immediately synchronizing the currently inspected lantern stack
 * and feedback status to the client's open {@link LanternMenu}.
 */
public record LanternStateSyncPayload(
        int selectedIndex,
        int equippedCount,
        ItemStack lanternStack,
        String feedbackKey
) implements CustomPacketPayload {

    public static final Type<LanternStateSyncPayload> TYPE = new Type<>(ModConstants.id("lantern_state_sync"));

    public static final StreamCodec<RegistryFriendlyByteBuf, LanternStateSyncPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, LanternStateSyncPayload::selectedIndex,
            ByteBufCodecs.VAR_INT, LanternStateSyncPayload::equippedCount,
            ItemStack.OPTIONAL_STREAM_CODEC, LanternStateSyncPayload::lanternStack,
            ByteBufCodecs.STRING_UTF8, LanternStateSyncPayload::feedbackKey,
            LanternStateSyncPayload::new
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handleOnClient(LanternStateSyncPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            Player player = context.player();
            if (player != null && player.containerMenu instanceof LanternMenu menu) {
                menu.applyClientSync(
                        payload.selectedIndex(),
                        payload.equippedCount(),
                        payload.lanternStack(),
                        payload.feedbackKey()
                );
            }
        });
    }
}
