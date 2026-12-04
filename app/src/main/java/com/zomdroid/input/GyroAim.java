package com.zomdroid.input;

import android.content.Context;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.view.Display;
import android.view.Surface;
import android.view.WindowManager;

/**
 * Gyroscope aiming for the gamepad mode (PROTOTYPE). In gamepad mode the game puts the character
 * in its combat stance and aims where the right stick points. While the right stick is pushed,
 * turning the phone adds to its direction: the stick sets the aim roughly, the phone finishes it.
 * Letting the stick go drops the added turn. For the game it is still a right stick.
 *
 * Every gamepad axis value, from a physical pad or the on-screen one, passes through
 * {@link #axis}. The sensor is listened to only while the right stick is pushed.
 */
public final class GyroAim implements SensorEventListener {
    /** Where the axis values go; replaced in tests. */
    interface Out { void axis(int axis, float value); }

    /** Stick deflection that counts as "the player is aiming with it". */
    static final float STICK_ON = 0.35f;
    /** Turn rate (rad/s) below which the phone counts as held still. */
    static final float RATE_DEAD = 0.03f;
    public static final float SENSITIVITY_MIN = 0.5f, SENSITIVITY_MAX = 10f, SENSITIVITY_DEFAULT = 2f;

    private static final int RX = GLFWBinding.GAMEPAD_AXIS_RX.code, RY = GLFWBinding.GAMEPAD_AXIS_RY.code;

    private static final GyroAim INSTANCE = new GyroAim(InputNativeInterface::sendJoystickAxis);

    public static GyroAim get() { return INSTANCE; }

    private final Out out;
    private boolean enabled, inverted;
    private float sensitivity = SENSITIVITY_DEFAULT;

    /** The real right stick. */
    private float rx, ry;
    /** The right stick is pushed: the character is in its stance and the phone may turn the aim. */
    private boolean aiming;
    /** Turn added by the phone since the stick was pushed, radians, y down like the stick axes. */
    private double offset;

    private SensorManager sensors;
    private Sensor gyro;
    private Display display;
    private boolean listening;
    private long lastEventNs;

    GyroAim(Out out) { this.out = out; }

    /** Game on screen: take the instance's settings. Call from the UI thread. */
    public synchronized void start(Context context, boolean enabled, float sensitivity, boolean inverted) {
        this.enabled = enabled;
        this.sensitivity = Math.max(SENSITIVITY_MIN, Math.min(SENSITIVITY_MAX, sensitivity));
        this.inverted = inverted;
        if (enabled && sensors == null && context != null) {
            Context app = context.getApplicationContext();
            sensors = (SensorManager) app.getSystemService(Context.SENSOR_SERVICE);
            gyro = sensors == null ? null : sensors.getDefaultSensor(Sensor.TYPE_GYROSCOPE);
            WindowManager wm = (WindowManager) context.getSystemService(Context.WINDOW_SERVICE);
            display = wm == null ? null : wm.getDefaultDisplay();
        }
        updateListening();
    }

    /** Game left the screen: no sensor, and the game gets its real right stick back. */
    public synchronized void stop() {
        enabled = false;
        if (offset != 0) {
            offset = 0;
            out.axis(RX, rx);
            out.axis(RY, ry);
        }
        aiming = false;
        updateListening();
    }

    /** A gamepad axis value on its way to the game. */
    public synchronized void axis(int axis, float value) {
        if (axis != RX && axis != RY) {
            out.axis(axis, value);
            return;
        }
        if (axis == RX) rx = value; else ry = value;
        boolean now = enabled && inUse(rx, ry);
        if (now != aiming) {
            boolean turned = offset != 0;
            aiming = now;
            offset = 0;   // a new stance starts from the stick alone
            updateListening();
            if (turned) {   // the other axis still carries our turn: give the game both real ones
                out.axis(RX, rx);
                out.axis(RY, ry);
                return;
            }
        }
        if (aiming && offset != 0) {
            sendStick();
        } else {
            out.axis(axis, value);
        }
    }

    private static boolean inUse(float x, float y) {
        return x * x + y * y > STICK_ON * STICK_ON;
    }

    /** The real stick turned by the phone's offset; its deflection stays the player's. */
    private void sendStick() {
        double c = Math.cos(offset), s = Math.sin(offset);
        out.axis(RX, (float) (rx * c - ry * s));
        out.axis(RY, (float) (rx * s + ry * c));
    }

    /**
     * The phone turned: {@code rate} rad/s for {@code dt} seconds, positive to the left
     * (counter-clockwise for the player).
     */
    synchronized void turned(float rate, float dt) {
        if (!enabled || !aiming) return;
        if (Math.abs(rate) < RATE_DEAD) return;
        // y is down on the screen, so a turn to the left makes the angle smaller.
        offset -= (inverted ? -rate : rate) * dt * sensitivity;
        sendStick();
    }

    private void updateListening() {
        boolean want = enabled && aiming && gyro != null;
        if (want == listening) return;
        listening = want;
        lastEventNs = 0;
        if (want) sensors.registerListener(this, gyro, SensorManager.SENSOR_DELAY_GAME);
        else if (sensors != null) sensors.unregisterListener(this);
    }

    @Override
    public void onSensorChanged(SensorEvent event) {
        if (event.sensor.getType() != Sensor.TYPE_GYROSCOPE) return;
        long last = lastEventNs;
        lastEventNs = event.timestamp;
        if (last == 0) return;
        float dt = (event.timestamp - last) * 1e-9f;
        if (dt <= 0 || dt > 0.1f) return;   // a gap: not a turn
        turned(turnRate(event.values, display == null ? Surface.ROTATION_90 : display.getRotation()), dt);
    }

    /**
     * How fast the phone turns to the left, from the raw gyroscope axes. Two motions count and
     * add up: turning it like a steering wheel (around the axis out of the screen), and turning
     * left-right around the screen's vertical axis, which in landscape is the device's x axis,
     * pointing up or down by the rotation. Tilting towards or away from the player is ignored.
     */
    static float turnRate(float[] v, int rotation) {
        float up = rotation == Surface.ROTATION_270 ? -v[0]
                : rotation == Surface.ROTATION_90 ? v[0]
                : rotation == Surface.ROTATION_180 ? -v[1] : v[1];
        return v[2] + up;
    }

    @Override
    public void onAccuracyChanged(Sensor sensor, int accuracy) {}
}
