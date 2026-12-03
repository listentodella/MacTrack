package com.dps.droidpadmacos.system;

import android.os.IBinder;
import android.os.Process;
import android.os.SystemClock;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/** Backlight only: display power and touch input remain on. No arbitrary sysfs paths. */
public final class RootBacklight implements AutoCloseable {
    private Hardware hardware;
    private java.lang.Process worker;
    private DataOutputStream commands;
    private int restoreBrightness;
    private boolean failed;
    private boolean dark;
    private boolean restoreOnClose;

    public synchronized void update(long uiTimestamp) {
        dark = false;
        try {
            if (worker != null && !worker.isAlive()) {
                // SIGKILL cannot run the worker's finally block; its supervisor restores light.
                close();
                failed = true;
            }
            if (uiTimestamp < 0) failed = false;
            if (worker == null) {
                if (uiTimestamp < 0 || failed) return;
                hardware = new Hardware(null);
                restoreBrightness = hardware.read();
                if (restoreBrightness <= 0) return;
                worker = new ProcessBuilder("/system/bin/app_process", "/system/bin",
                        "--nice-name=DroidPadBacklight", Worker.class.getName(),
                        Integer.toString(restoreBrightness), hardware.brightness.getPath())
                        .redirectOutput(new File("/dev/null")).redirectError(new File("/dev/null")).start();
                commands = new DataOutputStream(worker.getOutputStream());
            }
            int current = hardware.read();
            if (current > 0) restoreBrightness = current;
            if (uiTimestamp >= 0) restoreOnClose = true;
            else if (current > 0) restoreOnClose = false;
            // Timestamp still originates on the UI thread; a stalled supervisor cannot renew it.
            commands.writeLong(uiTimestamp);
            commands.writeInt(restoreBrightness);
            commands.flush();
            if (uiTimestamp < 0 && restoreOnClose) {
                // Menu/exit must also work if the worker itself has stalled.
                hardware.restore(restoreBrightness);
                restoreOnClose = false;
            }
            dark = uiTimestamp >= 0 && current == 0;
        } catch (Exception failure) {
            close();
            failed = true;
        }
    }

    public synchronized boolean isDark() { return dark; }

    @Override public synchronized void close() {
        dark = false;
        try { if (commands != null) commands.close(); } catch (Exception ignored) { }
        commands = null;
        if (worker != null) {
            // EOF makes the worker restore. Do not kill it while it is performing cleanup.
            try { worker.waitFor(300, TimeUnit.MILLISECONDS); } catch (Exception ignored) { }
            try { if (restoreOnClose) hardware.restore(restoreBrightness); } catch (Exception ignored) { }
            worker = null;
        }
        restoreOnClose = false;
    }

    private static final class Hardware {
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

        int read() throws Exception {
            int value = readNumber(brightness);
            if (value < 0 || value > maximum) throw new IllegalStateException("Invalid brightness");
            return value;
        }

        void write(int value) throws Exception {
            if (value < 0 || value > maximum) throw new IllegalArgumentException("Invalid brightness");
            try (FileOutputStream out = new FileOutputStream(brightness)) {
                out.write((value + "\n").getBytes(StandardCharsets.US_ASCII));
            }
        }

        void restore(int value) throws Exception {
            // Let Android retain ownership if it has already changed brightness or powered off.
            if (value > 0 && value <= maximum && read() == 0 && (Boolean) interactive.invoke(power)) write(value);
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
            if ((Process.myUid() != 0 && Process.myUid() != 2000) || args.length != 2) throw new SecurityException("Privileged worker only");
            Hardware hardware = new Hardware(args[1]);
            restoreBrightness = Integer.parseInt(args[0]);
            if (restoreBrightness <= 0 || restoreBrightness > hardware.maximum) throw new IllegalArgumentException();
            GuardLease lease = new GuardLease();
            AtomicBoolean closed = new AtomicBoolean(false);
            AtomicBoolean owned = new AtomicBoolean(false);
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
                try { if (owned.get()) hardware.restore(restoreBrightness); } catch (Exception ignored) { }
            }));
            try {
                int zeroAttempts = 0;
                int stableLevel = -1;
                long stableSince = 0;
                while (!closed.get()) {
                    if (lease.active(SystemClock.uptimeMillis())) {
                        int level = hardware.read();
                        if (level != 0) {
                            if (level != stableLevel) {
                                stableLevel = level;
                                stableSince = SystemClock.uptimeMillis();
                            }
                            // Android's brightness ramp can overwrite the first few writes.
                            // Let it settle so both processes retain the actual minimum as backup,
                            // rather than restoring an obsolete intermediate ramp value after failure.
                            if (SystemClock.uptimeMillis() - stableSince >= 300) {
                                if (++zeroAttempts > 20) throw new IllegalStateException("Backlight did not accept zero");
                                hardware.write(0);
                                owned.set(true);
                            }
                        } else {
                            zeroAttempts = 0;
                            stableLevel = -1;
                        }
                    } else if (owned.get()) {
                        hardware.restore(restoreBrightness);
                        owned.set(false);
                        zeroAttempts = 0;
                        stableLevel = -1;
                    }
                    Thread.sleep(100);
                }
            } finally {
                if (owned.get()) hardware.restore(restoreBrightness);
            }
        }
    }
}
