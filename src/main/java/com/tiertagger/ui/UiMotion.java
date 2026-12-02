package com.tiertagger.ui;

import net.minecraft.util.Mth;

public final class UiMotion {
    private UiMotion() {
    }

    public static float deltaSeconds(long prevNanos, long nowNanos) {
        if (prevNanos <= 0L || nowNanos <= prevNanos) {
            return 0.016f;
        }
        float dt = (nowNanos - prevNanos) / 1_000_000_000.0f;
        return Mth.clamp(dt, 0.0f, 0.05f);
    }

    public static float damp(float current, float target, float speed, float dt) {
        if (dt <= 0.0f) {
            return current;
        }
        float factor = 1.0f - (float) Math.exp(-speed * dt);
        return current + (target - current) * factor;
    }

    public static double damp(double current, double target, double speed, double dt) {
        if (dt <= 0.0) {
            return current;
        }
        double factor = 1.0 - Math.exp(-speed * dt);
        return current + (target - current) * factor;
    }

    public static float easeOutCubic(float t) {
        float clamped = Mth.clamp(t, 0.0f, 1.0f);
        float inv = 1.0f - clamped;
        return 1.0f - inv * inv * inv;
    }

    public static int lerpColor(int fromArgb, int toArgb, float t) {
        float clamped = Mth.clamp(t, 0.0f, 1.0f);
        int a1 = (fromArgb >>> 24) & 0xFF;
        int r1 = (fromArgb >>> 16) & 0xFF;
        int g1 = (fromArgb >>> 8) & 0xFF;
        int b1 = fromArgb & 0xFF;

        int a2 = (toArgb >>> 24) & 0xFF;
        int r2 = (toArgb >>> 16) & 0xFF;
        int g2 = (toArgb >>> 8) & 0xFF;
        int b2 = toArgb & 0xFF;

        int a = Math.round(a1 + (a2 - a1) * clamped);
        int r = Math.round(r1 + (r2 - r1) * clamped);
        int g = Math.round(g1 + (g2 - g1) * clamped);
        int b = Math.round(b1 + (b2 - b1) * clamped);
        return (a << 24) | (r << 16) | (g << 8) | b;
    }

    public static int withAlpha(int argb, int alpha) {
        int clamped = Mth.clamp(alpha, 0, 255);
        return (clamped << 24) | (argb & 0x00FFFFFF);
    }

    public static int scaleAlpha(int argb, float factor) {
        int a = (argb >>> 24) & 0xFF;
        return withAlpha(argb, Math.round(a * Mth.clamp(factor, 0.0f, 1.0f)));
    }
}
