package com.etherloom.modules.lantern.client;

import com.etherloom.modules.lantern.component.LanternFuelComponent;
import com.etherloom.modules.lantern.fuel.LanternFuelRegistry;
import com.etherloom.modules.lantern.fuel.LanternFuelType;
import com.etherloom.modules.lantern.item.DomainLanternItem;
import com.etherloom.modules.lantern.menu.LanternMenu;
import com.etherloom.modules.lantern.network.LanternActionPayload;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Modern dark-glass Lantern Control GUI with smooth frame-rate-independent animations,
 * live active domain details, and add/fill/extract/replace/clear fuel controls.
 */
public class LanternScreen extends AbstractContainerScreen<LanternMenu> {

    private static final int BG_PRIMARY = 0xEE111520;
    private static final int BG_CARD = 0xD9181F30;
    private static final int BG_SLOT = 0xCC0D111B;
    private static final int BORDER_SUBTLE = 0xFF28324A;
    private static final int TEXT_PRIMARY = 0xFFF2F5FA;
    private static final int TEXT_SECONDARY = 0xFFA2B0CC;
    private static final int TEXT_MUTED = 0xFF6F7E9B;

    private float displayedFuelRatio = 0.0f;
    private float openProgress = 0.0f;
    private long lastFrameNanos = 0L;

    private ModernPillButton powerButton;
    private ModernPillButton prevLanternButton;
    private ModernPillButton nextLanternButton;
    private final List<ModernPillButton> actionButtons = new ArrayList<>();

    public LanternScreen(LanternMenu menu, Inventory playerInventory, Component title) {
        super(menu, playerInventory, title);
        this.imageWidth = LanternMenu.GUI_WIDTH;
        this.imageHeight = LanternMenu.GUI_HEIGHT;
    }

    @Override
    protected void init() {
        super.init();
        this.actionButtons.clear();
        this.openProgress = 0.0f;
        this.lastFrameNanos = System.nanoTime();

        this.displayedFuelRatio = 0.0f;

        int x = this.leftPos;
        int y = this.topPos;

        // Multi-lantern switcher buttons (shown only when >1 lantern equipped)
        this.prevLanternButton = addModernButton(
                x + 124, y + 12, 16, 18,
                Component.literal("◀"),
                Component.translatable("gui.etherloom.lantern.tip.prev"),
                0xFF33415C, 0xFF4C638F,
                () -> sendAction(LanternMenu.Action.PREV_LANTERN)
        );
        this.nextLanternButton = addModernButton(
                x + 143, y + 12, 16, 18,
                Component.literal("▶"),
                Component.translatable("gui.etherloom.lantern.tip.next"),
                0xFF33415C, 0xFF4C638F,
                () -> sendAction(LanternMenu.Action.NEXT_LANTERN)
        );

        // Power toggle pill button
        this.powerButton = addModernButton(
                x + 163, y + 12, 49, 18,
                Component.translatable("gui.etherloom.lantern.btn.off"),
                Component.translatable("gui.etherloom.lantern.tip.toggle"),
                0xFF28344B, 0xFF3B4D6E,
                () -> sendAction(LanternMenu.Action.TOGGLE_POWER)
        );

        // Fuel control row beside the fuel input slot (y = 126, height = 20)
        addModernButton(
                x + 40, y + 126, 28, 20,
                Component.translatable("gui.etherloom.lantern.btn.add"),
                Component.translatable("gui.etherloom.lantern.tip.add"),
                0xFF1F3A52, 0xFF2B5B84,
                () -> sendAction(LanternMenu.Action.ADD_ONE)
        );
        addModernButton(
                x + 71, y + 126, 33, 20,
                Component.translatable("gui.etherloom.lantern.btn.fill"),
                Component.translatable("gui.etherloom.lantern.tip.fill"),
                0xFF1F3A52, 0xFF2B5B84,
                () -> sendAction(LanternMenu.Action.FILL_MAX)
        );
        addModernButton(
                x + 107, y + 126, 28, 20,
                Component.translatable("gui.etherloom.lantern.btn.extract"),
                Component.translatable("gui.etherloom.lantern.tip.extract"),
                0xFF27344D, 0xFF3E5278,
                () -> sendAction(LanternMenu.Action.EXTRACT_ONE)
        );
        addModernButton(
                x + 138, y + 126, 35, 20,
                Component.translatable("gui.etherloom.lantern.btn.replace"),
                Component.translatable("gui.etherloom.lantern.tip.replace"),
                0xFF2F2852, 0xFF534494,
                () -> sendAction(LanternMenu.Action.REPLACE_FUEL)
        );
        addModernButton(
                x + 176, y + 126, 36, 20,
                Component.translatable("gui.etherloom.lantern.btn.clear"),
                Component.translatable("gui.etherloom.lantern.tip.clear"),
                0xFF42202B, 0xFF7A2D42,
                () -> sendAction(LanternMenu.Action.CLEAR_FUEL)
        );
    }

