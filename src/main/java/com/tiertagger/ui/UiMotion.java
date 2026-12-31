package com.tiertagger.ui;

import net.minecraft.util.math.MathHelper;

public final class UiMotion {
    private UiMotion() {
    }

    public static float deltaSeconds(long prevNanos, long nowNanos) {
        if (prevNanos <= 0L || nowNanos <= prevNanos) {
            return 0.016f;
        }
        float dt = (nowNanos - prevNanos) / 1_000_000_000.0f;
        return MathHelper.clamp(dt, 0.0f, 0.05f);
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
        float clamped = MathHelper.clamp(t, 0.0f, 1.0f);
        float inv = 1.0f - clamped;
        return 1.0f - inv * inv * inv;
    }

    public static float easeInCubic(float t) {
        float clamped = MathHelper.clamp(t, 0.0f, 1.0f);
        return clamped * clamped * clamped;
    }

    public static float easeInOutCubic(float t) {
        float clamped = MathHelper.clamp(t, 0.0f, 1.0f);
        return clamped < 0.5f
                ? 4.0f * clamped * clamped * clamped
                : 1.0f - (float) Math.pow(-2.0f * clamped + 2.0f, 3) / 2.0f;
    }

    public static int shakeOffset(float remainingSeconds, float durationSeconds, float amplitude) {
        if (remainingSeconds <= 0.0f || durationSeconds <= 0.0f) {
            return 0;
        }
        float progress = 1.0f - MathHelper.clamp(remainingSeconds / durationSeconds, 0.0f, 1.0f);
        float decay = 1.0f - progress;
        return Math.round((float) Math.sin(progress * Math.PI * 5.0) * amplitude * decay);
    }

    public static int lerpColor(int fromArgb, int toArgb, float t) {
        float clamped = MathHelper.clamp(t, 0.0f, 1.0f);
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
        int clamped = MathHelper.clamp(alpha, 0, 255);
        return (clamped << 24) | (argb & 0x00FFFFFF);
    }

    public static int scaleAlpha(int argb, float factor) {
        int a = (argb >>> 24) & 0xFF;
        return withAlpha(argb, Math.round(a * MathHelper.clamp(factor, 0.0f, 1.0f)));
    }

    public static final class Spring {
        private float value;
        private float velocity;
        private boolean initialized;

        public Spring() {
        }

        public Spring(float initialValue) {
            this.value = initialValue;
            this.initialized = true;
        }

        public void snap(float value) {
            this.value = value;
            this.velocity = 0.0f;
            this.initialized = true;
        }

        public float step(float target, float stiffness, float damping, float dt) {
            if (!initialized) {
                snap(target);
                return value;
            }
            if (dt <= 0.0f) {
                return value;
            }
            float remaining = Math.min(dt, 0.05f);
            while (remaining > 0.0f) {
                float sub = Math.min(remaining, 1.0f / 120.0f);
                float force = (target - value) * stiffness;
                velocity += (force - velocity * damping) * sub;
                value += velocity * sub;
                remaining -= sub;
            }
            if (Math.abs(target - value) < 0.001f && Math.abs(velocity) < 0.01f) {
                value = target;
                velocity = 0.0f;
            }
            return value;
        }

        public float value() {
            return value;
        }

        public boolean isInitialized() {
            return initialized;
        }
    }
}
