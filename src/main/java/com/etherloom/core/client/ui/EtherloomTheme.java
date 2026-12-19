package com.etherloom.core.client.ui;

import com.etherloom.core.config.EtherloomConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;

import java.util.List;

/**
 * Unified Frosted Acrylic Glass (Style 3) + Modular Bento (Style 4) design token engine
 * supporting fixed Day, fixed Night, and smooth in-game Day/Night Auto-Rotation.
 * <p>
 * Every color smoothly cross-fades at 60 FPS across sunrise/sunset and manual toggles,
 * keeping all Etherloom screens and HUD overlays visually cohesive.
 */
public final class EtherloomTheme {

    private static float currentDarkness = -1.0f;
    private static float themeSwitchPulse = 0.0f;
    private static float themeIconSpin = 0.0f;
    private static float themeBtnHover = 0.0f;

    private EtherloomTheme() {
    }

    /**
     * Triggers the tactile icon spin &amp; expanding glow ring when cycling Day/Night/Auto themes.
     */
    public static void triggerThemeSwitchAnim() {
        themeSwitchPulse = 1.0f;
        themeIconSpin = -110.0f;
    }

    /**
     * Advances the smooth day/night darkness interpolation factor and theme button micro-motion.
     */
    public static void tick(float dt) {
        float clampedDt = Mth.clamp(dt, 0.001f, 0.08f);
        if (themeSwitchPulse > 0.0f) {
            themeSwitchPulse = Math.max(0.0f, themeSwitchPulse - clampedDt * 2.8f);
        }
        if (Math.abs(themeIconSpin) > 0.25f) {
            themeIconSpin = UiMotion.expLerp(themeIconSpin, 0.0f, 14.0f, clampedDt);
        } else {
            themeIconSpin = 0.0f;
        }

        float target = computeTargetDarkness();
        if (currentDarkness < 0.0f) {
            currentDarkness = target;
            return;
        }
        float speed = 1.0f - (float) Math.exp(-8.5 * clampedDt);
        currentDarkness = Mth.lerp(speed, currentDarkness, target);
        if (Math.abs(currentDarkness - target) < 0.002f) {
            currentDarkness = target;
        }
    }

    /**
     * Returns current darkness factor in {@code [0.0 = Daylight, 1.0 = Night]}.
     */
    public static float darkness() {
        if (currentDarkness < 0.0f) {
            currentDarkness = computeTargetDarkness();
        }
        return currentDarkness;
    }

    /**
     * Discrete bucket used by dirty-checked HUD FBOs so overlays re-render smoothly during
     * sunrise/sunset/theme switches and stay 0-redraw while steady.
     */
    public static int darknessBucket() {
        return Math.round(darkness() * 64.0f);
    }

    public static boolean isDarkDominant() {
        return darkness() >= 0.5f;
    }

    public static float computeTargetDarkness() {
        String mode = EtherloomConfig.getGuiThemeMode();
        if (EtherloomConfig.GUI_THEME_DAY.equals(mode)) {
            return 0.0f;
        }
        if (EtherloomConfig.GUI_THEME_NIGHT.equals(mode)) {
            return 1.0f;
        }
        Minecraft mc = Minecraft.getInstance();
        Level level = mc.level;
        if (level == null) {
            return 0.0f;
        }
        if (!level.dimensionType().hasSkyLight()) {
            return 1.0f; // Nether / End naturally adopt Nocturne glass
        }
        long dayTime = Math.floorMod(level.getDayTime(), 24_000L);
        // Full daylight: 600..11800 -> 0.0
        if (dayTime >= 600L && dayTime <= 11_800L) {
            return 0.0f;
        }
        // Dusk transition: 11800..13200 -> 0.0..1.0
        if (dayTime > 11_800L && dayTime < 13_200L) {
            return smoothstep((dayTime - 11_800L) / 1_400.0f);
        }
        // Full night: 13200..22800 -> 1.0
        if (dayTime >= 13_200L && dayTime <= 22_800L) {
            return 1.0f;
        }
        // Dawn transition: 22800..24000 and 0..600 -> 1.0..0.0
        float dawnProg = dayTime >= 22_800L
                ? (dayTime - 22_800L) / 1_800.0f
                : (1_200L + dayTime) / 1_800.0f;
        return 1.0f - smoothstep(dawnProg);
    }

    private static float smoothstep(float t) {
        float c = Mth.clamp(t, 0.0f, 1.0f);
        return c * c * (3.0f - 2.0f * c);
    }

    // ==================== FROSTED ACRYLIC GLASS SHELL (STYLE 3) ====================

