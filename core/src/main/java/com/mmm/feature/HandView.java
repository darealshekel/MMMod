package com.mmm.feature;

/** First-person hand scale and translation about the lower grip, in camera space. */
public final class HandView {
    private HandView() {}

    public static float scale(double size) {
        return Double.isFinite(size) ? (float) Math.max(0.0, Math.min(1.5, size)) : 1.0F;
    }

    // Scaling at the camera origin cancels out in perspective. Keep two-handed maps centered.
    public static float offsetX(float scale, boolean right, boolean centered) {
        if (centered) return 0.0F;
        float grip = scale > 1.0F ? 0.76F : 0.52F;
        return (right ? grip : -grip) * (1.0F - scale);
    }

    public static float offsetY(float scale) {
        return -0.46F * (1.0F - scale);
    }

    public static float offsetZ(float scale) {
        return -0.68F * (1.0F - scale);
    }
}
