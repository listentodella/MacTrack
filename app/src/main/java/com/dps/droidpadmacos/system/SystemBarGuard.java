package com.dps.droidpadmacos.system;

import android.os.Binder;
import android.os.IBinder;
import java.lang.reflect.Method;

/** Each connection owns its token; releasing it never clears another app's restrictions. */
final class SystemBarGuard implements AutoCloseable {
    private final IBinder token = new Binder();
    private final Object service;
    private final Method disable;
    private final Method disable2;
    private final int user;
    private boolean enabled;

    SystemBarGuard(int uid) throws Exception {
        user = uid / 100000;
        Class<?> manager = Class.forName("android.os.ServiceManager");
        IBinder binder = (IBinder) manager.getMethod("getService", String.class).invoke(null, "statusbar");
        Class<?> api = Class.forName("com.android.internal.statusbar.IStatusBarService");
        service = Class.forName(api.getName() + "$Stub").getMethod("asInterface", IBinder.class).invoke(null, binder);
        disable = api.getMethod("disableForUser", int.class, IBinder.class, String.class, int.class);
        disable2 = api.getMethod("disable2ForUser", int.class, IBinder.class, String.class, int.class);
        setEnabled(false); // Verify permission before reporting that protection is available.
    }

    synchronized void setEnabled(boolean value) throws Exception {
        try {
            disable.invoke(service, value ? 0x03610000 : 0, token, "com.dps.droidpadmacos.Guard", user);
            disable2.invoke(service, value ? 0x5 : 0, token, "com.dps.droidpadmacos.Guard", user);
            enabled = value;
        } catch (Exception failure) {
            // A partially applied restriction must not survive an unsuccessful call.
            try { disable.invoke(service, 0, token, "com.dps.droidpadmacos.Guard", user); } catch (Exception ignored) { }
            try { disable2.invoke(service, 0, token, "com.dps.droidpadmacos.Guard", user); } catch (Exception ignored) { }
            enabled = false;
            throw failure;
        }
    }

    synchronized boolean enabled() { return enabled; }

    @Override public synchronized void close() {
        try { setEnabled(false); } catch (Exception ignored) { }
    }
}
