package com.dps.droidpadmacos.touchpad

import org.junit.Assert.*
import org.junit.Test

class GestureConfigTest {
    @Test fun defaultBindingsCoverEveryGestureAndFourFingerDirections() {
        val config = GestureConfig()
        assertEquals(GestureSlot.entries.toSet(), config.bindings.keys)
        assertEquals(GestureAction.APP_WINDOWS, config.binding(GestureSlot.THREE_DOWN).action)
        assertEquals(GestureAction.APP_WINDOWS, config.binding(GestureSlot.FOUR_DOWN).action)
        assertEquals(GestureAction.MISSION_CONTROL, config.binding(GestureSlot.FOUR_UP).action)
        assertEquals(GestureAction.PREVIOUS_SPACE, config.binding(GestureSlot.FOUR_LEFT).action)
        assertEquals(GestureAction.NEXT_SPACE, config.binding(GestureSlot.FOUR_RIGHT).action)
        assertEquals(GestureAction.NONE, config.binding(GestureSlot.ROTATE_LEFT).action)
        assertFalse(config.options.rotation)
    }

    @Test fun shortcutsMatchMacWindowAndLookupDefaults() {
        assertEquals(KeyChord(1, 0x51), MacGestureShortcuts.chord(GestureAction.APP_WINDOWS))
        assertEquals(KeyChord(1, 0x52), MacGestureShortcuts.chord(GestureAction.MISSION_CONTROL))
        assertEquals(KeyChord(9, 0x07), MacGestureShortcuts.chord(GestureAction.LOOK_UP))
        assertNotEquals(MacGestureShortcuts.chord(GestureAction.NOTIFICATIONS),
            MacGestureShortcuts.chord(GestureAction.APP_LAUNCHER))
    }

    @Test fun invalidCustomShortcutsCannotSendUnexpectedKeys() {
        for (chord in listOf(null, KeyChord(-1, 4), KeyChord(256, 4), KeyChord(8, 0), KeyChord(8, 200)))
            assertEquals(GestureAction.NONE, GestureBinding(GestureAction.CUSTOM, chord).normalized().action)
        assertEquals(KeyChord(9, 7), GestureBinding(GestureAction.CUSTOM, KeyChord(9, 7)).normalized().shortcut)
    }

    @Test fun keyNamesRoundTripAndRejectTypos() {
        val keys = (('A'..'Z').map { it.toString() } + ('0'..'9').map { it.toString() } +
            (1..12).map { "F$it" } + listOf("ENTER", "ESC", "TAB", "SPACE", "BACKSPACE", "UP", "DOWN", "LEFT", "RIGHT", "[", "]", "+", "-"))
        keys.forEach { name ->
            val code = KeyChord.parseKey(name.lowercase())
            assertNotNull(name, code)
            assertEquals(name, KeyChord.keyName(code!!))
        }
        listOf("", "F0", "F13", "CMD+A", "ABC", "RETURN_UNKNOWN").forEach { assertNull(KeyChord.parseKey(it)) }
    }

    @Test fun corruptGestureThresholdsStayUsable() {
        assertEquals(48f, GestureOptions(swipeDistanceDp = Float.NaN).normalized().swipeDistanceDp)
        assertEquals(48f, GestureOptions(swipeDistanceDp = Float.POSITIVE_INFINITY).normalized().swipeDistanceDp)
        assertEquals(24f, GestureOptions(swipeDistanceDp = -1f).normalized().swipeDistanceDp)
        assertEquals(120f, GestureOptions(swipeDistanceDp = 10000f).normalized().swipeDistanceDp)
    }

    @Test fun savedBindingNamesDoNotDependOnMenuOrder() {
        val binding = GestureBinding(GestureAction.CUSTOM, KeyChord(8, 0x0f))
        val config = GestureConfig(bindings = mapOf(GestureSlot.ROTATE_LEFT to binding))
        assertEquals(binding, config.binding(GestureSlot.ROTATE_LEFT))
        assertEquals(GestureAction.SHOW_DESKTOP, config.binding(GestureSlot.FOUR_SPREAD).action)
    }
}