    public static int scrimColor(float easedAlpha) {
        int dayA = Math.round(easedAlpha * 34.0f);
        int nightA = Math.round(easedAlpha * 102.0f);
        int a = Math.round(Mth.lerp(darkness(), dayA, nightA));
        int rgb = blendRgb(0x0F172A, 0x050812, darkness());
        return (Mth.clamp(a, 0, 255) << 24) | rgb;
    }

    public static int glassShellTop() {
        return blendArgb(0xD8F6FAFF, 0xDF161F33, darkness());
    }

    public static int glassShellBottom() {
        return blendArgb(0xC6EAF1FA, 0xD20C111E, darkness());
    }

    public static int glassHeaderTop() {
        return blendArgb(0xE2F9FCFF, 0xE61B253C, darkness());
    }

    public static int glassHeaderBottom() {
        return blendArgb(0xD2EEF4FC, 0xDC131A2C, darkness());
    }

    public static int glassBorder() {
        return blendArgb(0xECFFFFFF, 0x4E8DB4E8, darkness());
    }

    public static int glassInnerGlowLeft() {
        return blendArgb(0x3660A5FA, 0x2838BDF8, darkness());
    }

    public static int glassInnerGlowRight() {
        return blendArgb(0x30A78BFA, 0x2A818CF8, darkness());
    }

    public static int shadowRgb() {
        return blendRgb(0x1E293B, 0x020617, darkness());
    }

    public static int windowShadowAlpha() {
        return Math.round(Mth.lerp(darkness(), 38.0f, 92.0f));
    }

    public static int cardShadowAlpha() {
        return Math.round(Mth.lerp(darkness(), 16.0f, 44.0f));
    }

    // ==================== BENTO SURFACES & CONTROLS (STYLE 4) ====================

    public static int cardFill() {
        return blendArgb(0xEDFFFFFF, 0xDD172033, darkness());
    }

    public static int cardHoverFill() {
        return blendArgb(0xF6FFFFFF, 0xE81E2A42, darkness());
    }

    public static int cardSubtleFill() {
        return blendArgb(0xB8F1F5FB, 0xB8111827, darkness());
    }

    public static int cardBorder() {
        return blendArgb(0xCCDCE5F2, 0x55435B80, darkness());
    }

    public static int divider() {
        return blendArgb(0xB8DCE5F2, 0x4A3A4F70, darkness());
    }

    public static int softBtnFill() {
        return blendArgb(0xD8EDF2F9, 0xCC1E293E, darkness());
    }

    public static int softBtnHover() {
        return blendArgb(0xE8E2EAF6, 0xE2273551, darkness());
    }

    public static int segmentTrack() {
        return blendArgb(0xBFE6EDF7, 0xC4101726, darkness());
    }

    public static int segmentActiveFill() {
        return blendArgb(0xF8FFFFFF, 0xEE23314D, darkness());
    }

    public static int trackBg() {
        return blendArgb(0xD6E0E8F4, 0xCC25334C, darkness());
    }

    public static int switchOff() {
        return blendArgb(0xFFCBD4E2, 0xFF334155, darkness());
    }

    public static int switchKnob() {
        return 0xFFFFFFFF;
    }

    // ==================== TYPOGRAPHY ====================

    public static int textPrimary() {
        return blendArgb(0xFF0F172A, 0xFFF1F5F9, darkness());
    }

    public static int textSecondary() {
        return blendArgb(0xFF475569, 0xFFA6B6CC, darkness());
    }

    public static int textMuted() {
        return blendArgb(0xFF7B8BA1, 0xFF6E809B, darkness());
    }

    // ==================== SEMANTIC ACCENTS ====================

    public static int accentPrimary() {
        return blendArgb(0xFF2F76F6, 0xFF4C92FF, darkness());
    }

    public static int accentPrimaryHover() {
        return blendArgb(0xFF2563EB, 0xFF60A5FA, darkness());
    }

    public static int accentSoftFill() {
        return blendArgb(0xDDEAF2FF, 0x442F76F6, darkness());
    }

    public static int accentSoftBorder() {
        return blendArgb(0xCCBBD6FD, 0x804C92FF, darkness());
    }

    public static int accentText() {
        return blendArgb(0xFF2563EB, 0xFF7CB7FF, darkness());
    }

    public static int emeraldFill() {
        return blendArgb(0xFF10B981, 0xFF14C38E, darkness());
    }

    public static int emeraldSoftFill() {
        return blendArgb(0xE6ECFDF5, 0x3D10B981, darkness());
    }