    private ModernPillButton addModernButton(
            int x, int y, int width, int height,
            Component label, Component tooltip,
            int baseColor, int hoverColor,
            Runnable onPress
    ) {
        ModernPillButton btn = new ModernPillButton(x, y, width, height, label, tooltip, baseColor, hoverColor, onPress);
        this.addRenderableWidget(btn);
        this.actionButtons.add(btn);
        return btn;
    }

    private void sendAction(LanternMenu.Action action) {
        PacketDistributor.sendToServer(new LanternActionPayload(action.id()));
    }

    private void updateAnimationsAndButtonStates() {
        long now = System.nanoTime();
        float dt = lastFrameNanos == 0L ? 0.016f : Mth.clamp((now - lastFrameNanos) / 1_000_000_000.0f, 0.001f, 0.1f);
        lastFrameNanos = now;

        // Smooth opening ease-out progress
        openProgress = Math.min(1.0f, openProgress + dt * 5.8f);

        ItemStack lantern = this.menu.getDisplayLantern();
        LanternFuelComponent data = DomainLanternItem.getFuelData(lantern);

        // Smooth frame-rate-independent lerp for fuel gauge
        float targetRatio = data.fuelRatio();
        float lerpFactor = 1.0f - (float) Math.exp(-12.0 * dt);
        displayedFuelRatio = Mth.lerp(lerpFactor, displayedFuelRatio, targetRatio);
        if (Math.abs(displayedFuelRatio - targetRatio) < 0.001f) {
            displayedFuelRatio = targetRatio;
        }

        // Update multi-lantern switcher visibility
        boolean multi = this.menu.getEquippedCount() > 1;
        this.prevLanternButton.visible = multi;
        this.nextLanternButton.visible = multi;

        // Update dynamic power button style
        if (data.isActive()) {
            this.powerButton.setMessage(Component.translatable("gui.etherloom.lantern.btn.on"));
            this.powerButton.setColors(0xFF1A4D3E, 0xFF24755C);
        } else {
            this.powerButton.setMessage(Component.translatable("gui.etherloom.lantern.btn.off"));
            this.powerButton.setColors(0xFF28344B, 0xFF3B4D6E);
        }

        for (ModernPillButton btn : actionButtons) {
            btn.tickHover(dt);
        }
    }

