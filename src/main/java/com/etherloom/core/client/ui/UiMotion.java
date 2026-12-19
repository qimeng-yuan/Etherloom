package com.etherloom.core.client.ui;

import net.minecraft.util.Mth;

import java.util.Map;

/**
 * Resolution- and framerate-independent 60 FPS motion helpers shared across all Etherloom
 * Frosted Acrylic Glass &amp; Bento screens.
 */
public final class UiMotion {

    private UiMotion() {
    }

    /**
     * Critically-damped exponential interpolation with a crisp snap threshold so cached FBOs
     * settle cleanly without infinite tail drift.
     */
    public static float expLerp(float current, float target, float speed, float dt) {
        float clampedDt = Mth.clamp(dt, 0.001f, 0.08f);
        float factor = 1.0f - (float) Math.exp(-speed * clampedDt);
        float next = Mth.lerp(factor, current, target);
        return Math.abs(next - target) < 0.002f ? target : next;
    }

    public static double expLerp(double current, double target, float speed, float dt) {
        float clampedDt = Mth.clamp(dt, 0.001f, 0.08f);
        double factor = 1.0 - Math.exp(-speed * clampedDt);
        double next = current + (target - current) * factor;
        return Math.abs(next - target) < 0.08 ? target : next;
    }

    /**
     * Advances a named scalar in {@code map} smoothly toward {@code target} at {@code speed}.
     */
    public static float animateKey(Map<String, Float> map, String key, float target, float speed, float dt) {
        Float prev = map.get(key);
        if (prev == null) {
            map.put(key, target);
            return target;
        }
        float next = expLerp(prev, target, speed, dt);
        map.put(key, next);
        return next;
    }

    public static float easeOutCubic(float t) {
        float c = Mth.clamp(t, 0.0f, 1.0f);
        float inv = 1.0f - c;
        return 1.0f - inv * inv * inv;
    }

    public static float easeOutQuint(float t) {
        float c = Mth.clamp(t, 0.0f, 1.0f);
        float inv = 1.0f - c;
        return 1.0f - inv * inv * inv * inv * inv;
    }

    /**
     * Gentle ease-out with tiny tactile overshoot (~3.5%) suited for micro pop-ins.
     */
    public static float easeOutSoftBack(float t) {
        float c = Mth.clamp(t, 0.0f, 1.0f);
        float inv = c - 1.0f;
        float s = 0.85f;
        return 1.0f + (s + 1.0f) * inv * inv * inv + s * inv * inv;
    }

    /**
     * Computes staggered cubic-out entrance progress in {@code [0, 1]} for item {@code index}
     * driven by a normalized master transition progress {@code masterProgress}.
     */
    public static float stagger(float masterProgress, int index, float delayStep, float span) {
        float start = index * delayStep;
        float local = Mth.clamp((masterProgress - start) / Math.max(0.05f, span), 0.0f, 1.0f);
        return easeOutCubic(local);
    }

    /**
     * Toast visibility alpha in {@code [0, 1]} with smooth 200ms fade-in and 480ms fade-out.
     */
    public static float toastAlpha(long ageMs, long totalMs) {
        if (ageMs < 0L || ageMs >= totalMs) {
            return 0.0f;
        }
        long fadeInMs = 200L;
        long fadeOutMs = 480L;
        if (ageMs < fadeInMs) {
            return easeOutCubic(ageMs / (float) fadeInMs);
        }
        if (ageMs > totalMs - fadeOutMs) {
            return easeOutCubic((totalMs - ageMs) / (float) fadeOutMs);
        }
        return 1.0f;
    }

    /**
     * Toast vertical slide offset in pixels (rises from +10px on entry, sinks +6px on exit).
     */
    public static float toastSlideY(long ageMs, long totalMs) {
        long fadeInMs = 240L;
        long fadeOutMs = 480L;
        if (ageMs < fadeInMs) {
            float p = easeOutSoftBack(ageMs / (float) fadeInMs);
            return (1.0f - p) * 10.0f;
        }
        if (ageMs > totalMs - fadeOutMs) {
            float p = 1.0f - ((totalMs - ageMs) / (float) fadeOutMs);
            return p * p * 6.5f;
        }
        return 0.0f;
    }

    /**
     * Liquid sliding segmented pill indicator that glides smoothly across tab/mode bars.
     */
    public static final class SlidingPill {
        private float x;
        private float w;
        private boolean initialized;

        public void update(float targetX, float targetW, float dt) {
            if (!initialized) {
                this.x = targetX;
                this.w = targetW;
                this.initialized = true;
                return;
            }
            this.x = expLerp(this.x, targetX, 20.0f, dt);
            this.w = expLerp(this.w, targetW, 20.0f, dt);
        }

        public void reset() {
            this.initialized = false;
        }

        public float x() {
            return x;
        }

        public float w() {
            return w;
        }

        public boolean isInitialized() {
            return initialized;
        }
    }
}
