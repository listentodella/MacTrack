package com.dps.droidpadmacos.system

import java.io.File
import java.io.IOException
import java.nio.file.Files
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class BacklightSessionTest {
    @get:Rule val temporary = TemporaryFolder()

    private class Power(var control: String = "auto", var state: String = "active") : TouchPowerGuard.Nodes {
        var rejectHold = false
        var wakeOnHold = true
        val writes = mutableListOf<String>()
        override fun read(file: File) = if (file.name == "control") control else state
        override fun write(file: File, value: String) {
            if (rejectHold && value == "on") throw IOException("denied")
            writes += value
            control = value
            if (value == "on" && wakeOnHold) state = "active"
        }
    }

    private class Screen(val power: Power) : BacklightSession.Display {
        var level = 39
        var awake = true
        var sleepOnZero = false
        var rejectZero = false
        var throwAfterZero = false
        val writes = mutableListOf<Int>()
        override fun read() = level
        override fun interactive() = awake
        override fun write(value: Int) {
            writes += value
            if (!rejectZero || value != 0) level = value
            if (value == 0 && sleepOnZero) power.state = "suspended"
            if (value == 0 && throwAfterZero) throw IOException("partial brightness write")
        }
        override fun restore(value: Int) { if (awake && level == 0) write(value) }
    }

    private fun expectFailure(block: () -> Unit) {
        try { block() } catch (_: Exception) { return }
        fail("Operation should have fallen back")
    }

    @Test fun darkModeKeepsTouchActiveAndRestoresBothOnMenuOrLeaseExpiry() {
        val power = Power(state = "suspended")
        val touch = TouchPowerGuard(temporary.root, power)
        val screen = Screen(power)
        val session = BacklightSession(screen, touch, 39)
        assertFalse(session.step(0, true, 39))
        assertEquals("on", power.control)
        assertTrue(session.step(300, true, 39))
        assertEquals(0, screen.level)
        // No contact stream is needed: stationary/absent fingers do not imply suspend.
        assertTrue(session.step(500, true, 39))
        assertFalse(session.step(600, false, 39))
        assertEquals(39, screen.level)
        assertEquals("auto", power.control)
        assertFalse(session.step(700, true, 39))
        assertTrue(session.step(1000, true, 39))
        session.close()
        assertEquals("auto", power.control)
    }

    @Test fun panelDrivenTouchSleepFallsBackDespiteAcceptedRuntimeHold() {
        val power = Power()
        val screen = Screen(power).apply { sleepOnZero = true }
        val session = BacklightSession(screen, TouchPowerGuard(temporary.root, power), 39)
        session.step(0, true, 39)
        expectFailure { session.step(300, true, 39) }
        assertEquals(39, screen.level)
        assertEquals("auto", power.control)
    }

    @Test fun delayedTouchSleepAfterDarkAlsoFallsBack() {
        val power = Power()
        val screen = Screen(power)
        val session = BacklightSession(screen, TouchPowerGuard(temporary.root, power), 39)
        session.step(0, true, 39)
        session.step(300, true, 39)
        power.state = "suspending"
        expectFailure { session.step(400, true, 39) }
        assertEquals(39, screen.level)
        assertEquals("auto", power.control)
    }

    @Test fun unknownTouchStateCannotStartOrContinueDarkMode() {
        for (state in listOf("unsupported", "error", "", "off")) {
            val power = Power(state = state)
            expectFailure { TouchPowerGuard(temporary.root, power) }
            assertTrue(power.writes.isEmpty())
        }
        val power = Power()
        val screen = Screen(power)
        val session = BacklightSession(screen, TouchPowerGuard(temporary.root, power), 39)
        session.step(0, true, 39)
        session.step(300, true, 39)
        power.state = "unsupported"
        expectFailure { session.step(400, true, 39) }
        assertEquals(39, screen.level)
        assertEquals("auto", power.control)
    }

    @Test fun deniedHoldDoesNotDarkenScreen() {
        val power = Power().apply { rejectHold = true }
        val screen = Screen(power)
        val session = BacklightSession(screen, TouchPowerGuard(temporary.root, power), 39)
        expectFailure { session.step(0, true, 39) }
        assertTrue(screen.writes.isEmpty())
        assertEquals("auto", power.control)
    }

    @Test fun acceptedHoldMustActuallyWakeControllerWithinBoundedTime() {
        val power = Power(state = "suspended").apply { wakeOnHold = false }
        val screen = Screen(power)
        val session = BacklightSession(screen, TouchPowerGuard(temporary.root, power), 39)
        assertFalse(session.step(0, true, 39))
        assertFalse(session.step(400, true, 39))
        expectFailure { session.step(500, true, 39) }
        assertTrue(screen.writes.isEmpty())
        assertEquals("auto", power.control)
    }

    @Test fun rejectedZeroIsBoundedAndReleasesTouchHold() {
        val power = Power()
        val screen = Screen(power).apply { rejectZero = true }
        val session = BacklightSession(screen, TouchPowerGuard(temporary.root, power), 39)
        session.step(0, true, 39)
        expectFailure { for (i in 3..30) session.step(i * 100L, true, 39) }
        assertEquals(20, screen.writes.size)
        assertEquals(39, screen.level)
        assertEquals("auto", power.control)
    }

    @Test fun partialBrightnessWriteRestoresLightAndTouchPolicy() {
        val power = Power()
        val screen = Screen(power).apply { throwAfterZero = true }
        val session = BacklightSession(screen, TouchPowerGuard(temporary.root, power), 39)
        session.step(0, true, 39)
        expectFailure { session.step(300, true, 39) }
        assertEquals(39, screen.level)
        assertEquals("auto", power.control)
    }

    @Test fun waitForWindowRampThenRestoreFinalMinimum() {
        val power = Power()
        val screen = Screen(power).apply { level = 200 }
        val session = BacklightSession(screen, TouchPowerGuard(temporary.root, power), 200)
        session.step(0, true, 200)
        screen.level = 100
        session.step(100, true, 100)
        screen.level = 39
        assertFalse(session.step(300, true, 39))
        assertFalse(session.step(500, true, 39))
        assertTrue(session.step(600, true, 39))
        session.close()
        assertEquals(39, screen.level)
    }

    @Test fun screenSleepReleasesHoldWithoutRelightingOrFightingPowerManagement() {
        val power = Power()
        val screen = Screen(power)
        val session = BacklightSession(screen, TouchPowerGuard(temporary.root, power), 39)
        session.step(0, true, 39)
        session.step(300, true, 39)
        screen.awake = false
        assertFalse(session.step(400, true, 39))
        assertEquals(0, screen.level)
        assertEquals("auto", power.control)
    }

    @Test fun externalBrightnessAndPowerPolicyChangesArePreserved() {
        val power = Power()
        val screen = Screen(power)
        val session = BacklightSession(screen, TouchPowerGuard(temporary.root, power), 39)
        session.step(0, true, 39)
        session.step(300, true, 39)
        screen.level = 150
        power.control = "auto"
        expectFailure { session.step(400, true, 39) }
        assertEquals(150, screen.level)
        assertEquals("auto", power.control)
        val alreadyOn = Power(control = "on")
        TouchPowerGuard(temporary.root, alreadyOn).apply { acquire(); close() }
        assertEquals("on", alreadyOn.control)
        assertTrue(alreadyOn.writes.isEmpty())
    }

    @Test fun supervisorRestoresHoldAfterWorkerDeathAndWorkerRestoresAfterParentDeath() {
        val power = Power()
        val supervisor = TouchPowerGuard(temporary.root, power)
        supervisor.armRestore()
        val worker = TouchPowerGuard(temporary.root, power)
        worker.acquire()
        supervisor.close() // Worker SIGKILL: only the parent snapshot survives.
        assertEquals("auto", power.control)
        worker.close()
        supervisor.armRestore()
        worker.acquire()
        worker.close() // Parent EOF: the child snapshot survives.
        assertEquals("auto", power.control)
        supervisor.close()
    }

    private fun input(inputs: File, devices: File, index: Int, direct: Boolean): File {
        val controller = File(devices, "controller$index").apply { mkdirs() }
        File(controller, "power").mkdir()
        File(controller, "power/control").writeText("auto\n")
        File(controller, "power/runtime_status").writeText("active\n")
        val input = File(inputs, "input$index").apply { mkdirs() }
        File(input, "properties").writeText(if (direct) "2\n" else "0\n")
        Files.createSymbolicLink(File(input, "device").toPath(), controller.toPath())
        return controller
    }

    @Test fun discoverOneDirectControllerExcludesMouseAndKeyboard() {
        val inputs = temporary.newFolder("input")
        val devices = temporary.newFolder("devices")
        input(inputs, devices, 0, false)
        val screen = input(inputs, devices, 1, true)
        assertEquals(screen.canonicalFile, TouchPowerGuard.discover(inputs, devices).device)
        input(inputs, devices, 2, true)
        expectFailure { TouchPowerGuard.discover(inputs, devices) }
    }

    @Test fun missingControllerStateCannotBorrowBusPowerControls() {
        val inputs = temporary.newFolder("input")
        val devices = temporary.newFolder("devices")
        val controller = input(inputs, devices, 0, true)
        File(controller, "power/runtime_status").delete()
        File(devices, "power").mkdir()
        File(devices, "power/control").writeText("auto\n")
        File(devices, "power/runtime_status").writeText("active\n")
        expectFailure { TouchPowerGuard.discover(inputs, devices) }
        assertEquals("auto\n", File(devices, "power/control").readText())
    }
}