    public static int emeraldSoftBorder() {
        return blendArgb(0xFFA7F3D0, 0x7A34D399, darkness());
    }

    public static int emeraldText() {
        return blendArgb(0xFF047857, 0xFF5EEAD4, darkness());
    }

    public static int amberSoftFill() {
        return blendArgb(0xEAFFFBEB, 0x3DF59E0B, darkness());
    }

    public static int amberSoftBorder() {
        return blendArgb(0xFFFDE68A, 0x7DFBBF24, darkness());
    }

    public static int amberText() {
        return blendArgb(0xFFB45309, 0xFFFCD34D, darkness());
    }

    public static int dangerText() {
        return blendArgb(0xFFC83737, 0xFFFCA5A5, darkness());
    }

    public static int dangerSoftFill() {
        return blendArgb(0xECFEECEC, 0x42EF4444, darkness());
    }

    public static int dangerSoftBorder() {
        return blendArgb(0xFFF5B8B8, 0x80F87171, darkness());
    }

    public static int infoBadgeBg() {
        return blendArgb(0xFFBDC7D6, 0xFF3E4F6B, darkness());
    }

    public static int scrollThumb() {
        return blendArgb(0xCC7BAEF8, 0xAA4D7AC9, darkness());
    }

    public static int toastFill(int alpha) {
        int rgb = blendRgb(0x1E293B, 0xE2E8F0, darkness());
        return (Mth.clamp(alpha, 0, 255) << 24) | rgb;
    }

    public static int toastText(int alpha) {
        int rgb = blendRgb(0xFFFFFF, 0x0F172A, darkness());
        return (Mth.clamp(alpha, 0, 255) << 24) | rgb;
    }

    public static int tooltipFill() {
        return blendArgb(0xF2FFFFFF, 0xEE131B2D, darkness());
    }

    public static int tooltipBorder() {
        return blendArgb(0xE0D4DFEE, 0x705875A0, darkness());
    }

    public static int hudCardFill(float alphaFactor) {
        int dayCol = 0xE6F8FBFF;
        int nightCol = 0xDE131B2D;
        int base = blendArgb(dayCol, nightCol, darkness());
        int a = Math.round(((base >>> 24) & 0xFF) * Mth.clamp(alphaFactor, 0.0f, 1.0f));
        return (a << 24) | (base & 0x00FFFFFF);
    }

    public static int hudCardBorder(float alphaFactor) {
        int base = blendArgb(0xECFFFFFF, 0x607CA0D4, darkness());
        int a = Math.round(((base >>> 24) & 0xFF) * Mth.clamp(alphaFactor, 0.0f, 1.0f));
        return (a << 24) | (base & 0x00FFFFFF);
    }

    // ==================== COLOR-CODED BENTO DOMAIN TILES (STYLE 4) ====================

    public static int bentoTileFill(int accentRgb, boolean enabled, boolean selected, boolean hover) {
        return bentoTileFillSmooth(accentRgb, enabled ? 1.0f : 0.0f, selected ? 1.0f : 0.0f, hover ? 1.0f : 0.0f);
    }

    public static int bentoTileFillSmooth(int accentRgb, float enabledAmt, float selectAmt, float hoverAmt) {
        int accent = 0xFF000000 | (accentRgb & 0xFFFFFF);
        float d = darkness();
        float en = Mth.clamp(enabledAmt, 0.0f, 1.0f);
        float sel = Mth.clamp(selectAmt, 0.0f, 1.0f);
        float hov = Mth.clamp(hoverAmt, 0.0f, 1.0f);

        int dayOff = blendArgb(0xD4EFF3F9, 0xE6F5F7FB, hov);
        int nightOff = blendArgb(0xCC131B2B, 0xE01C263B, hov);
        int offCol = blendArgb(dayOff, nightOff, d);

        float dayMix = Mth.lerp(Math.max(sel, hov * 0.55f), 0.09f, 0.18f);
        float nightMix = Mth.lerp(Math.max(sel, hov * 0.55f), 0.13f, 0.26f);
        int dayOn = blendArgb(0xEEFFFFFF, (0xEE << 24) | (accent & 0xFFFFFF), dayMix);
        int nightOn = blendArgb(0xDF161F32, (0xE6 << 24) | (accent & 0xFFFFFF), nightMix);
        int onCol = blendArgb(dayOn, nightOn, d);

        return blendArgb(offCol, onCol, en);
    }

    public static int bentoTileBorder(int accentRgb, boolean enabled, boolean selected, boolean hover) {
        return bentoTileBorderSmooth(accentRgb, enabled ? 1.0f : 0.0f, selected ? 1.0f : 0.0f, hover ? 1.0f : 0.0f);
    }

