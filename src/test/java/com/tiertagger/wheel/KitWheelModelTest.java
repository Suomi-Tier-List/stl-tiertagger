package com.tiertagger.wheel;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class KitWheelModelTest {
    @Test
    void centreIsNotASelection() {
        assertEquals(KitWheelModel.NONE, KitWheelModel.sliceAt(0, 0, 28));
        assertEquals(KitWheelModel.NONE, KitWheelModel.sliceAt(19, -19, 28));
    }

    @Test
    void pointingAtEachSliceCentreSelectsIt() {
        for (int i = 0; i < KitWheelModel.KITS.size(); i++) {
            double angle = KitWheelModel.centreAngle(i);
            assertEquals(i, KitWheelModel.sliceAt(Math.sin(angle) * 80, -Math.cos(angle) * 80, 28));
        }
    }

    @Test
    void slicesRunClockwiseFromAllAtTheTop() {
        assertEquals("All", KitWheelModel.KITS.get(KitWheelModel.sliceAt(0, -80, 28)));
        assertEquals("Sword", KitWheelModel.KITS.get(KitWheelModel.sliceAt(47, -65, 28)));
        assertEquals("DiaPot", KitWheelModel.KITS.get(KitWheelModel.sliceAt(0, 80, 28)));
        assertEquals("Spear", KitWheelModel.KITS.get(KitWheelModel.sliceAt(-47, -65, 28)));
    }

    @Test
    void edgeBetweenSlicesPicksTheNearerOne() {
        double edge = KitWheelModel.sliceAngle() / 2;
        assertEquals(0, KitWheelModel.sliceAt(Math.sin(edge - .01) * 80, -Math.cos(edge - .01) * 80, 28));
        assertEquals(1, KitWheelModel.sliceAt(Math.sin(edge + .01) * 80, -Math.cos(edge + .01) * 80, 28));
    }

    @Test
    void unknownKitFallsBackToAll() {
        assertEquals(0, KitWheelModel.indexOf(null));
        assertEquals(0, KitWheelModel.indexOf("Bow"));
        assertEquals(3, KitWheelModel.indexOf("nethpot"));
    }
}
