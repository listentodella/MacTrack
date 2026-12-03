package com.dps.droidpadmacos

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.dps.droidpadmacos.settings.GesturePreferences
import com.dps.droidpadmacos.touchpad.*
import com.dps.droidpadmacos.ui.theme.DroidPadMacOSTheme

class GestureSettingsActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val prefs = getSharedPreferences("DroidPadSettings", MODE_PRIVATE)
        setContent {
            DroidPadMacOSTheme {
                var config by remember { mutableStateOf(GesturePreferences.load(prefs)) }
                var navigation by remember { mutableStateOf(prefs.getBoolean("tablet_two_finger_navigation", true)) }
                val update: (GestureConfig) -> Unit = { config = it; GesturePreferences.save(prefs, it) }
                Surface(Modifier.fillMaxSize()) {
                    Column(Modifier.fillMaxSize().systemBarsPadding()) {
                        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(stringResource(R.string.gestures_title), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                            TextButton(onClick = { finish() }) { Text(stringResource(R.string.ui_done)) }
                        }
                        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text(stringResource(R.string.gestures_intro))
                            Text(stringResource(R.string.gestures_horizontal), style = MaterialTheme.typography.titleMedium)
                            ChoiceMenu(if (config.options.horizontalScrolling) stringResource(R.string.gestures_scroll)
                                else if (navigation) stringResource(R.string.gestures_history) else stringResource(R.string.gestures_none),
                                listOf(stringResource(R.string.gestures_history), stringResource(R.string.gestures_scroll), stringResource(R.string.gestures_none))) { index ->
                                navigation = index == 0
                                prefs.edit().putBoolean("tablet_two_finger_navigation", navigation).apply()
                                update(config.copy(options = config.options.copy(horizontalScrolling = index == 1)))
                            }
                            Text(stringResource(R.string.gestures_horizontal_hint))
                            GestureSwitch(R.string.gestures_inertia, config.options.inertia) { update(config.copy(options = config.options.copy(inertia = it))) }
                            GestureSwitch(R.string.ui_natural_scroll, config.options.naturalScroll) { update(config.copy(options = config.options.copy(naturalScroll = it))) }
                            GestureSwitch(R.string.ui_three_finger, config.options.threeFingerEnabled) { update(config.copy(options = config.options.copy(threeFingerEnabled = it))) }
                            GestureSwitch(R.string.gestures_three_drag, config.options.threeFingerDrag) { update(config.copy(options = config.options.copy(threeFingerDrag = it))) }
                            Text(stringResource(R.string.gestures_three_drag_hint))
                            GestureSwitch(R.string.ui_four_finger, config.options.fourFingerEnabled) { update(config.copy(options = config.options.copy(fourFingerEnabled = it))) }
                            GestureSwitch(R.string.gestures_double_tap, config.options.doubleTap) { update(config.copy(options = config.options.copy(doubleTap = it))) }
                            Text(stringResource(R.string.gestures_double_tap_hint))
                            GestureSwitch(R.string.gestures_pinch_filter, config.options.conservativePinch) { update(config.copy(options = config.options.copy(conservativePinch = it))) }
                            Text(stringResource(R.string.gestures_pinch_filter_hint))
                            GestureSwitch(R.string.gestures_rotate, config.options.rotation) { update(config.copy(options = config.options.copy(rotation = it))) }
                            Text(stringResource(R.string.gestures_rotate_hint))
                            GestureSwitch(R.string.gestures_edge, config.options.edgeSwipe) { update(config.copy(options = config.options.copy(edgeSwipe = it))) }
                            Text(stringResource(R.string.gestures_edge_hint))
                            Text(stringResource(R.string.gestures_distance, config.options.swipeDistanceDp.toInt()))
                            Slider(value = config.options.swipeDistanceDp, onValueChange = {
                                update(config.copy(options = config.options.copy(swipeDistanceDp = it)))
                            }, valueRange = 24f..120f)
                            HorizontalDivider()
                            Text(stringResource(R.string.gestures_bindings), style = MaterialTheme.typography.titleLarge)
                            Text(stringResource(R.string.gestures_mac_setup))
                            GestureSlot.entries.forEach { slot ->
                                BindingEditor(slot, config.binding(slot)) { binding ->
                                    update(config.copy(bindings = config.bindings + (slot to binding)))
                                }
                            }
                            Text(stringResource(R.string.gestures_limits))
                            TextButton(onClick = {
                                navigation = true
                                prefs.edit().putBoolean("tablet_two_finger_navigation", true).apply()
                                update(GestureConfig())
                            }) { Text(stringResource(R.string.gestures_reset)) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun GestureSwitch(label: Int, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(label), Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun ChoiceMenu(selected: String, choices: List<String>, onChoose: (Int) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        OutlinedButton(onClick = { open = true }) { Text(selected) }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }, modifier = Modifier.heightIn(max = 360.dp)) {
            choices.forEachIndexed { index, label ->
                DropdownMenuItem(text = { Text(label) }, onClick = { open = false; onChoose(index) })
            }
        }
    }
}

@Composable
private fun BindingEditor(slot: GestureSlot, binding: GestureBinding, onChange: (GestureBinding) -> Unit) {
    var custom by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth()) {
        Text(stringResource(slotLabel(slot)), style = MaterialTheme.typography.titleMedium)
        ChoiceMenu(stringResource(actionLabel(binding.action)), GestureAction.entries.map { stringResource(actionLabel(it)) }) { index ->
            val action = GestureAction.entries[index]
            if (action == GestureAction.CUSTOM) custom = true else onChange(GestureBinding(action))
        }
        if (binding.action == GestureAction.CUSTOM) {
            TextButton(onClick = { custom = true }) { Text(chordText(binding.shortcut!!)) }
        }
    }
    if (custom) {
        var modifiers by remember { mutableIntStateOf(binding.shortcut?.modifiers ?: 8) }
        var key by remember { mutableStateOf(binding.shortcut?.let { KeyChord.keyName(it.key) } ?: "") }
        val parsed = KeyChord.parseKey(key)
        AlertDialog(onDismissRequest = { custom = false }, title = { Text(stringResource(R.string.gestures_custom)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    listOf(1 to "Control", 2 to "Shift", 4 to "Option", 8 to "Command").forEach { (mask, name) ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = modifiers and mask != 0, onCheckedChange = { modifiers = modifiers xor mask })
                            Text(name)
                        }
                    }
                    OutlinedTextField(value = key, onValueChange = { key = it.take(16) }, label = { Text(stringResource(R.string.gestures_key)) },
                        isError = key.isNotBlank() && parsed == null, singleLine = true)
                    Text(stringResource(R.string.gestures_key_hint))
                }
            },
            confirmButton = { TextButton(enabled = parsed != null, onClick = {
                onChange(GestureBinding(GestureAction.CUSTOM, KeyChord(modifiers, parsed!!))); custom = false
            }) { Text(stringResource(R.string.ui_done)) } },
            dismissButton = { TextButton(onClick = { custom = false }) { Text(stringResource(R.string.touch_cancel)) } })
    }
}

