package com.dps.droidpadmacos.system;

import android.os.Build;
import android.os.Process;
import android.os.SystemClock;
import android.system.Os;
import android.system.OsConstants;
import android.system.StructStat;
import android.util.Log;
import java.io.*;
import java.nio.channels.FileLock;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/** Raddy P1's verified global three-finger screenshot switch, leased by the touchpad UI. */
public final class VendorScreenshotGuard implements AutoCloseable {
    private java.lang.Process worker;
    private DataOutputStream commands;
    private boolean suppressed;
    private boolean failed;

    private static boolean supported() {
        return "Raddy".equalsIgnoreCase(Build.MANUFACTURER)
                && "Raddy P1".equalsIgnoreCase(Build.MODEL);
    }

    public VendorScreenshotGuard() {
        if (supported()) recover();
    }

    private static void recover() {
        try (Journal journal = Journal.open()) {
            if (journal != null) new TemporarySetting(journal).close();
        } catch (Exception failure) {
            Log.w("VendorScreenshotGuard", "Screenshot setting recovery deferred", failure);
        }
    }

    public synchronized void update(long timestamp) {
        if (!supported()) return;
        long now = SystemClock.uptimeMillis();
        if (timestamp < 0 || timestamp > now || now - timestamp > GuardLease.TIMEOUT_MS) {
            close();
            failed = false;
            return;
        }
        try {
            if (worker != null && !worker.isAlive()) {
                close();
                failed = true;
            }
            if (failed) return;
            if (worker == null) {
                worker = new ProcessBuilder("/system/bin/app_process", "/system/bin",
                        "--nice-name=DroidPadScreenshotGuard", Worker.class.getName())
                        .redirectError(new File("/dev/null")).start();
                commands = new DataOutputStream(worker.getOutputStream());
            }
            commands.writeLong(timestamp);
            commands.flush();
            InputStream replies = worker.getInputStream();
            while (replies.available() > 0) suppressed = replies.read() == 1;
        } catch (Exception failure) {
            close();
            failed = true;
            Log.w("VendorScreenshotGuard", "Vendor screenshot protection unavailable", failure);
        }
    }

    public synchronized boolean suppressed() { return suppressed; }

    @Override public synchronized void close() {
        suppressed = false;
        if (worker == null) return;
        try { if (commands != null) commands.close(); } catch (Exception ignored) { }
        commands = null;
        try {
            if (!worker.waitFor(500, TimeUnit.MILLISECONDS)) {
                worker.destroyForcibly();
                worker.waitFor(500, TimeUnit.MILLISECONDS);
            }
        } catch (Exception ignored) { }
        worker = null;
        recover(); // A killed worker cannot run finally; its durable snapshot survives.
    }

    /** File lock serializes all helper instances; recovery never races an active worker. */
    private static final class Journal implements TemporarySetting.Store, AutoCloseable {
        private final File directory;
        private final RandomAccessFile lockFile;
        private final FileLock lock;

        private Journal(File directory, RandomAccessFile lockFile, FileLock lock) {
            this.directory = directory;
            this.lockFile = lockFile;
            this.lock = lock;
        }

        static Journal open() throws Exception {
            File directory = new File("/data/local/tmp/droidpad-three-finger");
            try { Os.mkdir(directory.getPath(), 0700); }
            catch (android.system.ErrnoException existing) {
                if (existing.errno != OsConstants.EEXIST) throw existing;
            }
            StructStat stat = Os.lstat(directory.getPath());
            if (!OsConstants.S_ISDIR(stat.st_mode) || stat.st_uid != Process.myUid()
                    || (stat.st_mode & 0077) != 0) throw new SecurityException("Untrusted recovery directory");
            File path = new File(directory, "lock");
            path.createNewFile();
            stat = Os.lstat(path.getPath());
            if (!OsConstants.S_ISREG(stat.st_mode) || stat.st_uid != Process.myUid())
                throw new SecurityException("Untrusted recovery lock");
            RandomAccessFile file = new RandomAccessFile(path, "rw");
            try {
                FileLock lock = file.getChannel().tryLock();
                if (lock != null) return new Journal(directory, file, lock);
            } catch (Exception failure) { file.close(); throw failure; }
            file.close();
            return null;
        }

