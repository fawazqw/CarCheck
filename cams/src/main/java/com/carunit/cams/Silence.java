package com.carunit.cams;

/**
 * Decides when to say that the alerts have stopped because there is no position, and when to say
 * they are back. Short gaps and the usual half minute after the car is switched on say nothing. No
 * Android classes, so it is tested on its own.
 */
final class Silence {
    static final int NOTHING = 0;
    static final int LOST = 1;
    static final int BACK = 2;
    /** The unit slept meanwhile: take down what was said, without a word. */
    static final int FORGET = 3;

    /** After the car was moving, a gap this long is already hundreds of metres without alerts. */
    static final long MOVING = 12_000L;
    /** Standing or just switched on: the receiver is given time to find its satellites. */
    static final long WAITING = 60_000L;

    private long since = -1;
    private long lastLook = -1;
    private long lastAwake;
    private float lastKmh;
    private boolean had;
    private boolean told;

    /** Whether the alerts are off now and the driver has been told. */
    boolean told() {
        return told;
    }

    /**
     * Every few seconds. now counts the unit's sleep, awake doesn't: when they part, the unit was
     * asleep, which starts the waiting over.
     */
    int look(long now, long awake, boolean fix, float kmh) {
        boolean slept = lastLook >= 0 && (now - lastLook) - (awake - lastAwake) > 10_000L;
        lastLook = now;
        lastAwake = awake;
        if (since < 0 || slept) {
            since = now;
            had = false;
            if (told) {
                told = false;
                return FORGET;
            }
        }
        if (fix) {
            since = now;
            had = true;
            lastKmh = kmh;
            if (!told) return NOTHING;
            told = false;
            return BACK;
        }
        if (told) return NOTHING;
        long wait = had && lastKmh >= 20 ? MOVING : WAITING;
        if (now - since < wait) return NOTHING;
        told = true;
        return LOST;
    }
}
