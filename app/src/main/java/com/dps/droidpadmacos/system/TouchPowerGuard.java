package com.dps.droidpadmacos.system;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

/** Linux runtime-PM adapter. Does not guess vendor registers or disable wake gestures. */
final class TouchPowerGuard implements AutoCloseable {
    interface Nodes {
        String read(File file) throws IOException;
        void write(File file, String value) throws IOException;
    }

    static final Nodes FILES = new Nodes() {
        @Override public String read(File file) throws IOException {
            try (FileInputStream in = new FileInputStream(file)) {
                byte[] bytes = new byte[128];
                int size = in.read(bytes);
                if (size <= 0 || size == bytes.length) throw new IOException("Invalid touch power attribute");
                return new String(bytes, 0, size, StandardCharsets.US_ASCII).trim();
            }
        }

        @Override public void write(File file, String value) throws IOException {
            try (FileOutputStream out = new FileOutputStream(file)) {
                out.write((value + "\n").getBytes(StandardCharsets.US_ASCII));
            }
        }
    };

    final File device;
    final String originalControl;
    private final File control;
    private final File status;
    private final Nodes nodes;
    private boolean restoreArmed;
    private boolean acquired;

    static TouchPowerGuard discover() throws IOException {
        return discover(new File("/sys/class/input"), new File("/sys/devices"));
    }

    static TouchPowerGuard discover(File inputs, File devices) throws IOException {
        File[] children = inputs.listFiles();
        if (children == null) throw new IOException("Touch input discovery unavailable");
        String root = devices.getCanonicalPath() + File.separator;
        Map<String, File> candidates = new LinkedHashMap<>();
        for (File input : children) {
            if (!input.getName().matches("input[0-9]+")) continue;
            // INPUT_PROP_DIRECT identifies a screen surface, excluding mice and touchpads.
            // An unreadable input cannot safely be dismissed as a non-screen device.
            String properties = FILES.read(new File(input, "properties"));
            String[] words = properties.split("\\s+");
            final boolean direct;
            try {
                BigInteger bitmap = new BigInteger(words[words.length - 1], 16);
                if (bitmap.signum() < 0) throw new NumberFormatException("Negative input properties");
                direct = bitmap.testBit(1);
            }
            catch (NumberFormatException failure) { throw new IOException("Invalid input properties", failure); }
            if (!direct) continue;
            File link = new File(input, "device");
            File device = link.getCanonicalFile();
            String path = device.getPath();
            // Only the input's actual controller, never its I2C/SPI bus or platform parent.
            if (!link.isDirectory() || !path.startsWith(root) || path.startsWith(root + "virtual/"))
                throw new IOException("Touch controller is not identifiable");
            candidates.put(path, device);
        }
        if (candidates.size() != 1) throw new IOException("Touch controller missing or ambiguous");
        File device = candidates.values().iterator().next();
        File control = new File(device, "power/control");
        File status = new File(device, "power/runtime_status");
        if (!control.canRead() || !control.canWrite() || !status.canRead())
            throw new IOException("Touch power controls unavailable");
        return new TouchPowerGuard(device, FILES);
    }

    TouchPowerGuard(File device, Nodes nodes) throws IOException {
        this.device = device;
        this.nodes = nodes;
        control = new File(device, "power/control");
        status = new File(device, "power/runtime_status");
        originalControl = nodes.read(control);
        if (!originalControl.equals("auto") && !originalControl.equals("on"))
            throw new IOException("Unknown touch power policy");
        readState(); // 'unsupported' is not evidence that the controller is awake.
    }

    private String readState() throws IOException {
        String value = nodes.read(status);
        if (!value.equals("active") && !value.equals("suspended") &&
                !value.equals("suspending") && !value.equals("resuming"))
            throw new IOException("Touch runtime power state unavailable: " + value);
        return value;
    }

    /** Called by the supervisor before spawning the worker, so SIGKILL is recoverable. */
    void armRestore() { restoreArmed = true; }

    void acquire() throws IOException {
        if (acquired) return;
        if (!nodes.read(control).equals(originalControl))
            throw new IOException("Touch power policy changed before acquisition");
        // Arm before writing: a failed/partial sysfs write must still be rolled back.
        restoreArmed = true;
        if (originalControl.equals("auto")) nodes.write(control, "on");
        if (!nodes.read(control).equals("on")) throw new IOException("Touch stay-awake request rejected");
        acquired = true;
    }

    boolean isAwake() throws IOException {
        if (!nodes.read(control).equals("on")) throw new IOException("Touch stay-awake policy lost");
        return readState().equals("active");
    }

    @Override public void close() throws IOException {
        acquired = false;
        if (restoreArmed && originalControl.equals("auto") && nodes.read(control).equals("on"))
            nodes.write(control, originalControl);
        restoreArmed = false;
    }
}
