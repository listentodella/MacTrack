package com.dps.droidpadmacos.system

import java.io.File
import java.nio.file.Files
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class BacklightNodesTest {
    @get:Rule val temporary = TemporaryFolder()

    private fun node(parent: File, name: String): File = File(parent, name).apply {
        mkdirs()
        File(this, "brightness").writeText("100\n")
        File(this, "max_brightness").writeText("255\n")
    }

    @Test fun discoversStandardAndVendorBacklightsWithoutSelectingNotificationOrFlashLeds() {
        val backlights = temporary.newFolder("backlight")
        val leds = temporary.newFolder("leds")
        node(backlights, "panel0")
        node(leds, "lcd-backlight")
        node(leds, "lcd_backlight0")
        for (name in listOf("red", "green", "blue", "torch", "flash", "mmc0::", "kbd-backlight", "button-backlight")) node(leds, name)
        val found = BacklightNodes.discover(backlights, leds).map { it.parentFile!!.name }.toSet()
        assertEquals(setOf("panel0", "lcd-backlight", "lcd_backlight0"), found)
    }

    @Test fun aliasesOfOnePhysicalBacklightAreNotTreatedAsMultiplePanels() {
        val backlights = temporary.newFolder("backlight")
        val leds = temporary.newFolder("leds")
        val real = node(temporary.newFolder("devices"), "panel")
        Files.createSymbolicLink(File(backlights, "panel0").toPath(), real.toPath())
        Files.createSymbolicLink(File(leds, "lcd-backlight").toPath(), real.toPath())
        assertEquals(1, BacklightNodes.discover(backlights, leds).size)
    }

    @Test fun absentInterfacesAndNodesWithoutLimitsFallBackToNoCandidates() {
        val backlights = temporary.newFolder("backlight")
        val node = node(backlights, "panel")
        File(node, "max_brightness").delete()
        assertTrue(BacklightNodes.discover(backlights, File(temporary.root, "absent-leds")).isEmpty())
    }
}
