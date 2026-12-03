package com.dps.droidpadmacos.system;

import android.os.Binder;
import android.os.IBinder;
import android.os.Process;
import android.os.SystemClock;
import android.system.Os;
import android.system.OsConstants;
import android.system.StructStat;
import java.io.File;
import java.io.FileDescriptor;
import java.io.IOException;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;

/** Started explicitly through ADB on a rooted/debug device, never by the app itself. */
// Optional shell helper: never launched by the Android 8.0 BLE backend.
@androidx.annotation.RequiresApi(27)
public final class GestureGuardServer {
    private static final String PACKAGE = "com.dps.droidpadmacos";
    private static final int DISABLE_NAVIGATION = 0x03610000; // expand, home, back, recents, search
    private static final int DISABLE_SHADE = 0x5; // notification shade and quick settings
    private static final long LEASE_TIMEOUT_MS = 1200;
    private final int appUid;
    private final int userId;
    private final File directory;
    private final IBinder token = new Binder();
    private final Object service;
    private final Method disable;
    private final Method disable2;
    private boolean enabled;

    private GestureGuardServer(int uid) throws Exception {
        appUid = uid;
        userId = uid / 100000;
        File appDirectory = new File("/data/user/" + userId + "/" + PACKAGE);
        if (uid % 100000 < 10000 || Os.stat(appDirectory.getPath()).st_uid != uid) {
            throw new SecurityException("App UID does not match the installed package");
        }
        directory = new File(appDirectory, "files/gesture-guard");
        Class<?> manager = Class.forName("android.os.ServiceManager");
        IBinder binder = (IBinder) manager.getMethod("getService", String.class).invoke(null, "statusbar");
        Class<?> stub = Class.forName("com.android.internal.statusbar.IStatusBarService$Stub");
        service = stub.getMethod("asInterface", IBinder.class).invoke(null, binder);
        Class<?> api = Class.forName("com.android.internal.statusbar.IStatusBarService");
        disable = api.getMethod("disableForUser", int.class, IBinder.class, String.class, int.class);
        disable2 = api.getMethod("disable2ForUser", int.class, IBinder.class, String.class, int.class);
    }

    private boolean ownedRegularFile(File file) {
        try {
            StructStat stat = Os.lstat(file.getPath());
            return stat.st_uid == appUid && OsConstants.S_ISREG(stat.st_mode) && stat.st_size <= 128;
        } catch (Exception ignored) {
            return false;
        }
    }

    private FileDescriptor openOwned(File file, int mode) throws Exception {
        FileDescriptor descriptor = Os.open(file.getPath(), mode | OsConstants.O_NOFOLLOW | OsConstants.O_CLOEXEC, 0);
        try {
            StructStat stat = Os.fstat(descriptor);
            if (stat.st_uid == appUid && OsConstants.S_ISREG(stat.st_mode) && stat.st_size <= 128) return descriptor;
        } catch (Exception failure) {
            Os.close(descriptor);
            throw failure;
        }
        Os.close(descriptor);
        return null;
    }

    private boolean hasFreshLease() {
        try {
            StructStat stat = Os.lstat(directory.getPath());
            if (stat.st_uid != appUid || !OsConstants.S_ISDIR(stat.st_mode)) return false;
            File[] files = directory.listFiles();
            if (files == null) return false;
            long now = SystemClock.uptimeMillis();
            for (File file : files) {
                if (!file.getName().startsWith("lease-") || file.getName().endsWith(".tmp")) continue;
                if (!ownedRegularFile(file)) continue;
                try {
                    FileDescriptor descriptor = openOwned(file, OsConstants.O_RDONLY);
                    if (descriptor == null) continue;
                    try {
                        byte[] bytes = new byte[129];
                        int count = Os.read(descriptor, bytes, 0, bytes.length);
                        if (count < 1 || count > 128) continue;
                        String[] fields = new String(bytes, 0, count, StandardCharsets.UTF_8).trim().split(" ");
                        if (fields.length != 2) continue;
                        int pid = Integer.parseInt(fields[0]);
                        long age = now - Long.parseLong(fields[1]);
                        if (age >= 0 && age <= LEASE_TIMEOUT_MS && Os.stat("/proc/" + pid).st_uid == appUid) return true;
                    } finally {
                        // Android streams borrow a supplied FileDescriptor; Os.open owns this one.
                        Os.close(descriptor);
                    }
                } catch (Exception ignored) {
                    // A disappearing, malformed or stale file cannot keep navigation disabled.
                }
            }
        } catch (Exception ignored) {
            // Missing app data or a changed installation must restore navigation.
        }
        return false;
    }

    private void setEnabled(boolean value) throws Exception {
        disable.invoke(service, value ? DISABLE_NAVIGATION : 0, token, PACKAGE + ".GestureGuard", userId);
        disable2.invoke(service, value ? DISABLE_SHADE : 0, token, PACKAGE + ".GestureGuard", userId);
        enabled = value;
    }

    private void publishStatus() {
        File status = new File(directory, "status");
        if (!ownedRegularFile(status)) return;
        try {
            FileDescriptor descriptor = openOwned(status, OsConstants.O_WRONLY);
            if (descriptor == null) return;
            try {
                Os.ftruncate(descriptor, 0);
                byte[] bytes = (SystemClock.uptimeMillis() + " " + (enabled ? "1" : "0") + "\n").getBytes(StandardCharsets.UTF_8);
                int offset = 0;
                while (offset < bytes.length) {
                    int count = Os.write(descriptor, bytes, offset, bytes.length - offset);
                    if (count <= 0) throw new IOException("Unable to publish guard status");
                    offset += count;
                }
            } finally {
                Os.close(descriptor);
            }
        } catch (Exception ignored) {
            // The app treats a missing status as unavailable.
        }
    }

    private void run() throws Exception {
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            try { setEnabled(false); } catch (Exception ignored) { }
        }));
        System.out.println("READY uid=" + appUid + " watchdog=" + LEASE_TIMEOUT_MS + "ms");
        try {
            while (true) {
                boolean requested = hasFreshLease();
                if (requested != enabled) setEnabled(requested);
                publishStatus();
                Thread.sleep(100);
            }
        } finally {
            setEnabled(false);
        }
    }

    public static void main(String[] args) throws Exception {
        if (Process.myUid() != 0 || args.length != 1) {
            throw new SecurityException("Start using the documented ADB root helper command");
        }
        new GestureGuardServer(Integer.parseInt(args[0])).run();
    }
}