    public static int bentoTileBorderSmooth(int accentRgb, float enabledAmt, float selectAmt, float hoverAmt) {
        int accent = 0xFF000000 | (accentRgb & 0xFFFFFF);
        float d = darkness();
        float en = Mth.clamp(enabledAmt, 0.0f, 1.0f);
        float sel = Mth.clamp(selectAmt, 0.0f, 1.0f);
        float hov = Mth.clamp(hoverAmt, 0.0f, 1.0f);

        int offSel = blendArgb(0xFF94A3B8, 0xFF64748B, d);
        int offCol = blendArgb(cardBorder(), offSel, Math.max(sel, hov * 0.45f));

        float dayMix = Mth.clamp(0.42f + hov * 0.28f + sel * 0.58f, 0.0f, 1.0f);
        float nightMix = Mth.clamp(0.48f + hov * 0.30f + sel * 0.52f, 0.0f, 1.0f);
        int dayOn = blendArgb(0xFFDCE5F2, accent, dayMix);
        int nightOn = blendArgb(0xAA2B3B58, accent, nightMix);
        int onCol = blendArgb(dayOn, nightOn, d);

        return blendArgb(offCol, onCol, en);
    }

    public static int bentoBadgeFill(int accentRgb, boolean enabled) {
        if (!enabled) {
            return softBtnFill();
        }
        int accent = 0xFF000000 | (accentRgb & 0xFFFFFF);
        int dayCol = blendArgb(0xE8FFFFFF, accent, 0.17f);
        int nightCol = blendArgb(0xCC111827, accent, 0.28f);
        return blendArgb(dayCol, nightCol, darkness());
    }

    public static int bentoAccentText(int accentRgb) {
        int r = (accentRgb >>> 16) & 0xFF;
        int g = (accentRgb >>> 8) & 0xFF;
        int b = accentRgb & 0xFF;
        int darkDay = 0xFF000000
                | (Math.round(r * 0.64f) << 16)
                | (Math.round(g * 0.64f) << 8)
                | Math.round(b * 0.64f);
        int brightNight = 0xFF000000
                | (Math.min(255, Math.round(r + (255 - r) * 0.36f)) << 16)
                | (Math.min(255, Math.round(g + (255 - g) * 0.36f)) << 8)
                | Math.min(255, Math.round(b + (255 - b) * 0.36f));
        return blendArgb(darkDay, brightNight, darkness());
    }

    public static int domainAccentRgb(String domainId) {
        return switch (domainId == null ? "" : domainId) {
            case "amethyst" -> 0x9333EA;
            case "soul" -> 0x06B6D4;
            case "blaze" -> 0xF97316;
            case "nightvision" -> 0x6366F1;
            case "sky" -> 0x38BDF8;
            case "potion" -> 0xEC4899;
            case "verdant" -> 0x10B981;
            case "omni" -> 0x3B82F6;
            default -> 0x3B82F6;
        };
    }

    public static int domainSecondaryRgb(String domainId) {
        return switch (domainId == null ? "" : domainId) {
            case "amethyst" -> 0xC084FC;
            case "soul" -> 0x38BDF8;
            case "blaze" -> 0xFBBF24;
            case "nightvision" -> 0xA78BFA;
            case "sky" -> 0x60A5FA;
            case "potion" -> 0xF472B6;
            case "verdant" -> 0x34D399;
            case "omni" -> 0xA855F7;
            default -> 0x60A5FA;
        };
    }

    // ==================== SHARED THEME TOGGLE WIDGET ====================

