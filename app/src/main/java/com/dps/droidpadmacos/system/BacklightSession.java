package com.dps.droidpadmacos.system;

/** One worker's reversible backlight/touch-power session, driven by the UI lease. */
final class BacklightSession implements AutoCloseable {
    interface Display {
        int read() throws Exception;
        void write(int level) throws Exception;
        boolean interactive() throws Exception;
        void restore(int level) throws Exception;
    }

    private final Display display;
    private final TouchPowerGuard touch;
    private boolean owned;
    private boolean acquired;
    private boolean dark;
    private int restoreLevel;
    private int stableLevel = -1;
    private long stableSince;
    private long acquiringSince;
    private int zeroAttempts;

    BacklightSession(Display display, TouchPowerGuard touch, int restoreLevel) {
        this.display = display;
        this.touch = touch;
        this.restoreLevel = restoreLevel;
    }

    synchronized boolean step(long now, boolean requested, int backupLevel) throws Exception {
        if (backupLevel <= 0) throw new IllegalArgumentException("Positive fallback brightness required");
        restoreLevel = backupLevel;
        if (!requested || !display.interactive()) {
            close();
            return false;
        }
        try {
            if (!acquired) {
                acquiringSince = now;
                acquired = true;
                touch.acquire();
            }
            if (!touch.isAwake()) {
                // A driver that ignores the hold (including a later display-driven sleep)
                // cannot keep the screen dark. Never repeatedly fight it with wake writes.
                if (owned || now - acquiringSince >= 500) throw new IllegalStateException("Touch did not stay awake");
                return false;
            }
            int level = display.read();
            if (level > 0) {
                dark = false;
                restoreLevel = level;
                if (level != stableLevel) {
                    stableLevel = level;
                    stableSince = now;
                }
                if (now - stableSince >= 300) {
                    if (++zeroAttempts > 20) throw new IllegalStateException("Backlight did not accept zero");
                    owned = true; // Arm cleanup before the write, including partial writes.
                    display.write(0);
                    if (!touch.isAwake()) throw new IllegalStateException("Touch slept when backlight turned off");
                    dark = display.read() == 0;
                }
            } else {
                // Zero without our write may be a system transition; do not claim ownership.
                dark = owned;
                zeroAttempts = 0;
                stableLevel = -1;
            }
            return dark;
        } catch (Exception failure) {
            try { close(); } catch (Exception cleanup) { failure.addSuppressed(cleanup); }
            throw failure;
        }
    }

    @Override public synchronized void close() throws Exception {
        dark = false;
        // Restore light first, then allow normal touch power management again.
        try {
            if (owned) display.restore(restoreLevel);
            owned = false;
        } finally {
            touch.close();
            acquired = false;
            zeroAttempts = 0;
            stableLevel = -1;
        }
    }
}