private fun chordText(chord: KeyChord): String =
    listOf(1 to "⌃", 2 to "⇧", 4 to "⌥", 8 to "⌘").filter { chord.modifiers and it.first != 0 }
        .joinToString("") { it.second } + KeyChord.keyName(chord.key)

private fun slotLabel(slot: GestureSlot) = when (slot) {
    GestureSlot.THREE_TAP -> R.string.gesture_three_tap
    GestureSlot.THREE_UP -> R.string.gesture_three_up
    GestureSlot.THREE_DOWN -> R.string.gesture_three_down
    GestureSlot.THREE_LEFT -> R.string.gesture_three_left
    GestureSlot.THREE_RIGHT -> R.string.gesture_three_right
    GestureSlot.FOUR_UP -> R.string.gesture_four_up
    GestureSlot.FOUR_DOWN -> R.string.gesture_four_down
    GestureSlot.FOUR_LEFT -> R.string.gesture_four_left
    GestureSlot.FOUR_RIGHT -> R.string.gesture_four_right
    GestureSlot.FOUR_PINCH -> R.string.gesture_four_pinch
    GestureSlot.FOUR_SPREAD -> R.string.gesture_four_spread
    GestureSlot.TWO_DOUBLE_TAP -> R.string.gesture_two_double_tap
    GestureSlot.RIGHT_EDGE -> R.string.gesture_right_edge
    GestureSlot.ROTATE_LEFT -> R.string.gesture_rotate_left
    GestureSlot.ROTATE_RIGHT -> R.string.gesture_rotate_right
}

private fun actionLabel(action: GestureAction) = when (action) {
    GestureAction.NONE -> R.string.gestures_none
    GestureAction.MISSION_CONTROL -> R.string.gesture_action_mission
    GestureAction.APP_WINDOWS -> R.string.gesture_action_windows
    GestureAction.SHOW_DESKTOP -> R.string.gesture_action_desktop
    GestureAction.PREVIOUS_SPACE -> R.string.gesture_action_previous
    GestureAction.NEXT_SPACE -> R.string.gesture_action_next
    GestureAction.BACK -> R.string.gesture_action_back
    GestureAction.FORWARD -> R.string.gesture_action_forward
    GestureAction.LOOK_UP -> R.string.gesture_action_lookup
    GestureAction.PAGE_ZOOM_TOGGLE -> R.string.gesture_action_zoom_toggle
    GestureAction.ZOOM_IN -> R.string.gesture_action_zoom_in
    GestureAction.ZOOM_OUT -> R.string.gesture_action_zoom_out
    GestureAction.ZOOM_RESET -> R.string.gesture_action_zoom_reset
    GestureAction.APP_LAUNCHER -> R.string.gesture_action_launcher
    GestureAction.NOTIFICATIONS -> R.string.gesture_action_notifications
    GestureAction.MIDDLE_CLICK -> R.string.gesture_action_middle
    GestureAction.CUSTOM -> R.string.gestures_custom
}