    @Override
    protected void renderBg(GuiGraphics graphics, float partialTick, int mouseX, int mouseY) {
        updateAnimationsAndButtonStates();

        int x = this.leftPos;
        int y = this.topPos;
        int w = this.imageWidth;
        int h = this.imageHeight;

        ItemStack lantern = this.menu.getDisplayLantern();
        LanternFuelComponent data = DomainLanternItem.getFuelData(lantern);
        Optional<LanternFuelType> fuelOpt = (lantern.getItem() instanceof DomainLanternItem item)
                ? item.getBoundFuelType()
                : Optional.empty();
        int accentRgb = fuelOpt.map(LanternFuelType::colorRgb).orElse(0x6C8CFF);
        int accentOpaque = 0xFF000000 | accentRgb;

        // Smooth opening ease-out for top accent bar expansion (keeps slots 100% pixel-aligned)
        float eased = 1.0f - (float) Math.pow(1.0f - openProgress, 3.0);

        // Soft outer drop shadow
        graphics.fill(x - 3, y - 3, x + w + 3, y + h + 4, 0x55000000);
        graphics.fill(x - 1, y - 1, x + w + 1, y + h + 1, blendColor(BORDER_SUBTLE, accentOpaque, (data.isActive() ? 0.45f : 0.15f) * eased));

        // Main dark glass panel
        graphics.fill(x, y, x + w, y + h, BG_PRIMARY);

        // Top neon accent bar expanding smoothly from center
        int barHalf = Math.round((w / 2.0f) * eased);
        int centerX = x + w / 2;
        graphics.fill(centerX - barHalf, y, centerX + barHalf, y + 2, accentOpaque);

        // Lantern icon badge with subtle breathing glow when lit
        int iconBoxX = x + 12;
        int iconBoxY = y + 10;
        if (data.isActive()) {
            float pulse = 0.5f + 0.5f * Mth.sin((System.currentTimeMillis() % 2400L) / 2400.0f * Mth.TWO_PI);
            int glowAlpha = (int) (45 + pulse * 45);
            graphics.fill(iconBoxX - 2, iconBoxY - 2, iconBoxX + 24, iconBoxY + 24, (glowAlpha << 24) | accentRgb);
        }
        drawPanel(graphics, iconBoxX, iconBoxY, 22, 22, BG_SLOT, blendColor(BORDER_SUBTLE, accentOpaque, 0.4f));
        if (!lantern.isEmpty()) {
            graphics.renderItem(lantern, iconBoxX + 3, iconBoxY + 3);
        }

        // Lantern name & status subtitle
        int titleX = x + 40;
        Component titleComp = lantern.isEmpty() ? this.title : lantern.getHoverName();
        graphics.drawString(this.font, titleComp, titleX, y + 11, TEXT_PRIMARY, false);

        String subLine;
        int subColor;
        if (this.menu.getEquippedCount() > 1) {
            String autoTag = data.autoRefuel() ? " · ✦" : "";
            subLine = Component.translatable("gui.etherloom.lantern.equipped_index",
                    this.menu.getSelectedIndex() + 1, this.menu.getEquippedCount()).getString() + autoTag;
            subColor = data.autoRefuel() ? 0xFFF5C663 : TEXT_SECONDARY;
        } else if (data.autoRefuel()) {
            subLine = Component.translatable("gui.etherloom.lantern.auto_on").getString();
            subColor = 0xFFF5C663;
        } else {
            subLine = Component.translatable("gui.etherloom.lantern.auto_off").getString();
            subColor = TEXT_MUTED;
        }
        graphics.drawString(this.font, subLine, titleX, y + 22, subColor, false);

        // Fuel gauge header & animated smooth bar (y = 37..57)
        int barX = x + 12;
        int barY = y + 48;
        int barW = w - 24;
        int barH = 8;

        Component fuelHeader = fuelOpt
                .map(f -> Component.translatable("gui.etherloom.lantern.fuel_label", f.shortName()))
                .orElse(Component.translatable("gui.etherloom.lantern.fuel_label_plain"));
        graphics.drawString(this.font, fuelHeader, barX, y + 37, TEXT_SECONDARY, false);

        int maxTicks = fuelOpt.map(LanternFuelType::maxFuelTicks).orElse(data.maxFuelTicks());
        String timeReadout = DomainLanternItem.formatTicks(data.fuelTicks()) + " / " + DomainLanternItem.formatTicks(maxTicks);
        int timeWidth = this.font.width(timeReadout);
        graphics.drawString(this.font, timeReadout, barX + barW - timeWidth, y + 37, TEXT_PRIMARY, false);

        drawPanel(graphics, barX, barY, barW, barH, 0xFF0A0D15, BORDER_SUBTLE);
        int fillW = Math.round((barW - 2) * Mth.clamp(displayedFuelRatio, 0.0f, 1.0f));
        if (fillW > 0) {
            int darkFill = darkenRgb(accentRgb, 0.65f);
            int brightFill = brightenRgb(accentRgb, 0.25f);
            graphics.fillGradient(barX + 1, barY + 1, barX + 1 + fillW, barY + barH - 1, brightFill, darkFill);

            // Animated light sweep shimmer across the bar when lit
            if (data.isActive() && fillW > 14) {
                float sweep = ((System.currentTimeMillis() % 2200L) / 2200.0f);
                int shimmerX = barX + 1 + Math.round(sweep * (fillW - 10));
                graphics.fill(shimmerX, barY + 1, Math.min(barX + 1 + fillW, shimmerX + 10), barY + barH - 1, 0x44FFFFFF);
            }
        }

        // Domain Effects Detail Card (y = 62..118)
        int cardX = x + 12;
        int cardY = y + 62;
        int cardW = w - 24;
        int cardH = 58;
        drawPanel(graphics, cardX, cardY, cardW, cardH, BG_CARD, BORDER_SUBTLE);
        renderDomainDetails(graphics, cardX, cardY, cardW, cardH, lantern, data, fuelOpt, accentRgb);

        // Fuel Input Slot frame (x = 15, y = 127)
        boolean hasFuelInSlot = !this.menu.getFuelSlotStack().isEmpty();
        drawPanel(
                graphics,
                x + LanternMenu.FUEL_SLOT_X - 1,
                y + LanternMenu.FUEL_SLOT_Y - 1,
                18,
                18,
                BG_SLOT,
                hasFuelInSlot ? accentOpaque : BORDER_SUBTLE
        );

        // Subtle fading toast feedback right above player inventory
        renderFeedbackToast(graphics, x, y + 149, w);

        // Divider line above inventory
        graphics.fill(x + 12, y + 154, x + w - 12, y + 155, 0x662B3652);

        // Modern dark glass slot backgrounds for Player Inventory + Hotbar
        for (int i = 1; i < this.menu.slots.size(); i++) {
            Slot slot = this.menu.slots.get(i);
            drawPanel(graphics, x + slot.x - 1, y + slot.y - 1, 18, 18, BG_SLOT, 0x99242E44);
        }
    }

