package com.dps.droidpadmacos.system;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Discover backlights, never notification/flash LEDs. Selection still needs permission and range checks. */
final class BacklightNodes {
    static List<File> discover(File backlights, File leds) throws IOException {
        Map<String, File> nodes = new LinkedHashMap<>();
        collect(backlights, false, nodes);
        collect(leds, true, nodes);
        return new ArrayList<>(nodes.values());
    }

    private static void collect(File directory, boolean filterNames, Map<String, File> nodes) throws IOException {
        File[] children = directory.listFiles();
        if (children == null) return;
        for (File child : children) {
            String name = child.getName().toLowerCase(Locale.ROOT);
            if (filterNames && !(name.contains("backlight") &&
                    (name.startsWith("lcd") || name.startsWith("panel") ||
                     name.startsWith("display") || name.startsWith("screen")))) continue;
            File brightness = new File(child, "brightness");
            if (brightness.isFile() && new File(child, "max_brightness").isFile()) {
                nodes.put(brightness.getCanonicalPath(), brightness);
            }
        }
    }
}
