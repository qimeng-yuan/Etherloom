package com.etherloom.core.command;

import com.etherloom.core.config.EtherloomConfig;
import com.etherloom.core.network.ServerConfigSyncPayload;
import com.etherloom.modules.weaving.LawWeaveManager;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.BoolArgumentType;
import com.mojang.brigadier.arguments.DoubleArgumentType;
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

/**
 * Registers the {@code /etherloom config} admin command (OP level 2) for server-side gameplay rules
 * that are intentionally not exposed in player GUIs:
 * <ul>
 *   <li>{@code upgradeCost}: Lv.1–Lv.4 upgrade core costs</li>
 *   <li>{@code weaveVeilAffectsOps}: whether Weave Veil conceals blocks from OPs</li>
 *   <li>{@code amethystUpgradeOres}: whether Amethyst lantern detects Etherloom upgrade ores</li>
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
                        .then(Commands.literal("fakeEmeraldDetectChance")
                                .executes(ctx -> queryFakeEmeraldDetectChance(ctx.getSource()))
                                .then(Commands.argument("percent", DoubleArgumentType.doubleArg(0.0, 100.0))
                                        .executes(ctx -> setFakeEmeraldDetectChance(
                                                ctx.getSource(),
                                                DoubleArgumentType.getDouble(ctx, "percent")
                                        ))))
                        .then(Commands.literal("moneyHammerDiscountChance")
                                .executes(ctx -> queryMoneyHammerDiscountChance(ctx.getSource()))
                                .then(Commands.argument("percent", DoubleArgumentType.doubleArg(0.0, 100.0))
                                        .executes(ctx -> setMoneyHammerDiscountChance(
                                                ctx.getSource(),
                                                DoubleArgumentType.getDouble(ctx, "percent")
                                        )))))
        );
    }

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
                "command.etherloom.config.list.fake_emerald_detect",
                EtherloomConfig.formatPercent(EtherloomConfig.getFakeEmeraldDetectionChancePercent())
        ).withStyle(ChatFormatting.AQUA), false);
        source.sendSuccess(() -> Component.translatable(
                "command.etherloom.config.list.money_hammer_chance",
                EtherloomConfig.formatPercent(EtherloomConfig.getMoneyHammerDiscountChancePercent()),
                EtherloomConfig.formatPercent(EtherloomConfig.getMoneyHammerSurgeChancePercent())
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

    private static int queryFakeEmeraldDetectChance(CommandSourceStack source) {
        double pct = EtherloomConfig.getFakeEmeraldDetectionChancePercent();
        source.sendSuccess(() -> Component.translatable(
                "command.etherloom.config.fake_emerald_detect.current",
                EtherloomConfig.formatPercent(pct)
        ).withStyle(ChatFormatting.AQUA), false);
        return (int) Math.round(pct);
    }

    private static int setFakeEmeraldDetectChance(CommandSourceStack source, double percent) {
        EtherloomConfig.setFakeEmeraldDetectionChancePercent(percent);
        syncServerConfig(source.getServer());
        String formatted = EtherloomConfig.formatPercent(EtherloomConfig.getFakeEmeraldDetectionChancePercent());
        source.sendSuccess(() -> Component.translatable(
                "command.etherloom.config.fake_emerald_detect.set",
                formatted
        ).withStyle(ChatFormatting.GREEN), true);
        return 1;
    }

    private static int queryMoneyHammerDiscountChance(CommandSourceStack source) {
        double discount = EtherloomConfig.getMoneyHammerDiscountChancePercent();
        double surge = EtherloomConfig.getMoneyHammerSurgeChancePercent();
        source.sendSuccess(() -> Component.translatable(
                "command.etherloom.config.money_hammer_chance.current",
                EtherloomConfig.formatPercent(discount),
                EtherloomConfig.formatPercent(surge)
        ).withStyle(ChatFormatting.AQUA), false);
        return (int) Math.round(discount);
    }

    private static int setMoneyHammerDiscountChance(CommandSourceStack source, double percent) {
        EtherloomConfig.setMoneyHammerDiscountChancePercent(percent);
        syncServerConfig(source.getServer());
        String discount = EtherloomConfig.formatPercent(EtherloomConfig.getMoneyHammerDiscountChancePercent());
        String surge = EtherloomConfig.formatPercent(EtherloomConfig.getMoneyHammerSurgeChancePercent());
        source.sendSuccess(() -> Component.translatable(
                "command.etherloom.config.money_hammer_chance.set",
                discount,
                surge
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

    private static void syncServerConfig(MinecraftServer server) {
        if (server != null && !server.getPlayerList().getPlayers().isEmpty()) {
            ServerConfigSyncPayload.broadcastAll();
        }
    }

    private static Component boolLabel(boolean value) {
        return Component.translatable(value ? "command.etherloom.value.on" : "command.etherloom.value.off");
    }
}
