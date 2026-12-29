package com.tiertagger.wheel;

import java.util.List;

/** Slice order and pointer maths for the kit wheel. Slice 0 is centred at the top, the rest follow clockwise. */
public final class KitWheelModel {
    public static final String ALL = "All";
    public static final List<String> KITS = List.of(
            ALL, "Sword", "Axe", "NethPot", "UHC", "DiaPot", "Crystal", "SMP", "Mace", "Spear");
    public static final int NONE = -1;

    private static final double STEP = Math.PI * 2.0 / KITS.size();

    private KitWheelModel() {}

    /** Returns the slice the pointer aims at, or {@link #NONE} while it is inside the dead zone. */
    public static int sliceAt(double x, double y, double deadZone) {
        if (x * x + y * y < deadZone * deadZone) return NONE;
        return Math.floorMod((int) Math.round(Math.atan2(x, -y) / STEP), KITS.size());
    }

    /** Clockwise angle of a slice centre in radians, measured from straight up. */
    public static double centreAngle(int slice) {
        return slice * STEP;
    }

    public static double sliceAngle() {
        return STEP;
    }

    /** Distance from a point to the slice's edge, ignoring the gap between slices. Negative outside the slice. */
    static double depthInSlice(int slice, double x, double y, double inner, double outer) {
        double r = Math.hypot(x, y);
        double offCentre = Math.abs(Math.IEEEremainder(Math.atan2(x, -y) - centreAngle(slice), Math.PI * 2.0));
        return Math.min(r * Math.sin(STEP / 2 - offCentre), Math.min(outer - r, r - inner));
    }

    public static int indexOf(String kit) {
        for (int i = 0; i < KITS.size(); i++) {
            if (KITS.get(i).equalsIgnoreCase(kit)) return i;
        }
        return 0;
    }
}
