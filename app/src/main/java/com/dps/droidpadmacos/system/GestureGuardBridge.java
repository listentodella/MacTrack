package com.dps.droidpadmacos.system;

import android.os.Process;
import android.os.IBinder;
import android.os.SystemClock;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.InetAddress;
import java.security.SecureRandom;
import java.security.MessageDigest;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.SynchronousQueue;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.ConcurrentHashMap;

/** Launched from the installed APK by on-device ADB. Does not require root. */
public final class GestureGuardBridge {
    public static final int VERSION = 5;
    public static final String PACKAGE = "com.dps.droidpadmacos";
    private static final ConcurrentHashMap<Socket, Long> darkLeases = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<Socket, Long> gestureLeases = new ConcurrentHashMap<>();
    private static final RootBacklight backlight = new RootBacklight();
    private static final VendorScreenshotGuard screenshot = new VendorScreenshotGuard();

    private static void serve(Socket socket, int uid, byte[] secret) {
        try (Socket connection = socket) {
            connection.setSoTimeout(2000);
            connection.setTcpNoDelay(true);
            DataInputStream input = new DataInputStream(connection.getInputStream());
            DataOutputStream output = new DataOutputStream(connection.getOutputStream());
            byte[] serverNonce = new byte[32];
            new SecureRandom().nextBytes(serverNonce);
            output.write(serverNonce);
            output.flush();
            byte[] clientNonce = new byte[32];
            byte[] clientProof = new byte[32];
            input.readFully(clientNonce);
            input.readFully(clientProof);
            if (!MessageDigest.isEqual(clientProof, GuardAuthentication.proof(secret, "client", serverNonce, clientNonce))) return;
            output.write(GuardAuthentication.proof(secret, "server", serverNonce, clientNonce));
            try (SystemBarGuard guard = new SystemBarGuard(uid)) {
                GuardLease lease = new GuardLease();
                ScheduledExecutorService watchdog = Executors.newSingleThreadScheduledExecutor();
                watchdog.scheduleAtFixedRate(() -> {
                    synchronized (guard) {
                        if (guard.enabled() && !lease.active(SystemClock.uptimeMillis())) guard.close();
                    }
                }, 100, 100, TimeUnit.MILLISECONDS);
                try {
                    output.writeInt(VERSION);
                    output.writeInt(Process.myUid());
                    output.flush();
                    while (true) {
                        int command = input.readUnsignedByte();
                        long timestamp = command == 1 || command == 3 ? input.readLong() : 0;
                        boolean dark = command == 3 && input.readBoolean();
                        boolean enabled;
                        synchronized (guard) {
                            if (command == 0) { lease.clear(); guard.close(); darkLeases.remove(socket); gestureLeases.remove(socket); }
                            else if (command == 1 || command == 3) {
                                boolean fresh = lease.renew(timestamp, SystemClock.uptimeMillis());
                                if (!fresh) lease.clear();
                                guard.setEnabled(fresh);
                                if (fresh) gestureLeases.put(socket, timestamp);
                                else gestureLeases.remove(socket);
                                if (fresh && dark) darkLeases.put(socket, timestamp);
                                else darkLeases.remove(socket);
                            } else if (command != 2) return;
                            enabled = guard.enabled();
                        }
                        // Never block the watchdog while waiting for a client to read.
                        output.writeBoolean(enabled);
                        if (command == 3) output.writeBoolean(dark && backlight.isDark());
                        if (command == 3) output.writeBoolean(enabled && screenshot.suppressed());
                        output.flush();
                    }
                } finally { watchdog.shutdownNow(); }
            }
        } catch (Exception failure) {
            // Disconnect, unsupported firmware or IO failure releases this connection's token.
            if (!(failure instanceof java.io.IOException)) android.util.Log.e("LocalGuardBridge", "System guard unavailable", failure);
        } finally {
            darkLeases.remove(socket);
            gestureLeases.remove(socket);
        }
    }

    public static void main(String[] args) throws Exception {
        if (Process.myUid() != 2000 && Process.myUid() != 0) throw new SecurityException("ADB identity required");
        if (args.length != 2) throw new IllegalArgumentException("Expected app UID and local port");
        int uid = Integer.parseInt(args[0]);
        int port = Integer.parseInt(args[1]);
        byte[] hex = new byte[64];
        new DataInputStream(System.in).readFully(hex);
        byte[] secret = new byte[32];
        for (int i = 0; i < 32; i++) {
            int a = Character.digit((char) hex[i * 2], 16), b = Character.digit((char) hex[i * 2 + 1], 16);
            if (a < 0 || b < 0) throw new IllegalArgumentException("Invalid authentication key");
            secret[i] = (byte) (a * 16 + b);
        }
        java.util.Arrays.fill(hex, (byte) 0);
        IBinder binder = (IBinder) Class.forName("android.os.ServiceManager")
                .getMethod("getService", String.class).invoke(null, "package");
        Object packages = Class.forName("android.content.pm.IPackageManager$Stub")
                .getMethod("asInterface", IBinder.class).invoke(null, binder);
        Class<?> api = Class.forName("android.content.pm.IPackageManager");
        int actualUid;
        try {
            actualUid = (Integer) api.getMethod("getPackageUid", String.class, long.class, int.class)
                    .invoke(packages, PACKAGE, 0L, uid / 100000);
        } catch (NoSuchMethodException olderAndroid) {
            actualUid = (Integer) api.getMethod("getPackageUid", String.class, int.class, int.class)
                    .invoke(packages, PACKAGE, 0, uid / 100000);
        }
        if (uid != actualUid || uid % 100000 < 10000) throw new SecurityException("Installed app UID mismatch");
        ThreadPoolExecutor workers = new ThreadPoolExecutor(0, 8, 30, TimeUnit.SECONDS, new SynchronousQueue<>());
        ScheduledExecutorService backlightWatchdog = Executors.newSingleThreadScheduledExecutor();
        backlightWatchdog.scheduleAtFixedRate(() -> {
            long now = SystemClock.uptimeMillis(), latest = -1;
            for (long timestamp : darkLeases.values()) {
                if (timestamp <= now && now - timestamp <= GuardLease.TIMEOUT_MS) latest = Math.max(latest, timestamp);
            }
            backlight.update(latest);
            long latestGesture = -1;
            for (long timestamp : gestureLeases.values()) {
                if (timestamp <= now && now - timestamp <= GuardLease.TIMEOUT_MS) latestGesture = Math.max(latestGesture, timestamp);
            }
            screenshot.update(latestGesture);
        }, 0, 100, TimeUnit.MILLISECONDS);
        Runtime.getRuntime().addShutdownHook(new Thread(() -> { backlight.close(); screenshot.close(); }));
        try (ServerSocket server = new ServerSocket(port, 8, InetAddress.getByName("127.0.0.1"))) {
            server.setSoTimeout(1000);
            java.io.File source = new java.io.File(System.getenv("CLASSPATH"));
            System.out.println("DROIDPAD_GUARD_READY");
            while (source.isFile()) {
                try {
                    Socket socket = server.accept();
                    try { workers.execute(() -> serve(socket, uid, secret)); }
                    catch (java.util.concurrent.RejectedExecutionException busy) { socket.close(); }
                } catch (java.net.SocketTimeoutException idle) {
                    // APK replacement retires this copy, including its temporary overrides.
                }
            }
        } finally {
            workers.shutdownNow();
            backlightWatchdog.shutdownNow();
            backlight.close();
            screenshot.close();
        }
    }
}