    /**
     * Renders the crisp circular Sun / Moon / Auto Day-Night toggle button used in the top-right
     * header of all Etherloom screens, with smooth hover illumination, icon rotation, and ripple pulse.
     */
    public static void drawThemeToggleButton(
            GuiGraphics graphics,
            float x,
            float y,
            float size,
            boolean hover
    ) {
        themeBtnHover = UiMotion.expLerp(themeBtnHover, hover ? 1.0f : 0.0f, 16.0f, 0.016f);
        float cx = x + size * 0.5f;
        float cy = y + size * 0.5f;
        int bg = blendArgb(softBtnFill(), accentSoftFill(), Math.max(themeBtnHover, themeSwitchPulse * 0.65f));
        int border = blendArgb(cardBorder(), accentSoftBorder(), Math.max(themeBtnHover, themeSwitchPulse));

        if (themeSwitchPulse > 0.02f) {
            float rippleR = size * (0.52f + (1.0f - themeSwitchPulse) * 0.36f);
            int rippleA = Math.round(themeSwitchPulse * 145.0f);
            SmoothVectorGui.strokeCircle(graphics, cx, cy, rippleR, 1.15f, withAlpha(accentPrimary(), rippleA));
        }

        SmoothVectorGui.drawRoundedCard(graphics, x, y, size, size, size * 0.5f, bg, border);

        float popScale = 1.0f + 0.14f * (float) Math.sin(Math.PI * themeSwitchPulse) + 0.05f * themeBtnHover;
        graphics.pose().pushPose();
        graphics.pose().translate(cx, cy, 0.0f);
        if (Math.abs(themeIconSpin) > 0.1f) {
            graphics.pose().mulPose(com.mojang.math.Axis.ZP.rotationDegrees(themeIconSpin));
        }
        graphics.pose().scale(popScale, popScale, 1.0f);

        String mode = EtherloomConfig.getGuiThemeMode();
        if (EtherloomConfig.GUI_THEME_DAY.equals(mode)) {
            int fg = blendArgb(blendArgb(0xFFD97706, 0xFFFBBF24, darkness()), 0xFFF59E0B, themeBtnHover);
            SmoothVectorGui.drawSunIcon(graphics, 0.0f, 0.0f, size * 0.28f, fg);
        } else if (EtherloomConfig.GUI_THEME_NIGHT.equals(mode)) {
            int fg = blendArgb(blendArgb(0xFF4F46E5, 0xFF93C5FD, darkness()), 0xFF60A5FA, themeBtnHover);
            SmoothVectorGui.drawMoonIcon(graphics, 0.0f, 0.0f, size * 0.27f, fg);
        } else {
            int fg = blendArgb(textSecondary(), accentPrimary(), themeBtnHover);
            SmoothVectorGui.drawAutoThemeIcon(graphics, 0.0f, 0.0f, size * 0.28f, fg);
        }
        graphics.pose().popPose();
    }

    public static List<Component> themeToggleTooltip() {
        String mode = EtherloomConfig.getGuiThemeMode();
        String titleKey = switch (mode) {
            case EtherloomConfig.GUI_THEME_DAY -> "gui.etherloom.theme.mode_day";
            case EtherloomConfig.GUI_THEME_NIGHT -> "gui.etherloom.theme.mode_night";
            default -> "gui.etherloom.theme.mode_auto";
        };
        String phaseKey = isDarkDominant()
                ? "gui.etherloom.theme.phase_night"
                : "gui.etherloom.theme.phase_day";
        return List.of(
                Component.translatable(titleKey),
                Component.translatable("gui.etherloom.theme.current_phase", Component.translatable(phaseKey)),
                Component.translatable("gui.etherloom.theme.click_hint")
        );
    }

    // ==================== COLOR UTILITIES ====================

    public static int blendArgb(int c1, int c2, float t) {
        float clamped = Mth.clamp(t, 0.0f, 1.0f);
        int a1 = (c1 >>> 24) & 0xFF, r1 = (c1 >>> 16) & 0xFF, g1 = (c1 >>> 8) & 0xFF, b1 = c1 & 0xFF;
        int a2 = (c2 >>> 24) & 0xFF, r2 = (c2 >>> 16) & 0xFF, g2 = (c2 >>> 8) & 0xFF, b2 = c2 & 0xFF;
        int a = Math.round(Mth.lerp(clamped, a1, a2));
        int r = Math.round(Mth.lerp(clamped, r1, r2));
        int g = Math.round(Mth.lerp(clamped, g1, g2));
        int b = Math.round(Mth.lerp(clamped, b1, b2));
        return (a << 24) | (r << 16) | (g << 8) | b;
    }

    public static int blendRgb(int rgb1, int rgb2, float t) {
        float clamped = Mth.clamp(t, 0.0f, 1.0f);
        int r1 = (rgb1 >>> 16) & 0xFF, g1 = (rgb1 >>> 8) & 0xFF, b1 = rgb1 & 0xFF;
        int r2 = (rgb2 >>> 16) & 0xFF, g2 = (rgb2 >>> 8) & 0xFF, b2 = rgb2 & 0xFF;
        int r = Math.round(Mth.lerp(clamped, r1, r2));
        int g = Math.round(Mth.lerp(clamped, g1, g2));
        int b = Math.round(Mth.lerp(clamped, b1, b2));
        return (r << 16) | (g << 8) | b;
    }

    public static int withAlpha(int argb, int alpha) {
        return (Mth.clamp(alpha, 0, 255) << 24) | (argb & 0x00FFFFFF);
    }
}
