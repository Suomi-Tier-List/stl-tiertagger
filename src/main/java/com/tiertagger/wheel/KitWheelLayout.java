package com.tiertagger.wheel;

/**
 * Places a slice's icon, name and tier label. The block is upright but most slices are tilted, so centring it
 * pushes a corner over the slice's slanted edge. Instead it moves to the nearest spot where everything fits.
 */
final class KitWheelLayout {
    static final int CHIP_HEIGHT = TierChip.HEIGHT;
    static final int LABEL_TOP = 3;
    static final int CHIP_TOP = 15;

    private static final int LABEL_HEIGHT = 10;
    /** How far the aimed icon rises. */
    static final int ICON_LIFT = 2;
    private static final int SEARCH = 14;
    /** Space to the slice's edge that is enough, so blocks do not wander further than they need to. */
    private static final double WANTED_SPACE = 5.0;
    private static final double MOVE_COST = 0.05;

    /** Horizontal centre and top of a block, in GUI pixels from the wheel's centre. */
    record Spot(int x, int y) {}

    private KitWheelLayout() {}

    /** Pass a chip width of 0 for a slice without a tier label. */
    static Spot place(int slice, int inner, int outer, int icon, int labelWidth, int chipWidth) {
        double angle = KitWheelModel.centreAngle(slice);
        double radius = (inner + outer) / 2.0;
        int height = icon + (chipWidth > 0 ? CHIP_TOP + CHIP_HEIGHT : LABEL_TOP + LABEL_HEIGHT);
        int startX = (int) Math.round(Math.sin(angle) * radius);
        int startY = (int) Math.round(-Math.cos(angle) * radius) - height / 2;
        Spot best = null;
        double bestScore = Double.NEGATIVE_INFINITY;
        for (int dy = -SEARCH; dy <= SEARCH; dy++) {
            for (int dx = -SEARCH; dx <= SEARCH; dx++) {
                Spot spot = new Spot(startX + dx, startY + dy);
                double space = space(spot, slice, inner, outer, icon, labelWidth, chipWidth);
                double score = Math.min(space, WANTED_SPACE) - MOVE_COST * Math.hypot(dx, dy);
                if (score > bestScore) {
                    bestScore = score;
                    best = spot;
                }
            }
        }
        return best;
    }

    /** Smallest distance from the block to the slice's edge, negative when something sticks out. */
    static double space(Spot spot, int slice, int inner, int outer, int icon, int labelWidth, int chipWidth) {
        // Kit icons leave their corners empty, so a slightly smaller box is what the eye sees.
        int inset = icon / 6;
        double space = boxSpace(slice, inner, outer, spot.x() - icon / 2 + inset, spot.y() + inset - ICON_LIFT,
                icon - inset * 2, icon - inset * 2 + ICON_LIFT);
        space = Math.min(space, boxSpace(slice, inner, outer, spot.x() - labelWidth / 2, spot.y() + icon + LABEL_TOP,
                labelWidth, LABEL_HEIGHT));
        if (chipWidth > 0) {
            space = Math.min(space, boxSpace(slice, inner, outer, spot.x() - chipWidth / 2, spot.y() + icon + CHIP_TOP,
                    chipWidth, CHIP_HEIGHT));
        }
        return space;
    }

    private static double boxSpace(int slice, int inner, int outer, int x, int y, int width, int height) {
        double space = Double.POSITIVE_INFINITY;
        for (int i = 0; i <= 2; i++) {
            for (int j = 0; j <= 2; j++) {
                space = Math.min(space, KitWheelModel.depthInSlice(
                        slice, x + width * i / 2.0, y + height * j / 2.0, inner, outer));
            }
        }
        return space;
    }
}