        private static String setting(String... args) throws Exception {
            String[] command = new String[args.length + 1];
            command[0] = "/system/bin/settings";
            System.arraycopy(args, 0, command, 1, args.length);
            java.lang.Process process = new ProcessBuilder(command).redirectErrorStream(true).start();
            try {
                if (!process.waitFor(2, TimeUnit.SECONDS)) throw new IOException("Settings command timed out");
                ByteArrayOutputStream bytes = new ByteArrayOutputStream();
                byte[] buffer = new byte[512];
                try (InputStream in = process.getInputStream()) {
                    int count;
                    while ((count = in.read(buffer)) != -1) {
                        if (bytes.size() + count > 4096) throw new IOException("Unexpected settings reply");
                        bytes.write(buffer, 0, count);
                    }
                }
                if (process.exitValue() != 0) throw new IOException("Settings access denied");
                return new String(bytes.toByteArray(), StandardCharsets.UTF_8).trim();
            } finally { process.destroyForcibly(); }
        }

        @Override public String read() throws Exception {
            String value = setting("get", "global", "three_finger_screenshot");
            if (!"null".equals(value) && !value.matches("-?[0-9]+")) throw new IOException("Invalid settings reply");
            return value;
        }
        @Override public void write(String value) throws Exception {
            if (!"0".equals(value) && !"1".equals(value)) throw new IllegalArgumentException();
            String reply = setting("put", "global", "three_finger_screenshot", value);
            if (!reply.isEmpty()) throw new IOException("Settings write failed: " + reply);
        }
        @Override public String saved() throws Exception {
            File file = new File(directory, "original");
            if (!file.exists()) return null;
            StructStat stat = Os.lstat(file.getPath());
            if (!OsConstants.S_ISREG(stat.st_mode) || stat.st_uid != Process.myUid() || stat.st_size != 1)
                throw new SecurityException("Invalid recovery journal");
            try (FileInputStream in = new FileInputStream(file)) { return Character.toString((char) in.read()); }
        }
        @Override public void save(String value) throws Exception {
            File temporary = new File(directory, "original.tmp");
            // The directory is private to the authorized shell/root identity.
            try (FileOutputStream out = new FileOutputStream(temporary)) {
                out.write(value.getBytes(StandardCharsets.US_ASCII));
                out.getFD().sync();
            }
            if (!temporary.renameTo(new File(directory, "original"))) throw new IOException("Journal rename failed");
        }
        @Override public void clear() throws Exception {
            File file = new File(directory, "original");
            if (file.exists() && !file.delete()) throw new IOException("Journal cleanup failed");
        }
        @Override public void close() throws Exception {
            try { lock.release(); } finally { lockFile.close(); }
        }
    }

    /** EOF or an expired UI heartbeat restores the setting if the supervisor disappears or stalls. */
    public static final class Worker {
        public static void main(String[] args) throws Exception {
            if (!supported() || (Process.myUid() != 2000 && Process.myUid() != 0) || args.length != 0)
                throw new SecurityException("Verified device and helper identity required");
            try (Journal journal = Journal.open()) {
                if (journal == null) return;
                try (TemporarySetting session = new TemporarySetting(journal)) {
                    session.close();
                    GuardLease lease = new GuardLease();
                    AtomicBoolean closed = new AtomicBoolean(false);
                    Thread input = new Thread(() -> {
                        try (DataInputStream in = new DataInputStream(System.in)) {
                            while (true) {
                                if (!lease.renew(in.readLong(), SystemClock.uptimeMillis())) lease.clear();
                            }
                        } catch (Exception ignored) {
                        } finally { lease.clear(); closed.set(true); }
                    }, "screenshot-lease");
                    input.setDaemon(true);
                    input.start();
                    boolean attempted = false;
                    boolean previous = false;
                    try {
                        while (!closed.get()) {
                            boolean active = lease.active(SystemClock.uptimeMillis());
                            if (active && !attempted) { attempted = true; session.acquire(); }
                            if (!active) { session.close(); attempted = false; }
                            if (previous != session.acquired()) {
                                previous = session.acquired();
                                System.out.write(previous ? 1 : 0);
                                System.out.flush();
                            }
                            Thread.sleep(100);
                        }
                    } finally { session.close(); }
                }
            }
        }
    }
}
