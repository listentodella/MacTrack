package com.dps.droidpadmacos.system;

import android.os.IBinder;
import android.os.Process;
import android.os.SystemClock;
import android.util.Log;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/** Prefer backlight off while holding observable touch runtime power active. */
public final class RootBacklight implements AutoCloseable {
    private Hardware hardware;
    private TouchPowerGuard touch;
    private java.lang.Process worker;
    private DataOutputStream commands;
    private int restoreBrightness;
    private boolean failed;
    private boolean dark;
    private boolean restoreOnClose;

    public synchronized void update(long uiTimestamp) {
        dark = false;
        if (uiTimestamp < 0) {
            close();
            return;
        }
        try {
            if (worker != null && !worker.isAlive()) {
                // SIGKILL cannot run the worker's finally block; its supervisor restores light.
                close();
                failed = true;
            }
            if (worker == null) {
                if (failed) return;
                hardware = new Hardware(null);
                touch = TouchPowerGuard.discover();
                restoreBrightness = hardware.read();
                if (restoreBrightness <= 0) return;
                touch.armRestore();
                worker = new ProcessBuilder("/system/bin/app_process", "/system/bin",
                        "--nice-name=DroidPadBacklight", Worker.class.getName(),
                        Integer.toString(restoreBrightness), hardware.brightness.getPath(),
                        touch.device.getPath(), touch.originalControl)
                        .redirectOutput(new File("/dev/null")).redirectError(new File("/dev/null")).start();
                commands = new DataOutputStream(worker.getOutputStream());
            }
            int current = hardware.read();
            if (current > 0) restoreBrightness = current;
            restoreOnClose = true;
            // Timestamp still originates on the UI thread; a stalled supervisor cannot renew it.
            commands.writeLong(uiTimestamp);
            commands.writeInt(restoreBrightness);
            commands.flush();
            dark = current == 0 && touch.isAwake();
        } catch (Exception failure) {
            close();
            failed = true;
            Log.w("DroidPadBacklight", "Using minimum brightness: " + failure.getMessage());
        }
    }

    public synchronized boolean isDark() { return dark; }

    @Override public synchronized void close() {
        dark = false;
        try { if (commands != null) commands.close(); } catch (Exception ignored) { }
        commands = null;
        if (worker != null) {
            // EOF normally restores both resources. A stalled child cannot be reused;
            // stop it before the supervisor restores from its independent snapshots.
            try {
                if (!worker.waitFor(300, TimeUnit.MILLISECONDS)) {
                    worker.destroyForcibly();
                    if (!worker.waitFor(300, TimeUnit.MILLISECONDS)) failed = true;
                }
            } catch (Exception ignored) { failed = true; }
            try { if (restoreOnClose) hardware.restore(restoreBrightness); } catch (Exception ignored) { }
            worker = null;
        }
        try { if (touch != null) touch.close(); } catch (Exception ignored) { }
        restoreOnClose = false;
    }

    private static final class Hardware implements BacklightSession.Display {
        private final File brightness;
        private final int maximum;
        private final Object power;
        private final Method interactive;

        Hardware(String selectedPath) throws Exception {
            File selected = null;
            int limit = 0;
            for (File node : BacklightNodes.discover(new File("/sys/class/backlight"), new File("/sys/class/leds"))) {
                if (!node.canRead() || !node.canWrite()) continue;
                if (selectedPath != null && !node.getPath().equals(selectedPath)) continue;
                try {
                    int max = readNumber(new File(node.getParentFile(), "max_brightness"));
                    int current = readNumber(node);
                    if (max <= 0 || max > 1000000 || current <= 0 || current > max) continue;
                    // Multiple lit panels are ambiguous; fall back rather than darkening another display.
                    if (selected != null) throw new IllegalStateException("Multiple active backlights");
                    selected = node;
                    limit = max;
                } catch (java.io.IOException | NumberFormatException ignored) { }
            }
            if (selected == null) throw new IllegalStateException("No accessible active backlight");
            brightness = selected;
            maximum = limit;
            Class<?> manager = Class.forName("android.os.ServiceManager");
            IBinder binder = (IBinder) manager.getMethod("getService", String.class).invoke(null, "power");
            power = Class.forName("android.os.IPowerManager$Stub").getMethod("asInterface", IBinder.class).invoke(null, binder);
            interactive = Class.forName("android.os.IPowerManager").getMethod("isInteractive");
        }

