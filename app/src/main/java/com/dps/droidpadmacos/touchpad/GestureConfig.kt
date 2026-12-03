package com.dps.droidpadmacos.touchpad

/** Stable names are persisted, so reordering the menus cannot change a saved binding. */
enum class GestureSlot {
    THREE_TAP, THREE_UP, THREE_DOWN, THREE_LEFT, THREE_RIGHT,
    FOUR_UP, FOUR_DOWN, FOUR_LEFT, FOUR_RIGHT, FOUR_PINCH, FOUR_SPREAD,
    TWO_DOUBLE_TAP, RIGHT_EDGE, ROTATE_LEFT, ROTATE_RIGHT,
}

enum class GestureAction {
    NONE, MISSION_CONTROL, APP_WINDOWS, SHOW_DESKTOP, PREVIOUS_SPACE, NEXT_SPACE,
    BACK, FORWARD, LOOK_UP, PAGE_ZOOM_TOGGLE, ZOOM_IN, ZOOM_OUT, ZOOM_RESET,
    APP_LAUNCHER, NOTIFICATIONS, MIDDLE_CLICK, CUSTOM,
}

data class KeyChord(val modifiers: Int, val key: Int) {
    fun isValid() = modifiers in 0..15 && key in 4..101

    companion object {
        fun parseKey(text: String): Int? {
            val s = text.trim().uppercase()
            if (s.length == 1) {
                val c = s[0]
                if (c in 'A'..'Z') return 4 + (c - 'A')
                if (c in '1'..'9') return 0x1e + (c - '1')
            }
            if (s.startsWith("F")) s.drop(1).toIntOrNull()?.let { if (it in 1..12) return 0x3a + it - 1 }
            return mapOf("0" to 0x27, "ENTER" to 0x28, "ESC" to 0x29, "BACKSPACE" to 0x2a,
                "TAB" to 0x2b, "SPACE" to 0x2c, "-" to 0x2d, "+" to 0x2e, "=" to 0x2e,
                "[" to 0x2f, "]" to 0x30, "RIGHT" to 0x4f, "LEFT" to 0x50,
                "DOWN" to 0x51, "UP" to 0x52)[s]
        }

        fun keyName(key: Int): String = when (key) {
            in 4..29 -> ('A' + key - 4).toString()
            in 0x1e..0x26 -> ('1' + key - 0x1e).toString()
            in 0x3a..0x45 -> "F${key - 0x3a + 1}"
            else -> mapOf(0x27 to "0", 0x28 to "ENTER", 0x29 to "ESC", 0x2a to "BACKSPACE",
                0x2b to "TAB", 0x2c to "SPACE", 0x2d to "-", 0x2e to "+", 0x2f to "[",
                0x30 to "]", 0x4f to "RIGHT", 0x50 to "LEFT", 0x51 to "DOWN", 0x52 to "UP")[key] ?: ""
        }
    }
}

data class GestureBinding(val action: GestureAction, val shortcut: KeyChord? = null) {
    fun normalized() = if (action == GestureAction.CUSTOM && shortcut?.isValid() != true)
        GestureBinding(GestureAction.NONE) else this
}

data class GestureOptions(
    val threeFingerEnabled: Boolean = true,
    val fourFingerEnabled: Boolean = true,
    val threeFingerDrag: Boolean = false,
    val inertia: Boolean = true,
    val doubleTap: Boolean = true,
    val rotation: Boolean = false,
    val edgeSwipe: Boolean = false,
    val conservativePinch: Boolean = true,
    val pinchEnabled: Boolean = true,
    val tapEnabled: Boolean = true,
    val rightTapEnabled: Boolean = true,
    val naturalScroll: Boolean = true,
    val horizontalScrolling: Boolean = false,
    val swipeDistanceDp: Float = 48f,
) {
    fun normalized() = copy(swipeDistanceDp =
        if (swipeDistanceDp.isFinite()) swipeDistanceDp.coerceIn(24f, 120f) else 48f)
}

data class GestureConfig(
    val options: GestureOptions = GestureOptions(),
    val bindings: Map<GestureSlot, GestureBinding> = defaultBindings(),
) {
    fun binding(slot: GestureSlot) = bindings[slot]?.normalized() ?: defaultBindings().getValue(slot)

    companion object {
        fun defaultBindings(): Map<GestureSlot, GestureBinding> = mapOf(
            GestureSlot.THREE_TAP to GestureAction.LOOK_UP,
            GestureSlot.THREE_UP to GestureAction.MISSION_CONTROL,
            GestureSlot.THREE_DOWN to GestureAction.APP_WINDOWS,
            GestureSlot.THREE_LEFT to GestureAction.PREVIOUS_SPACE,
            GestureSlot.THREE_RIGHT to GestureAction.NEXT_SPACE,
            GestureSlot.FOUR_UP to GestureAction.MISSION_CONTROL,
            GestureSlot.FOUR_DOWN to GestureAction.APP_WINDOWS,
            GestureSlot.FOUR_LEFT to GestureAction.PREVIOUS_SPACE,
            GestureSlot.FOUR_RIGHT to GestureAction.NEXT_SPACE,
            GestureSlot.FOUR_PINCH to GestureAction.APP_LAUNCHER,
            GestureSlot.FOUR_SPREAD to GestureAction.SHOW_DESKTOP,
            GestureSlot.TWO_DOUBLE_TAP to GestureAction.PAGE_ZOOM_TOGGLE,
            GestureSlot.RIGHT_EDGE to GestureAction.NOTIFICATIONS,
            GestureSlot.ROTATE_LEFT to GestureAction.NONE,
            GestureSlot.ROTATE_RIGHT to GestureAction.NONE,
        ).mapValues { GestureBinding(it.value) }
    }
}

/** Ordinary keyboard shortcuts only; these do not claim to create Apple multitouch events. */
object MacGestureShortcuts {
    fun chord(action: GestureAction): KeyChord? = when (action) {
        GestureAction.MISSION_CONTROL -> KeyChord(1, 0x52) // Control + Up
        GestureAction.APP_WINDOWS -> KeyChord(1, 0x51)
        GestureAction.SHOW_DESKTOP -> KeyChord(0, 0x44) // F11
        GestureAction.PREVIOUS_SPACE -> KeyChord(1, 0x50)
        GestureAction.NEXT_SPACE -> KeyChord(1, 0x4f)
        GestureAction.BACK -> KeyChord(8, 0x2f)
        GestureAction.FORWARD -> KeyChord(8, 0x30)
        GestureAction.LOOK_UP -> KeyChord(9, 0x07) // Control + Command + D
        GestureAction.ZOOM_IN -> KeyChord(8, 0x2e)
        GestureAction.ZOOM_OUT -> KeyChord(8, 0x2d)
        GestureAction.ZOOM_RESET -> KeyChord(8, 0x27)
        // Assign these two shortcuts in macOS Keyboard > Keyboard Shortcuts first.
        GestureAction.APP_LAUNCHER -> KeyChord(13, 0x0f) // Control + Option + Command + L
        GestureAction.NOTIFICATIONS -> KeyChord(13, 0x11) // Control + Option + Command + N
        else -> null
    }
}
