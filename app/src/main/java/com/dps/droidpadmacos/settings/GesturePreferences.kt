package com.dps.droidpadmacos.settings

import android.content.SharedPreferences
import com.dps.droidpadmacos.touchpad.*

object GesturePreferences {
    fun load(p: SharedPreferences): GestureConfig {
        val defaults = GestureConfig.defaultBindings()
        val options = GestureOptions(
            threeFingerEnabled = p.getBoolean("three_finger_gestures", true),
            fourFingerEnabled = p.getBoolean("four_finger_gestures", true),
            threeFingerDrag = p.getBoolean("gesture_three_drag", false),
            inertia = p.getBoolean("gesture_inertia", true),
            doubleTap = p.getBoolean("gesture_double_tap", true),
            rotation = p.getBoolean("gesture_rotation", false),
            edgeSwipe = p.getBoolean("gesture_edge", false),
            conservativePinch = p.getBoolean("gesture_conservative_pinch", true),
            pinchEnabled = p.getBoolean("pinch_zoom", true),
            tapEnabled = p.getBoolean("tap_to_click", true),
            rightTapEnabled = p.getBoolean("two_finger_right_click", true),
            naturalScroll = p.getBoolean("natural_scrolling", true),
            horizontalScrolling = p.getBoolean("gesture_horizontal_scroll", false),
            swipeDistanceDp = p.getFloat("gesture_distance", 48f),
        ).normalized()
        return GestureConfig(options, GestureSlot.entries.associateWith { slot ->
            val prefix = "gesture_binding_${slot.name}_"
            val action = p.getString(prefix + "action", null)?.let { name ->
                GestureAction.entries.firstOrNull { it.name == name }
            } ?: defaults.getValue(slot).action
            GestureBinding(action, if (action == GestureAction.CUSTOM)
                KeyChord(p.getInt(prefix + "modifiers", -1), p.getInt(prefix + "key", -1)) else null).normalized()
        })
    }

    fun save(p: SharedPreferences, config: GestureConfig) {
        val o = config.options.normalized()
        val edit = p.edit()
            .putBoolean("three_finger_gestures", o.threeFingerEnabled)
            .putBoolean("four_finger_gestures", o.fourFingerEnabled)
            .putBoolean("gesture_three_drag", o.threeFingerDrag)
            .putBoolean("gesture_inertia", o.inertia)
            .putBoolean("gesture_double_tap", o.doubleTap)
            .putBoolean("gesture_rotation", o.rotation)
            .putBoolean("gesture_edge", o.edgeSwipe)
            .putBoolean("gesture_conservative_pinch", o.conservativePinch)
            .putBoolean("pinch_zoom", o.pinchEnabled)
            .putBoolean("tap_to_click", o.tapEnabled)
            .putBoolean("two_finger_right_click", o.rightTapEnabled)
            .putBoolean("natural_scrolling", o.naturalScroll)
            .putBoolean("gesture_horizontal_scroll", o.horizontalScrolling)
            .putFloat("gesture_distance", o.swipeDistanceDp)
        // The two horizontal modes are mutually exclusive. Preserve the old navigation toggle.
        if (o.horizontalScrolling) edit.putBoolean("tablet_two_finger_navigation", false)
        config.bindings.forEach { (slot, value) ->
            val binding = value.normalized()
            val prefix = "gesture_binding_${slot.name}_"
            edit.putString(prefix + "action", binding.action.name)
            binding.shortcut?.let {
                edit.putInt(prefix + "modifiers", it.modifiers).putInt(prefix + "key", it.key)
            }
        }
        edit.apply()
    }
}
