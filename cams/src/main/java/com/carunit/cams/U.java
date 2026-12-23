package com.carunit.cams;

/** The shared look, with this app's own colours. */
final class U extends com.carunit.shared.U {
    static final int WARN = 0xFFF5B83D;
    static final int BAD = 0xFFFF5A4F;
    static final int BELT = 0xFF5AA9E6;
    static final int SIGNAL = 0xFFF2C14E;
    static final int MAYBE = 0xFF8E8E8E;
    static final int SIGN_RED = 0xFFD7261E;
    static final int FIXED = 0xFFB98AF0;

    static int typeColor(int type) {
        switch (type) {
            case Site.BELT:
                return BELT;
            case Site.SIGNAL:
                return SIGNAL;
            case Site.FIXED:
                return FIXED;
            case Site.LIMIT:
                return SIGN_RED;
            default:
                return ACCENT;
        }
    }
}
