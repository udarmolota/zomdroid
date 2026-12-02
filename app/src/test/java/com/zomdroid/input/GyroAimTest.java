package com.zomdroid.input;

import static org.junit.Assert.assertEquals;

import android.view.Surface;

import org.junit.Before;
import org.junit.Test;

public class GyroAimTest {
    private static final int LX = 0, RX = 2, RY = 3, LT = 4;
    private final float[] game = new float[6];
    private GyroAim aim;

    @Before
    public void setUp() {
        aim = new GyroAim((axis, value) -> game[axis] = value);
        aim.start(null, true, 1f, false);   // no context: no sensor, the test feeds the turns itself
    }

    @Test
    public void otherAxesPassUntouched() {
        aim.axis(LX, 0.7f);
        aim.axis(LT, 1f);
        assertEquals(0.7f, game[LX], 0f);
        assertEquals(1f, game[LT], 0f);
    }

    @Test
    public void nothingTurnsWithoutTheStickOrWhileThePhoneIsStill() {
        aim.turned(1f, 0.1f);                  // stick at rest: no stance, nothing to turn
        assertEquals(0f, game[RX], 0f);
        aim.axis(RX, 1f);
        aim.turned(0.01f, 0.1f);               // held still: below the dead zone
        assertEquals(1f, game[RX], 0f);
        assertEquals(0f, game[RY], 0f);
    }

    @Test
    public void aTurnToTheLeftTurnsTheAimCounterClockwise() {
        aim.axis(RX, 1f);                      // aiming right
        // A quarter turn to the left: from right to up, and up is -1 on the stick's y.
        for (int i = 0; i < 100; i++) aim.turned((float) (Math.PI / 2), 0.01f);
        assertEquals(0f, game[RX], 0.01f);
        assertEquals(-1f, game[RY], 0.01f);
    }

    @Test
    public void theTurnRidesOnTheStickAndKeepsItsDeflection() {
        aim.axis(RX, 0.5f);
        for (int i = 0; i < 100; i++) aim.turned((float) (Math.PI / 2), 0.01f);
        aim.axis(RY, 0f);                      // the stick reports again: still turned
        assertEquals(0f, game[RX], 0.01f);
        assertEquals(-0.5f, game[RY], 0.01f);
    }

    @Test
    public void lettingTheStickGoDropsTheTurn() {
        aim.axis(RX, 1f);
        aim.turned(1f, 0.5f);
        aim.axis(RX, 0f);                      // stance over
        assertEquals(0f, game[RX], 0f);
        assertEquals(0f, game[RY], 0.001f);
        aim.axis(RX, 1f);                      // a new stance starts from the stick alone
        assertEquals(1f, game[RX], 0f);
    }

    @Test
    public void bothWaysOfTurningCountInEitherLandscape() {
        float[] wheel = {0f, 0f, 1f}, upAxis = {1f, 0f, 0f};
        assertEquals(1f, GyroAim.turnRate(wheel, Surface.ROTATION_90), 0f);
        assertEquals(1f, GyroAim.turnRate(upAxis, Surface.ROTATION_90), 0f);
        assertEquals(-1f, GyroAim.turnRate(upAxis, Surface.ROTATION_270), 0f);
    }
}
