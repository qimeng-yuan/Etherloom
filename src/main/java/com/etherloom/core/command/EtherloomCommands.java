package com.etherloom.core.command;

import com.etherloom.core.config.EtherloomConfig;
import com.etherloom.core.network.ClientPreferenceCommandPayload;
import com.etherloom.core.network.ServerConfigSyncPayload;
import com.etherloom.modules.weaving.LawTrait;
import com.etherloom.modules.weaving.LawWeaveManager;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.BoolArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Registers the {@code /etherloom} command suite:
 * <ul>
 *   <li>{@code /etherloom config ...} (OP level 2): live server gameplay config query/edit/reset with automatic sync.</li>
 *   <li>{@code /etherloom ui ...} (all players): personal client theme, HUD, and weave vision shortcuts.</li>
 * </ul>
 */
public final class EtherloomCommands {

    private EtherloomCommands() {
    }

    public static void initialize(IEventBus gameEventBus) {
        gameEventBus.addListener(RegisterCommandsEvent.class, event -> register(event.getDispatcher()));
        gameEventBus.addListener(PlayerEvent.PlayerLoggedInEvent.class, event -> {
            if (event.getEntity() instanceof ServerPlayer serverPlayer) {
                ServerConfigSyncPayload.sendToPlayer(serverPlayer);
            }
        });
    }

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("etherloom")
                .then(Commands.literal("config")
                        .requires(src -> src.hasPermission(2))
                        .executes(ctx -> listConfigs(ctx.getSource()))
                        .then(Commands.literal("list")
                                .executes(ctx -> listConfigs(ctx.getSource())))
                        .then(Commands.literal("reset")
                                .executes(ctx -> resetAllServerConfigs(ctx.getSource())))
                        .then(Commands.literal("upgradeCost")
                                .executes(ctx -> queryAllUpgradeCosts(ctx.getSource()))
                                .then(Commands.literal("reset")
                                        .executes(ctx -> resetUpgradeCosts(ctx.getSource())))
                                .then(Commands.literal("all")
                                        .then(Commands.argument("lv1", IntegerArgumentType.integer(1, 6400))
                                                .then(Commands.argument("lv2", IntegerArgumentType.integer(1, 6400))
                                                        .then(Commands.argument("lv3", IntegerArgumentType.integer(1, 6400))
                                                                .then(Commands.argument("lv4", IntegerArgumentType.integer(1, 6400))
                                                                        .executes(ctx -> setAllUpgradeCosts(
                                                                                ctx.getSource(),
                                                                                IntegerArgumentType.getInteger(ctx, "lv1"),
                                                                                IntegerArgumentType.getInteger(ctx, "lv2"),
                                                                                IntegerArgumentType.getInteger(ctx, "lv3"),
                                                                                IntegerArgumentType.getInteger(ctx, "lv4")
                                                                        )))))))
                                .then(Commands.argument("level", IntegerArgumentType.integer(1, 4))
                                        .executes(ctx -> querySingleUpgradeCost(
                                                ctx.getSource(),
                                                IntegerArgumentType.getInteger(ctx, "level")
                                        ))
                                        .then(Commands.argument("cost", IntegerArgumentType.integer(1, 6400))
                                                .executes(ctx -> setSingleUpgradeCost(
                                                        ctx.getSource(),
                                                        IntegerArgumentType.getInteger(ctx, "level"),
                                                        IntegerArgumentType.getInteger(ctx, "cost")
                                                )))))
                        .then(Commands.literal("weaveVeilAffectsOps")
                                .executes(ctx -> queryWeaveVeilAffectsOps(ctx.getSource()))
                                .then(Commands.argument("enabled", BoolArgumentType.bool())
                                        .executes(ctx -> setWeaveVeilAffectsOps(
                                                ctx.getSource(),
                                                BoolArgumentType.getBool(ctx, "enabled")
                                        ))))
                        .then(Commands.literal("amethystUpgradeOres")
                                .executes(ctx -> queryAmethystUpgradeOres(ctx.getSource()))
                                .then(Commands.argument("enabled", BoolArgumentType.bool())
                                        .executes(ctx -> setAmethystUpgradeOres(
                                                ctx.getSource(),
                                                BoolArgumentType.getBool(ctx, "enabled")
                                        ))))
                        .then(Commands.literal("skyCharging")
                                .then(Commands.literal("priority")
                                        .executes(ctx -> querySkyPriority(ctx.getSource()))
                                        .then(Commands.literal(EtherloomConfig.PRIORITY_COMPRESSED_FIRST)
                                                .executes(ctx -> setSkyPriority(ctx.getSource(), EtherloomConfig.PRIORITY_COMPRESSED_FIRST)))
                                        .then(Commands.literal(EtherloomConfig.PRIORITY_FEATHER_FIRST)
                                                .executes(ctx -> setSkyPriority(ctx.getSource(), EtherloomConfig.PRIORITY_FEATHER_FIRST))))
                                .then(Commands.literal("overflowFallback")
                                        .executes(ctx -> querySkyOverflow(ctx.getSource()))
                                        .then(Commands.argument("enabled", BoolArgumentType.bool())
                                                .executes(ctx -> setSkyOverflow(
                                                        ctx.getSource(),
                                                        BoolArgumentType.getBool(ctx, "enabled")
                                                ))))))
                .then(Commands.literal("ui")
                        .then(Commands.literal("theme")
                                .executes(ctx -> sendUiPref(ctx.getSource(), ClientPreferenceCommandPayload.ACTION_QUERY_THEME, 0, 0, false, ""))
                                .then(Commands.literal(EtherloomConfig.GUI_THEME_AUTO)
                                        .executes(ctx -> sendUiPref(ctx.getSource(), ClientPreferenceCommandPayload.ACTION_SET_THEME, 0, 0, false, EtherloomConfig.GUI_THEME_AUTO)))
                                .then(Commands.literal(EtherloomConfig.GUI_THEME_DAY)
                                        .executes(ctx -> sendUiPref(ctx.getSource(), ClientPreferenceCommandPayload.ACTION_SET_THEME, 0, 0, false, EtherloomConfig.GUI_THEME_DAY)))
                                .then(Commands.literal(EtherloomConfig.GUI_THEME_NIGHT)
                                        .executes(ctx -> sendUiPref(ctx.getSource(), ClientPreferenceCommandPayload.ACTION_SET_THEME, 0, 0, false, EtherloomConfig.GUI_THEME_NIGHT))))
                        .then(Commands.literal("flightHud")
                                .then(Commands.literal("pos")
                                        .then(Commands.argument("x", IntegerArgumentType.integer(0, 100))
                                                .then(Commands.argument("y", IntegerArgumentType.integer(0, 100))
                                                        .executes(ctx -> sendUiPref(
                                                                ctx.getSource(),
                                                                ClientPreferenceCommandPayload.ACTION_FLIGHT_HUD_POS,
                                                                IntegerArgumentType.getInteger(ctx, "x"),
                                                                IntegerArgumentType.getInteger(ctx, "y"),
                                                                false,
                                                                ""
                                                        )))))
                                .then(Commands.literal("scale")
                                        .then(Commands.argument("scale", IntegerArgumentType.integer(50, 200))
                                                .executes(ctx -> sendUiPref(
                                                        ctx.getSource(),
                                                        ClientPreferenceCommandPayload.ACTION_FLIGHT_HUD_SCALE,
                                                        IntegerArgumentType.getInteger(ctx, "scale"),
                                                        0,
                                                        false,
                                                        ""
                                                ))))
                                .then(Commands.literal("reset")
                                        .executes(ctx -> sendUiPref(ctx.getSource(), ClientPreferenceCommandPayload.ACTION_FLIGHT_HUD_RESET, 0, 0, false, ""))))
                        .then(Commands.literal("weaveHud")
                                .then(Commands.literal("enabled")
                                        .then(Commands.argument("value", BoolArgumentType.bool())
                                                .executes(ctx -> sendUiPref(
                                                        ctx.getSource(),
                                                        ClientPreferenceCommandPayload.ACTION_WEAVE_HUD_ENABLED,
                                                        0,
                                                        0,
                                                        BoolArgumentType.getBool(ctx, "value"),
                                                        ""
                                                ))))
                                .then(Commands.literal("pos")
                                        .then(Commands.argument("x", IntegerArgumentType.integer(0, 100))
                                                .then(Commands.argument("y", IntegerArgumentType.integer(0, 100))
                                                        .executes(ctx -> sendUiPref(
                                                                ctx.getSource(),
                                                                ClientPreferenceCommandPayload.ACTION_WEAVE_HUD_POS,
                                                                IntegerArgumentType.getInteger(ctx, "x"),
                                                                IntegerArgumentType.getInteger(ctx, "y"),
                                                                false,
                                                                ""
                                                        )))))
                                .then(Commands.literal("scale")
                                        .then(Commands.argument("scale", IntegerArgumentType.integer(50, 200))
                                                .executes(ctx -> sendUiPref(
                                                        ctx.getSource(),
                                                        ClientPreferenceCommandPayload.ACTION_WEAVE_HUD_SCALE,
                                                        IntegerArgumentType.getInteger(ctx, "scale"),
                                                        0,
                                                        false,
                                                        ""
                                                ))))
                                .then(Commands.literal("reset")
                                        .executes(ctx -> sendUiPref(ctx.getSource(), ClientPreferenceCommandPayload.ACTION_WEAVE_HUD_RESET, 0, 0, false, ""))))
                        .then(Commands.literal("weaveVision")
                                .then(Commands.literal("enabled")
                                        .then(Commands.argument("value", BoolArgumentType.bool())
                                                .executes(ctx -> sendUiPref(
                                                        ctx.getSource(),
                                                        ClientPreferenceCommandPayload.ACTION_WEAVE_VISION_ENABLED,
                                                        0,
                                                        0,
                                                        BoolArgumentType.getBool(ctx, "value"),
                                                        ""
                                                ))))
                                .then(Commands.literal("all")
                                        .executes(ctx -> sendUiPref(
                                                ctx.getSource(),
                                                ClientPreferenceCommandPayload.ACTION_WEAVE_VISION_MASK,
                                                LawTrait.allTraitsBitMask(),
                                                0,
                                                false,
                                                ""
                                        )))
                                .then(Commands.literal("none")
                                        .executes(ctx -> sendUiPref(
                                                ctx.getSource(),
                                                ClientPreferenceCommandPayload.ACTION_WEAVE_VISION_MASK,
                                                0,
                                                0,
                                                false,
                                                ""
                                        ))))
                        .then(Commands.literal("resetAll")
                                .executes(ctx -> sendUiPref(ctx.getSource(), ClientPreferenceCommandPayload.ACTION_RESET_ALL, 0, 0, false, ""))))
        );
    }

    // ==================== /etherloom config ====================

    private static int listConfigs(CommandSourceStack source) {
        source.sendSuccess(() -> Component.translatable("command.etherloom.config.list.header")
                .withStyle(ChatFormatting.GOLD), false);
        source.sendSuccess(() -> Component.translatable(
                "command.etherloom.config.list.upgrade_cost",
                EtherloomConfig.getUpgradeCost(0),
                EtherloomConfig.getUpgradeCost(1),
                EtherloomConfig.getUpgradeCost(2),
                EtherloomConfig.getUpgradeCost(3)
        ).withStyle(ChatFormatting.AQUA), false);
        source.sendSuccess(() -> Component.translatable(
                "command.etherloom.config.list.veil_ops",
                boolLabel(EtherloomConfig.isWeaveVeilAffectsOps())
        ).withStyle(ChatFormatting.AQUA), false);
        source.sendSuccess(() -> Component.translatable(
                "command.etherloom.config.list.amethyst_ores",
                boolLabel(EtherloomConfig.isAmethystDetectUpgradeOres())
        ).withStyle(ChatFormatting.AQUA), false);
        source.sendSuccess(() -> Component.translatable(
                "command.etherloom.config.list.sky_priority",
                priorityLabel(EtherloomConfig.getSkyLastQuarterPriority())
        ).withStyle(ChatFormatting.AQUA), false);
        source.sendSuccess(() -> Component.translatable(
                "command.etherloom.config.list.sky_overflow",
                boolLabel(EtherloomConfig.isSkyOverflowCompressedFallback())
        ).withStyle(ChatFormatting.AQUA), false);
        return 1;
    }

    private static int queryAllUpgradeCosts(CommandSourceStack source) {
        source.sendSuccess(() -> Component.translatable(
                "command.etherloom.config.upgrade_cost.all",
                EtherloomConfig.getUpgradeCost(0),
                EtherloomConfig.getUpgradeCost(1),
                EtherloomConfig.getUpgradeCost(2),
                EtherloomConfig.getUpgradeCost(3)
        ).withStyle(ChatFormatting.AQUA), false);
        return 1;
    }

    private static int querySingleUpgradeCost(CommandSourceStack source, int level) {
        int cost = EtherloomConfig.getUpgradeCost(level - 1);
        source.sendSuccess(() -> Component.translatable(
                "command.etherloom.config.upgrade_cost.single",
                level,
                cost
        ).withStyle(ChatFormatting.AQUA), false);
        return cost;
    }

    private static int setSingleUpgradeCost(CommandSourceStack source, int level, int cost) {
        EtherloomConfig.setUpgradeCost(level - 1, cost);
        syncServerConfig(source.getServer());
        source.sendSuccess(() -> Component.translatable(
                "command.etherloom.config.upgrade_cost.set_single",
                level,
                EtherloomConfig.getUpgradeCost(level - 1)
        ).withStyle(ChatFormatting.GREEN), true);
        return 1;
    }

    private static int setAllUpgradeCosts(CommandSourceStack source, int lv1, int lv2, int lv3, int lv4) {
        EtherloomConfig.setAllUpgradeCosts(lv1, lv2, lv3, lv4);
        syncServerConfig(source.getServer());
        source.sendSuccess(() -> Component.translatable(
                "command.etherloom.config.upgrade_cost.set_all",
                EtherloomConfig.getUpgradeCost(0),
                EtherloomConfig.getUpgradeCost(1),
                EtherloomConfig.getUpgradeCost(2),
                EtherloomConfig.getUpgradeCost(3)
        ).withStyle(ChatFormatting.GREEN), true);
        return 1;
    }

    private static int resetUpgradeCosts(CommandSourceStack source) {
        EtherloomConfig.resetUpgradeCosts();
        syncServerConfig(source.getServer());
        source.sendSuccess(() -> Component.translatable(
                "command.etherloom.config.upgrade_cost.reset",
                EtherloomConfig.getUpgradeCost(0),
                EtherloomConfig.getUpgradeCost(1),
                EtherloomConfig.getUpgradeCost(2),
                EtherloomConfig.getUpgradeCost(3)
        ).withStyle(ChatFormatting.GREEN), true);
        return 1;
    }

    private static int queryWeaveVeilAffectsOps(CommandSourceStack source) {
        boolean val = EtherloomConfig.isWeaveVeilAffectsOps();
        source.sendSuccess(() -> Component.translatable(
                "command.etherloom.config.veil_ops.current",
                boolLabel(val)
        ).withStyle(ChatFormatting.AQUA), false);
        return val ? 1 : 0;
    }

    private static int setWeaveVeilAffectsOps(CommandSourceStack source, boolean enabled) {
        EtherloomConfig.setWeaveVeilAffectsOps(enabled);
        LawWeaveManager.resyncAllVeils(source.getServer());
        source.sendSuccess(() -> Component.translatable(
                "command.etherloom.config.veil_ops.set",
                boolLabel(enabled)
        ).withStyle(ChatFormatting.GREEN), true);
        return 1;
    }

    private static int queryAmethystUpgradeOres(CommandSourceStack source) {
        boolean val = EtherloomConfig.isAmethystDetectUpgradeOres();
        source.sendSuccess(() -> Component.translatable(
                "command.etherloom.config.amethyst_ores.current",
                boolLabel(val)
        ).withStyle(ChatFormatting.AQUA), false);
        return val ? 1 : 0;
    }

    private static int setAmethystUpgradeOres(CommandSourceStack source, boolean enabled) {
        EtherloomConfig.setAmethystDetectUpgradeOres(enabled);
        syncServerConfig(source.getServer());
        source.sendSuccess(() -> Component.translatable(
                "command.etherloom.config.amethyst_ores.set",
                boolLabel(enabled)
        ).withStyle(ChatFormatting.GREEN), true);
        return 1;
    }

    private static int querySkyPriority(CommandSourceStack source) {
        source.sendSuccess(() -> Component.translatable(
                "command.etherloom.config.sky_priority.current",
                priorityLabel(EtherloomConfig.getSkyLastQuarterPriority())
        ).withStyle(ChatFormatting.AQUA), false);
        return 1;
    }

    private static int setSkyPriority(CommandSourceStack source, String priority) {
        EtherloomConfig.setSkyLastQuarterPriority(priority);
        syncServerConfig(source.getServer());
        source.sendSuccess(() -> Component.translatable(
                "command.etherloom.config.sky_priority.set",
                priorityLabel(EtherloomConfig.getSkyLastQuarterPriority())
        ).withStyle(ChatFormatting.GREEN), true);
        return 1;
    }

    private static int querySkyOverflow(CommandSourceStack source) {
        boolean val = EtherloomConfig.isSkyOverflowCompressedFallback();
        source.sendSuccess(() -> Component.translatable(
                "command.etherloom.config.sky_overflow.current",
                boolLabel(val)
        ).withStyle(ChatFormatting.AQUA), false);
        return val ? 1 : 0;
    }

    private static int setSkyOverflow(CommandSourceStack source, boolean enabled) {
        EtherloomConfig.setSkyOverflowCompressedFallback(enabled);
        syncServerConfig(source.getServer());
        source.sendSuccess(() -> Component.translatable(
                "command.etherloom.config.sky_overflow.set",
                boolLabel(enabled)
        ).withStyle(ChatFormatting.GREEN), true);
        return 1;
    }

    private static int resetAllServerConfigs(CommandSourceStack source) {
        EtherloomConfig.resetServerGameplayConfigs();
        syncServerConfig(source.getServer());
        LawWeaveManager.resyncAllVeils(source.getServer());
        source.sendSuccess(() -> Component.translatable("command.etherloom.config.reset_all")
                .withStyle(ChatFormatting.GREEN), true);
        return 1;
    }

    // ==================== /etherloom ui ====================

    private static int sendUiPref(
            CommandSourceStack source,
            byte action,
            int arg1,
            int arg2,
            boolean flag,
            String text
    ) {
        ServerPlayer player = source.getPlayer();
        if (player == null) {
            source.sendFailure(Component.translatable("command.etherloom.ui.player_only"));
            return 0;
        }
        PacketDistributor.sendToPlayer(
                player,
                new ClientPreferenceCommandPayload(action, arg1, arg2, flag, text)
        );
        return 1;
    }

    private static void syncServerConfig(MinecraftServer server) {
        if (server != null && !server.getPlayerList().getPlayers().isEmpty()) {
            ServerConfigSyncPayload.broadcastAll();
        }
    }

    private static Component boolLabel(boolean value) {
        return Component.translatable(value ? "command.etherloom.value.on" : "command.etherloom.value.off");
    }

    private static Component priorityLabel(String priority) {
        return Component.translatable(
                EtherloomConfig.PRIORITY_FEATHER_FIRST.equals(priority)
                        ? "gui.etherloom.sky.priority_feather"
                        : "gui.etherloom.sky.priority_compressed"
        );
    }
}
