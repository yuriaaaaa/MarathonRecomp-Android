package com.marathonrecomp.android;

import java.io.File;
import java.util.function.Consumer;

import javax.swing.Timer;

/** Turns the first XInput controller (the Ally's own buttons count as one) into launcher key presses. */
final class Gamepad {
    enum Key { UP, DOWN, LEFT, RIGHT, A, B, X, Y, LB, RB, START }

    // XINPUT_GAMEPAD_* bits, in the order of Key.
    private static final int[] BITS = { 0x1, 0x2, 0x4, 0x8, 0x1000, 0x2000, 0x4000, 0x8000, 0x100, 0x200, 0x10 };
    private static final int FIRST_REPEAT = 380, REPEAT = 90, STICK = 16000;

    private static boolean loaded;

    /** Buttons in the low 16 bits, left stick Y and X above; -1 when no controller is connected. */
    private static native long poll();

    static {
        try {
            System.load(new File(System.getProperty("marathon.native", "launcher_native.dll")).getAbsolutePath());
            loaded = true;
        } catch (UnsatisfiedLinkError e) {
            loaded = false; // keyboard, mouse and touch still work
        }
    }

    private int previous = -1; // buttons already down when the launcher gets focus don't count
    private long nextRepeat;

    void start(java.awt.Window window, Consumer<Key> listener) {
        if (!loaded)
            return;
        new Timer(16, e -> {
            if (window.isActive())
                update(poll(), System.currentTimeMillis(), listener);
            else
                previous = -1;
        }).start();
    }

    private void update(long state, long now, Consumer<Key> listener) {
        int buttons = state < 0 ? 0 : (int) (state & 0xFFFF);
        if (state >= 0) {
            int y = (short) (state >> 16), x = (short) (state >> 32);
            if (Math.abs(y) >= Math.abs(x))
                buttons |= y > STICK ? 0x1 : y < -STICK ? 0x2 : 0;
            else
                buttons |= x < -STICK ? 0x4 : x > STICK ? 0x8 : 0;
        }
        if (previous == -1) {
            if (buttons == 0)
                previous = 0;
            return;
        }
        int pressed = buttons & ~previous;
        previous = buttons;
        if (pressed != 0)
            nextRepeat = now + FIRST_REPEAT;
        else if ((buttons & 0xF) != 0 && now >= nextRepeat) {
            pressed = buttons & 0xF;
            nextRepeat = now + REPEAT;
        }
        for (int i = 0; i < BITS.length; i++)
            if ((pressed & BITS[i]) != 0)
                listener.accept(Key.values()[i]);
    }
}
