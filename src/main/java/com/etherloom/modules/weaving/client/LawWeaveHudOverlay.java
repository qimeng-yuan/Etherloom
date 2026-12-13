package com.etherloom.modules.weaving.client;

import com.etherloom.core.client.ui.SmoothTextRenderer;
import com.etherloom.core.client.ui.SmoothVectorGui;
import com.etherloom.core.client.ui.ThrottledGuiLayer;
import com.etherloom.modules.weaving.LawShuttleItem;
import com.etherloom.modules.weaving.LawTrait;
import com.etherloom.modules.weaving.LawWeaveManager;
import com.etherloom.modules.weaving.WeavingComponents.ShuttleConfig;
import com.etherloom.modules.weaving.WeavingItems;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

import java.util.List;

/**
 * Resolution-independent 60 FPS floating HUD pill for Law Weaving.
 * <p>
 * Appears subtly below the crosshair whenever the player holds a {@link LawShuttleItem}
 * OR looks directly at a woven block, showing active shuttle state and color-coded trait chips
 * with dirty-state FBO caching (0 redraws/sec when idle).
 */
public final class LawWeaveHudOverlay {

    private static final float FBO_PAD = 8.0f;
    private static final float MAX_CARD_W = 240.0f;
    private static final float CARD_H_SINGLE = 22.0f;
    private static final float CARD_H_DOUBLE = 38.0f;
    private static final float REGION_W = MAX_CARD_W + FBO_PAD * 2.0f;
    private static final float REGION_H = CARD_H_DOUBLE + FBO_PAD * 2.0f;

    private static final int COL_BG = 0xEEFFFFFF;
    private static final int COL_BORDER = 0xFFDCE3EE;
    private static final int COL_TEXT_PRIMARY = 0xFF1E293B;
    private static final int COL_TEXT_SECONDARY = 0xFF526075;
    private static final int COL_BLUE = 0xFF3478F6;
    private static final int COL_VIOLET = 0xFF7C3AED;
    private static final int COL_ROSE = 0xFFE11D48;

    private static final ThrottledGuiLayer HUD_LAYER = new ThrottledGuiLayer();

    private static long lastPollNanos = 0L;
    private static boolean cachedVisible = false;
    private static boolean pendingRedraw = true;

    private static boolean cachedHoldingShuttle = false;
    private static int cachedMode = -1;
    private static String cachedTraitId = "";
    private static boolean cachedBrush = false;
    private static int cachedStock = -1;
    private static int cachedLookedMask = 0;
    private static int cachedExtractTraitOrd = -1;

    private static String lastFingerprint = "";

    private LawWeaveHudOverlay() {
    }

    public static void dispose() {
        HUD_LAYER.dispose();
        cachedVisible = false;
        lastPollNanos = 0L;
        pendingRedraw = true;
        lastFingerprint = "";
    }

