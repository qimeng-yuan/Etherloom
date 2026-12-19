package com.etherloom.core.network;

import com.etherloom.core.ModConstants;
import com.etherloom.modules.lantern.client.LanternClientHandlers;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * S2C payload delivering personal {@code /etherloom ui ...} command operations directly to the
 * executing player's client without modifying any other player's local preferences.
 */
public record ClientPreferenceCommandPayload(
        byte action,
        int arg1,
        int arg2,
        boolean flag,
        String text
) implements CustomPacketPayload {

    public static final byte ACTION_QUERY_THEME = 1;
    public static final byte ACTION_SET_THEME = 2;
    public static final byte ACTION_FLIGHT_HUD_POS = 3;
    public static final byte ACTION_FLIGHT_HUD_SCALE = 4;
    public static final byte ACTION_FLIGHT_HUD_RESET = 5;
    public static final byte ACTION_WEAVE_HUD_ENABLED = 6;
    public static final byte ACTION_WEAVE_HUD_POS = 7;
    public static final byte ACTION_WEAVE_HUD_SCALE = 8;
    public static final byte ACTION_WEAVE_HUD_RESET = 9;
    public static final byte ACTION_WEAVE_VISION_ENABLED = 10;
    public static final byte ACTION_WEAVE_VISION_MASK = 11;
    public static final byte ACTION_RESET_ALL = 12;

    public static final Type<ClientPreferenceCommandPayload> TYPE =
            new Type<>(ModConstants.id("client_pref_cmd"));

    public static final StreamCodec<RegistryFriendlyByteBuf, ClientPreferenceCommandPayload> STREAM_CODEC =
            StreamCodec.composite(
                    ByteBufCodecs.BYTE, ClientPreferenceCommandPayload::action,
                    ByteBufCodecs.VAR_INT, ClientPreferenceCommandPayload::arg1,
                    ByteBufCodecs.VAR_INT, ClientPreferenceCommandPayload::arg2,
                    ByteBufCodecs.BOOL, ClientPreferenceCommandPayload::flag,
                    ByteBufCodecs.STRING_UTF8, ClientPreferenceCommandPayload::text,
                    ClientPreferenceCommandPayload::new
            );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handleOnClient(ClientPreferenceCommandPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> LanternClientHandlers.handleClientPreferenceCommand(payload));
    }
}