    private void renderDomainDetails(
            GuiGraphics graphics,
            int cardX, int cardY, int cardW, int cardH,
            ItemStack lantern,
            LanternFuelComponent data,
            Optional<LanternFuelType> fuelOpt,
            int accentRgb
    ) {
        graphics.drawString(
                this.font,
                Component.translatable("gui.etherloom.lantern.effects_header"),
                cardX + 6, cardY + 5, TEXT_SECONDARY, false
        );

        if (fuelOpt.isEmpty()) {
            return;
        }

        LanternFuelType fuel = fuelOpt.get();
        boolean isOmni = lantern.getItem() instanceof DomainLanternItem item && item.isOmniLantern();

        if (!isOmni) {
            String radiusStr = Component.translatable("gui.etherloom.lantern.radius",
                    String.format("%.0f", fuel.domainRadius())).getString();
            graphics.drawString(this.font, radiusStr, cardX + cardW - 6 - this.font.width(radiusStr), cardY + 5, TEXT_MUTED, false);

            // Colored dot + fuel ingredient name
            graphics.fill(cardX + 6, cardY + 18, cardX + 10, cardY + 22, 0xFF000000 | accentRgb);
            graphics.drawString(this.font, fuel.displayName(), cardX + 14, cardY + 16, 0xFF000000 | accentRgb, false);

            // Word-wrapped effect summary
            List<FormattedCharSequence> lines = this.font.split(fuel.effectSummary(), cardW - 14);
            int lineY = cardY + 28;
            for (int i = 0; i < Math.min(3, lines.size()); i++) {
                graphics.drawString(this.font, lines.get(i), cardX + 7, lineY + i * 10, TEXT_PRIMARY, false);
            }
            return;
        }

        // Omni Lantern dynamic loaded effects list
        List<String> effects = data.activeEffects();
        String countStr = Component.translatable("gui.etherloom.lantern.omni_count", effects.size()).getString();
        graphics.drawString(this.font, countStr, cardX + cardW - 6 - this.font.width(countStr), cardY + 5, TEXT_MUTED, false);

        if (!data.hasFuel() || effects.isEmpty()) {
            List<FormattedCharSequence> emptyLines = this.font.split(
                    Component.translatable("tooltip.etherloom.omni_lantern.dynamic_hint"), cardW - 14
            );
            int lineY = cardY + 22;
            for (int i = 0; i < Math.min(3, emptyLines.size()); i++) {
                graphics.drawString(this.font, emptyLines.get(i), cardX + 7, lineY + i * 10, TEXT_MUTED, false);
            }
            return;
        }

        int rowY = cardY + 16;
        int maxRows = Math.min(4, effects.size());
        for (int i = 0; i < maxRows; i++) {
            Optional<LanternFuelType> subOpt = LanternFuelRegistry.findById(effects.get(i));
            if (subOpt.isEmpty()) {
                continue;
            }
            LanternFuelType sub = subOpt.get();
            int dotColor = 0xFF000000 | sub.colorRgb();
            graphics.fill(cardX + 6, rowY + 2, cardX + 10, rowY + 6, dotColor);

            String shortLabel = sub.shortName().getString() + "：";
            int shortW = this.font.width(shortLabel);
            graphics.drawString(this.font, shortLabel, cardX + 13, rowY, dotColor, false);

            String rawSummary = sub.effectSummary().getString();
            int colonIdx = rawSummary.indexOf('：');
            if (colonIdx >= 0 && colonIdx + 1 < rawSummary.length()) {
                rawSummary = rawSummary.substring(colonIdx + 1);
            }
            int availW = cardW - 18 - shortW;
            String trimmed = this.font.plainSubstrByWidth(rawSummary, Math.max(20, availW));
            if (trimmed.length() < rawSummary.length() && trimmed.length() > 1) {
                trimmed = trimmed.substring(0, trimmed.length() - 1) + "…";
            }
            graphics.drawString(this.font, trimmed, cardX + 13 + shortW, rowY, TEXT_PRIMARY, false);
            rowY += 10;
        }
    }