    public static void render(GuiGraphics graphics, DeltaTracker deltaTracker) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.options.hideGui || mc.player == null || mc.level == null || mc.screen != null) {
            cachedVisible = false;
            return;
        }

        LocalPlayer player = mc.player;
        long now = System.nanoTime();
        if (!cachedVisible || (now - lastPollNanos >= ThrottledGuiLayer.FRAME_INTERVAL_NANOS)) {
            lastPollNanos = now;

            ItemStack shuttle = findHeldShuttle(player);
            boolean holdingShuttle = !shuttle.isEmpty();

            int lookedMask = 0;
            int extractTraitOrd = -1;
            if (mc.hitResult instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK) {
                BlockPos pos = hit.getBlockPos();
                lookedMask = LawWeaveManager.getMask(mc.level, pos);
                if (holdingShuttle) {
                    ShuttleConfig cfg = LawShuttleItem.getConfig(shuttle);
                    if (cfg.mode() == ShuttleConfig.MODE_EXTRACT) {
                        LawTrait src = LawTrait.fromSourceBlock(mc.level.getBlockState(pos));
                        if (src != null) {
                            extractTraitOrd = src.ordinal();
                        }
                    }
                }
            }

            if (!holdingShuttle && lookedMask == 0) {
                cachedVisible = false;
                return;
            }

            int mode = 0;
            String traitId = LawTrait.BOUNCY.id();
            boolean brush = false;
            int stock = 0;
            if (holdingShuttle) {
                ShuttleConfig cfg = LawShuttleItem.getConfig(shuttle);
                mode = cfg.mode();
                traitId = cfg.selectedTraitId();
                brush = cfg.areaBrush3x3();
                if (player.isCreative()) {
                    stock = -1;
                } else if (mode == ShuttleConfig.MODE_EXTRACT) {
                    stock = LawShuttleItem.countItemInInventory(player, WeavingItems.BLANK_LAW_THREAD.get());
                } else if (mode == ShuttleConfig.MODE_WEAVE) {
                    stock = LawShuttleItem.countItemInInventory(player, cfg.selectedTrait().threadItem());
                }
            }

            String fp = holdingShuttle + "|" + mode + "|" + traitId + "|" + brush + "|" + stock + "|" + lookedMask + "|" + extractTraitOrd;
            if (!fp.equals(lastFingerprint)) {
                cachedHoldingShuttle = holdingShuttle;
                cachedMode = mode;
                cachedTraitId = traitId;
                cachedBrush = brush;
                cachedStock = stock;
                cachedLookedMask = lookedMask;
                cachedExtractTraitOrd = extractTraitOrd;
                lastFingerprint = fp;
                pendingRedraw = true;
            }
            cachedVisible = true;
        }

        if (!cachedVisible) {
            return;
        }

        float drawX = (graphics.guiWidth() - REGION_W) * 0.5f;
        float drawY = graphics.guiHeight() * 0.5f + 16.0f - FBO_PAD;

        HUD_LAYER.renderRegion(
                graphics,
                drawX,
                drawY,
                REGION_W,
                REGION_H,
                1.0f,
                pendingRedraw,
                g -> {
                    renderCardContents(g);
                    pendingRedraw = false;
                }
        );
    }

    private static void renderCardContents(GuiGraphics graphics) {
        List<LawTrait> lookedTraits = LawTrait.fromMask(cachedLookedMask);
        boolean hasSecondRow = cachedHoldingShuttle && (!lookedTraits.isEmpty() || cachedExtractTraitOrd >= 0);
        float cardH = hasSecondRow ? CARD_H_DOUBLE : CARD_H_SINGLE;

        float row1W = 0.0f;
        String modeLabel = "";
        int modeAccent = COL_BLUE;
        String detailText = "";
        int detailDotRgb = -1;

        if (cachedHoldingShuttle) {
            modeLabel = LawShuttleItem.modeDisplayName(cachedMode).getString();
            modeAccent = switch (cachedMode) {
                case ShuttleConfig.MODE_EXTRACT -> COL_VIOLET;
                case ShuttleConfig.MODE_STRIP -> COL_ROSE;
                default -> COL_BLUE;
            };
            if (cachedMode == ShuttleConfig.MODE_WEAVE) {
                LawTrait sel = LawTrait.byId(cachedTraitId);
                if (sel == null) {
                    sel = LawTrait.BOUNCY;
                }
                detailDotRgb = sel.colorRgb();
                String stockStr = cachedStock < 0 ? "∞" : ("×" + cachedStock);
                detailText = sel.displayName().getString() + " " + stockStr;
            } else if (cachedMode == ShuttleConfig.MODE_EXTRACT) {
                String stockStr = cachedStock < 0 ? "∞" : ("×" + cachedStock);
                detailText = Component.translatable("hud.etherloom.weaving.blank_short", stockStr).getString();
            } else {
                detailText = Component.translatable("hud.etherloom.weaving.strip_short").getString();
            }
            if (cachedBrush && cachedMode != ShuttleConfig.MODE_EXTRACT) {
                detailText += " · 3×3";
            }

            float modePillW = SmoothTextRenderer.measureWidth(modeLabel, 6.8f, true) + 10.0f;
            float detailW = SmoothTextRenderer.measureWidth(detailText, 7.2f, false) + (detailDotRgb >= 0 ? 10.0f : 0.0f);
            row1W = 14.0f + modePillW + 6.0f + detailW;
        }

        float chipsW = computeChipsWidth(lookedTraits, cachedExtractTraitOrd);
        float cardW = Math.min(MAX_CARD_W, Math.max(82.0f, Math.max(row1W, chipsW + 16.0f)));
        float x = (REGION_W - cardW) * 0.5f;
        float y = FBO_PAD;

        SmoothVectorGui.drawSoftShadow(graphics, x, y, cardW, cardH, 8.0f, 3.8f, 1.3f, 0x0F172A, 26);
        SmoothVectorGui.drawRoundedCard(graphics, x, y, cardW, cardH, 8.0f, COL_BG, COL_BORDER);

        if (cachedHoldingShuttle) {
            float curX = x + 7.0f;
            float row1Y = y + 4.5f;
            float modePillW = SmoothTextRenderer.measureWidth(modeLabel, 6.8f, true) + 10.0f;
            SmoothVectorGui.fillRoundedRect(graphics, curX, row1Y, modePillW, 13.0f, 6.5f, modeAccent);
            SmoothTextRenderer.drawCenteredString(graphics, modeLabel, curX + modePillW * 0.5f, row1Y + 2.8f, 6.8f, true, 0xFFFFFFFF);
            curX += modePillW + 6.0f;

            if (detailDotRgb >= 0) {
                SmoothVectorGui.fillCircle(graphics, curX + 3.0f, row1Y + 6.5f, 2.6f, 0xFF000000 | detailDotRgb);
                curX += 8.5f;
            }
            float maxDetailW = Math.max(20.0f, (x + cardW - 7.0f) - curX);
            SmoothTextRenderer.drawString(
                    graphics,
                    SmoothTextRenderer.trimToWidth(detailText, maxDetailW, 7.2f, false),
                    curX,
                    row1Y + 2.2f,
                    7.2f,
                    false,
                    COL_TEXT_PRIMARY
            );

            if (hasSecondRow) {
                float hair = Math.max(0.5f, SmoothVectorGui.pixelUnit());
                SmoothVectorGui.fillRect(graphics, x + 7.0f, y + 20.5f, cardW - 14.0f, hair, 0xFFE5EAF2);
                renderTraitChipsRow(graphics, x, y + 23.0f, cardW, lookedTraits, cachedExtractTraitOrd);
            }
        } else {
            renderTraitChipsRow(graphics, x, y + 4.8f, cardW, lookedTraits, -1);
        }
    }

    private static float computeChipsWidth(List<LawTrait> traits, int extractTraitOrd) {
        if (!traits.isEmpty()) {
            float total = 0.0f;
            for (int i = 0; i < traits.size(); i++) {
                String lbl = traits.get(i).displayName().getString();
                total += 8.5f + SmoothTextRenderer.measureWidth(lbl, 7.0f, true);
                if (i + 1 < traits.size()) {
                    total += 8.0f;
                }
            }
            return total;
        }
        if (extractTraitOrd >= 0 && extractTraitOrd < LawTrait.values().length) {
            LawTrait src = LawTrait.values()[extractTraitOrd];
            String text = Component.translatable("hud.etherloom.weaving.extractable", src.displayName()).getString();
            return 8.5f + SmoothTextRenderer.measureWidth(text, 7.0f, true);
        }
        return 0.0f;
    }

    private static void renderTraitChipsRow(
            GuiGraphics graphics,
            float cardX,
            float y,
            float cardW,
            List<LawTrait> traits,
            int extractTraitOrd
    ) {
        if (!traits.isEmpty()) {
            float totalW = computeChipsWidth(traits, -1);
            float cx = cardX + (cardW - totalW) * 0.5f;
            for (int i = 0; i < traits.size(); i++) {
                LawTrait t = traits.get(i);
                SmoothVectorGui.fillCircle(graphics, cx + 2.6f, y + 5.8f, 2.5f, 0xFF000000 | t.colorRgb());
                String lbl = t.displayName().getString();
                SmoothTextRenderer.drawString(graphics, lbl, cx + 7.5f, y + 1.5f, 7.0f, true, COL_TEXT_PRIMARY);
                cx += 8.5f + SmoothTextRenderer.measureWidth(lbl, 7.0f, true) + 8.0f;
            }
        } else if (extractTraitOrd >= 0 && extractTraitOrd < LawTrait.values().length) {
            LawTrait src = LawTrait.values()[extractTraitOrd];
            String text = Component.translatable("hud.etherloom.weaving.extractable", src.displayName()).getString();
            float totalW = 8.5f + SmoothTextRenderer.measureWidth(text, 7.0f, true);
            float cx = cardX + (cardW - totalW) * 0.5f;
            SmoothVectorGui.fillCircle(graphics, cx + 2.6f, y + 5.8f, 2.5f, 0xFF000000 | src.colorRgb());
            SmoothTextRenderer.drawString(graphics, text, cx + 7.5f, y + 1.5f, 7.0f, true, COL_TEXT_SECONDARY);
        }
    }

    private static ItemStack findHeldShuttle(LocalPlayer player) {
        ItemStack main = player.getMainHandItem();
        if (main.getItem() instanceof LawShuttleItem) {
            return main;
        }
        ItemStack off = player.getOffhandItem();
        if (off.getItem() instanceof LawShuttleItem) {
            return off;
        }
        return ItemStack.EMPTY;
    }
}