        @Override public int read() throws Exception {
            int value = readNumber(brightness);
            if (value < 0 || value > maximum) throw new IllegalStateException("Invalid brightness");
            return value;
        }

        @Override public void write(int value) throws Exception {
            if (value < 0 || value > maximum) throw new IllegalArgumentException("Invalid brightness");
            try (FileOutputStream out = new FileOutputStream(brightness)) {
                out.write((value + "\n").getBytes(StandardCharsets.US_ASCII));
            }
        }

        @Override public boolean interactive() throws Exception { return (Boolean) interactive.invoke(power); }

        @Override public void restore(int value) throws Exception {
            // Let Android retain ownership if it has already changed brightness or powered off.
            if (value > 0 && value <= maximum && read() == 0 && interactive()) write(value);
        }

        private static int readNumber(File file) throws Exception {
            try (FileInputStream in = new FileInputStream(file)) {
                byte[] bytes = new byte[64];
                int count = in.read(bytes);
                if (count <= 0 || count == bytes.length) throw new IllegalStateException("Invalid backlight value");
                return Integer.parseInt(new String(bytes, 0, count, StandardCharsets.US_ASCII).trim());
            }
        }
    }

    /** A separate watchdog restores brightness on supervisor death (pipe EOF) or stall. */
    public static final class Worker {
        private static volatile int restoreBrightness;

        public static void main(String[] args) throws Exception {
            if ((Process.myUid() != 0 && Process.myUid() != 2000) || args.length != 4) throw new SecurityException("Privileged worker only");
            Hardware hardware = new Hardware(args[1]);
            TouchPowerGuard touch = TouchPowerGuard.discover();
            if (!touch.device.getPath().equals(args[2]) || !touch.originalControl.equals(args[3]))
                throw new SecurityException("Touch controller or power policy changed");
            restoreBrightness = Integer.parseInt(args[0]);
            if (restoreBrightness <= 0 || restoreBrightness > hardware.maximum) throw new IllegalArgumentException();
            GuardLease lease = new GuardLease();
            AtomicBoolean closed = new AtomicBoolean(false);
            BacklightSession session = new BacklightSession(hardware, touch, restoreBrightness);
            Thread input = new Thread(() -> {
                try (DataInputStream in = new DataInputStream(System.in)) {
                    while (true) {
                        long timestamp = in.readLong();
                        int level = in.readInt();
                        if (level <= 0 || level > hardware.maximum) break;
                        restoreBrightness = level;
                        if (!lease.renew(timestamp, SystemClock.uptimeMillis())) lease.clear();
                    }
                } catch (Exception ignored) {
                    // Parent death closes the pipe, even when it cannot run a shutdown hook.
                } finally {
                    lease.clear();
                    closed.set(true);
                }
            }, "backlight-lease");
            input.setDaemon(true);
            input.start();
            Runtime.getRuntime().addShutdownHook(new Thread(() -> {
                try { session.close(); } catch (Exception ignored) { }
            }));
            try {
                while (!closed.get()) {
                    long now = SystemClock.uptimeMillis();
                    session.step(now, lease.active(now), restoreBrightness);
                    Thread.sleep(100);
                }
            } catch (Exception failure) {
                Log.w("DroidPadBacklight", "Minimum brightness required: " + failure.getMessage());
                throw failure;
            } finally {
                session.close();
            }
        }
    }
}