    private void renderFeedbackToast(GuiGraphics graphics, int panelX, int toastY, int panelW) {
        String key = this.menu.getLastFeedbackKey();
        if (key == null || key.isEmpty()) {
            return;
        }
        long elapsed = System.currentTimeMillis() - this.menu.getFeedbackTimestampMs();
        if (elapsed > 2600L) {
            return;
        }
        float alpha = elapsed < 2000L ? 1.0f : Math.max(0.0f, 1.0f - (elapsed - 2000L) / 600.0f);
        int a = (int) (alpha * 255.0f);
        if (a < 16) {
            return;
        }
        Component text = Component.translatable(key);
        int textW = this.font.width(text);
        graphics.drawString(this.font, text, panelX + (panelW - textW) / 2, toastY, (a << 24) | 0xF5D06B, false);
    }

    @Override
    protected void renderLabels(GuiGraphics graphics, int mouseX, int mouseY) {
        // Custom styled headers are drawn inside renderBg; omit default vanilla gray labels.
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        this.renderBackground(graphics, mouseX, mouseY, partialTick);
        super.render(graphics, mouseX, mouseY, partialTick);
        this.renderTooltip(graphics, mouseX, mouseY);

        // Render sleek tooltips for hovered action buttons
        for (ModernPillButton btn : actionButtons) {
            if (btn.visible && btn.isMouseOver(mouseX, mouseY)) {
                graphics.renderTooltip(this.font, btn.getHoverTooltip(), mouseX, mouseY);
                break;
            }
        }
    }

