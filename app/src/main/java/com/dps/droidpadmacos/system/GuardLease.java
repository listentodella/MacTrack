package com.dps.droidpadmacos.system;

/** Monotonic timestamps originate on the app's UI thread, never in its IO worker. */
public final class GuardLease {
    public static final long TIMEOUT_MS = 1200;
    private long renewedAt = -1;

    public synchronized boolean renew(long timestamp, long now) {
        if (timestamp < 0 || timestamp > now || now - timestamp > TIMEOUT_MS) return false;
        renewedAt = timestamp;
        return true;
    }

    public synchronized boolean active(long now) {
        return renewedAt >= 0 && now >= renewedAt && now - renewedAt <= TIMEOUT_MS;
    }

    public synchronized void clear() { renewedAt = -1; }
}