    private static void drawPanel(GuiGraphics graphics, int x, int y, int w, int h, int fill, int border) {
        graphics.fill(x, y, x + w, y + h, fill);
        graphics.fill(x, y, x + w, y + 1, border);
        graphics.fill(x, y + h - 1, x + w, y + h, border);
        graphics.fill(x, y, x + 1, y + h, border);
        graphics.fill(x + w - 1, y, x + w, y + h, border);
    }

    private static int blendColor(int c1, int c2, float t) {
        t = Mth.clamp(t, 0.0f, 1.0f);
        int a = (int) Mth.lerp(t, (c1 >>> 24) & 0xFF, (c2 >>> 24) & 0xFF);
        int r = (int) Mth.lerp(t, (c1 >>> 16) & 0xFF, (c2 >>> 16) & 0xFF);
        int g = (int) Mth.lerp(t, (c1 >>> 8) & 0xFF, (c2 >>> 8) & 0xFF);
        int b = (int) Mth.lerp(t, c1 & 0xFF, c2 & 0xFF);
        return (a << 24) | (r << 16) | (g << 8) | b;
    }

    private static int darkenRgb(int rgb, float factor) {
        int r = (int) (((rgb >> 16) & 0xFF) * factor);
        int g = (int) (((rgb >> 8) & 0xFF) * factor);
        int b = (int) ((rgb & 0xFF) * factor);
        return 0xFF000000 | (r << 16) | (g << 8) | b;
    }

    private static int brightenRgb(int rgb, float amount) {
        int r = Math.min(255, (int) (((rgb >> 16) & 0xFF) + 255 * amount));
        int g = Math.min(255, (int) (((rgb >> 8) & 0xFF) + 255 * amount));
        int b = Math.min(255, (int) ((rgb & 0xFF) + 255 * amount));
        return 0xFF000000 | (r << 16) | (g << 8) | b;
    }

    /**
     * Custom flat modern button with smooth hover interpolation.
     */
    private final class ModernPillButton extends AbstractWidget {
        private final Component hoverTooltip;
        private final Runnable onPress;
        private int baseColor;
        private int hoverColor;
        private float hoverProgress = 0.0f;

        ModernPillButton(
                int x, int y, int width, int height,
                Component label, Component hoverTooltip,
                int baseColor, int hoverColor,
                Runnable onPress
        ) {
            super(x, y, width, height, label);
            this.hoverTooltip = hoverTooltip;
            this.baseColor = baseColor;
            this.hoverColor = hoverColor;
            this.onPress = onPress;
        }

        void setColors(int baseColor, int hoverColor) {
            this.baseColor = baseColor;
            this.hoverColor = hoverColor;
        }

        Component getHoverTooltip() {
            return hoverTooltip;
        }

        void tickHover(float dt) {
            float target = this.isHoveredOrFocused() ? 1.0f : 0.0f;
            float speed = 1.0f - (float) Math.exp(-16.0 * dt);
            this.hoverProgress = Mth.lerp(speed, this.hoverProgress, target);
        }

        @Override
        protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
            int fill = blendColor(baseColor, hoverColor, hoverProgress);
            int border = blendColor(0xFF33415C, 0xFFAEC7FF, hoverProgress * 0.75f);
            drawPanel(graphics, getX(), getY(), getWidth(), getHeight(), fill, border);

            int textW = font.width(getMessage());
            int textX = getX() + (getWidth() - textW) / 2;
            int textY = getY() + (getHeight() - font.lineHeight) / 2 + 1;
            graphics.drawString(font, getMessage(), textX, textY, TEXT_PRIMARY, false);
        }

        @Override
        public void onClick(double mouseX, double mouseY) {
            if (this.active && this.visible) {
                this.onPress.run();
            }
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput narration) {
            this.defaultButtonNarrationText(narration);
        }
    }
}
