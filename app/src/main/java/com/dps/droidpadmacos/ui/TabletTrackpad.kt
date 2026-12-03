package com.dps.droidpadmacos.ui

import android.content.SharedPreferences
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.pointerInteropFilter
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.dps.droidpadmacos.R
import com.dps.droidpadmacos.touchpad.EnhancedGestureDetector
import com.dps.droidpadmacos.touchpad.TabletMode
import com.dps.droidpadmacos.touchpad.TouchAreaHandle
import com.dps.droidpadmacos.touchpad.TouchAreaPreset
import com.dps.droidpadmacos.touchpad.TouchBounds
import kotlin.math.roundToInt

fun loadTabletMode(prefs: SharedPreferences, smallestWidthDp: Int): TabletMode {
    // Existing regions migrate unchanged; only first use gets a size-aware default.
    val defaults =
        if (prefs.contains("tablet_restrict_touch") || prefs.contains("tablet_area_width"))
            TabletMode()
        else TabletMode.defaultForScreen(smallestWidthDp)
    return TabletMode(
            restrictTouch = prefs.getBoolean("tablet_restrict_touch", defaults.restrictTouch),
            width = prefs.getFloat("tablet_area_width", defaults.width),
            height = prefs.getFloat("tablet_area_height", defaults.height),
            horizontalPosition = prefs.getFloat("tablet_area_x", defaults.horizontalPosition),
            verticalPosition = prefs.getFloat("tablet_area_y", defaults.verticalPosition),
            minimumBrightness = prefs.getBoolean("tablet_minimum_brightness", true),
            twoFingerNavigation = prefs.getBoolean("tablet_two_finger_navigation", true),
            pinchZoom = prefs.getBoolean("tablet_pinch_zoom", true),
            idleLatencyProtection =
                prefs.getBoolean("tablet_idle_latency_protection", defaults.idleLatencyProtection),
            landscape = prefs.getBoolean("tablet_landscape", true),
            backlightOff = prefs.getBoolean("tablet_backlight_off", true),
        )
        .normalized()
}

private val TabletModeSaver =
    listSaver<TabletMode, Any>(
        save = {
            listOf(
                it.restrictTouch,
                it.width,
                it.height,
                it.horizontalPosition,
                it.verticalPosition,
                it.minimumBrightness,
                it.twoFingerNavigation,
                it.pinchZoom,
                it.idleLatencyProtection,
                it.landscape,
                it.backlightOff,
            )
        },
        restore = {
            TabletMode(
                    it[0] as Boolean,
                    it[1] as Float,
                    it[2] as Float,
                    it[3] as Float,
                    it[4] as Float,
                    it[5] as Boolean,
                    it[6] as Boolean,
                    it[7] as Boolean,
                    it[8] as Boolean,
                    it.getOrNull(9) as? Boolean ?: true,
                    it.getOrNull(10) as? Boolean ?: true,
                )
                .normalized()
        },
    )

fun saveTabletMode(prefs: SharedPreferences, mode: TabletMode) {
    val s = mode.normalized()
    prefs
        .edit()
        .putBoolean("tablet_restrict_touch", s.restrictTouch)
        .putFloat("tablet_area_width", s.width)
        .putFloat("tablet_area_height", s.height)
        .putFloat("tablet_area_x", s.horizontalPosition)
        .putFloat("tablet_area_y", s.verticalPosition)
        .putBoolean("tablet_minimum_brightness", s.minimumBrightness)
        .putBoolean("tablet_two_finger_navigation", s.twoFingerNavigation)
        .putBoolean("tablet_pinch_zoom", s.pinchZoom)
        .putBoolean("tablet_idle_latency_protection", s.idleLatencyProtection)
        .putBoolean("tablet_landscape", s.landscape)
        .putBoolean("tablet_backlight_off", s.backlightOff)
        .apply { if (s.twoFingerNavigation) putBoolean("gesture_horizontal_scroll", false) }
        .apply()
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun TabletTrackpad(
    mode: TabletMode,
    detector: EnhancedGestureDetector,
    connected: Boolean,
    controlsVisible: Boolean,
    systemGesturesProtected: Boolean,
    onModeChange: (TabletMode) -> Unit,
    onEditingChange: (Boolean) -> Unit,
    onBoundsChange: (TouchBounds, TouchBounds, TouchBounds) -> Unit,
    onDesktop: () -> Unit,
    onClassic: () -> Unit,
) {
    var editing by rememberSaveable { mutableStateOf(false) }
    var padBounds by remember { mutableStateOf(TouchBounds.EMPTY) }
    var controlBounds by remember { mutableStateOf(TouchBounds.EMPTY) }
    var surfaceBounds by remember { mutableStateOf(TouchBounds.EMPTY) }
    var usableSize by remember { mutableStateOf(IntSize(1, 1)) }
    LaunchedEffect(padBounds, controlBounds, surfaceBounds, controlsVisible) {
        onBoundsChange(padBounds, if (controlsVisible) controlBounds else TouchBounds.EMPTY, surfaceBounds)
    }
    LaunchedEffect(editing) { onEditingChange(editing) }
    DisposableEffect(Unit) {
        onDispose {
            detector.reset()
            onEditingChange(false)
            onBoundsChange(TouchBounds.EMPTY, TouchBounds.EMPTY, TouchBounds.EMPTY)
        }
    }

    Column(
        Modifier.fillMaxSize()
            .background(Color.Black)
            .windowInsetsPadding(
                if (!controlsVisible && (!mode.restrictTouch || systemGesturesProtected)) {
                    WindowInsets.displayCutout
                } else {
                    WindowInsets.systemBars.union(WindowInsets.mandatorySystemGestures)
                }
            )
    ) {
        if (controlsVisible) BoxWithConstraints(
            Modifier.fillMaxWidth().padding(8.dp).onGloballyPositioned {
                val r = it.boundsInWindow()
                controlBounds = TouchBounds(r.left, r.top, r.right, r.bottom)
            }
        ) {
            val openEditor = {
                detector.reset()
                onEditingChange(true)
                editing = true
            }
            if (maxWidth < 600.dp) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    TrackpadStatus(connected)
                    TrackpadButtons(openEditor, onClassic, onDesktop, Modifier.fillMaxWidth())
                }
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TrackpadStatus(connected)
                    Spacer(Modifier.weight(1f))
                    TrackpadButtons(openEditor, onClassic, onDesktop)
                }
            }
        }
        BoxWithConstraints(
            Modifier.fillMaxWidth()
                .weight(1f)
                .onSizeChanged { usableSize = it }
                .onGloballyPositioned {
                    val r = it.boundsInWindow()
                    surfaceBounds = TouchBounds(r.left, r.top, r.right, r.bottom)
                }
        ) {
            val density = LocalDensity.current
            val area =
                mode.bounds(with(density) { maxWidth.toPx() }, with(density) { maxHeight.toPx() })
            SideEffect { detector.setSurfaceWidth(area.right - area.left) }
            Box(
                Modifier.absoluteOffset { IntOffset(area.left.roundToInt(), area.top.roundToInt()) }
                    .size(
                        with(density) { (area.right - area.left).toDp() },
                        with(density) { (area.bottom - area.top).toDp() },
                    )
                    .background(Color(0xFF080A0C))
                    .border(1.dp, Color(0xFF59636D), RoundedCornerShape(12.dp))
                    .onGloballyPositioned {
                        val r = it.boundsInWindow()
                        padBounds = TouchBounds(r.left, r.top, r.right, r.bottom)
                        detector.setSurfaceWidth(r.right - r.left)
                    }
                    .pointerInteropFilter { detector.handleTouchEvent(it) },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    stringResource(when {
                        controlsVisible -> R.string.touch_area
                        systemGesturesProtected -> R.string.touch_volume_menu_hint
                        else -> R.string.touch_basic_guard_hint
                    }),
                    color = Color(0xFF6E7983),
                )
            }
        }
    }
    if (editing) {
        TabletModeEditor(
            initial = mode,
            areaAspectRatio = usableSize.width.toFloat() / usableSize.height.coerceAtLeast(1),
            onDismiss = {
                editing = false
                onEditingChange(false)
            },
            onSave = {
                detector.reset()
                onModeChange(it.normalized())
                editing = false
                onEditingChange(false)
            },
        )
    }
}

@Composable
private fun TrackpadStatus(connected: Boolean) {
    Text(
        stringResource(if (connected) R.string.touch_connected else R.string.touch_disconnected),
        color = Color(0xFF9EA8B0),
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TrackpadButtons(
    onSettings: () -> Unit,
    onClassic: () -> Unit,
    onDesktop: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    FlowRow(
        modifier,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        TextButton(onClick = onSettings) { Text(stringResource(R.string.touch_settings)) }
        TextButton(onClick = {
            context.startActivity(android.content.Intent(context, com.dps.droidpadmacos.GestureSettingsActivity::class.java))
        }) { Text(stringResource(R.string.gestures_title)) }
        TextButton(onClick = {
            context.startActivity(android.content.Intent(context,
                com.dps.droidpadmacos.system.GuardSetupActivity::class.java))
        }) { Text(stringResource(R.string.guard_setup_title)) }
        TextButton(onClick = onClassic) { Text(stringResource(R.string.touch_full_controls)) }
        OutlinedButton(onClick = onDesktop) { Text(stringResource(R.string.touch_home)) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TabletModeEditor(
    initial: TabletMode,
    areaAspectRatio: Float,
    onDismiss: () -> Unit,
    onSave: (TabletMode) -> Unit,
) {
    var draft by rememberSaveable(stateSaver = TabletModeSaver) { mutableStateOf(initial) }
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    val smallestWidth = LocalConfiguration.current.smallestScreenWidthDp
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        title = { Text(stringResource(R.string.touch_settings_title)) },
        text = {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                TabRow(selectedTabIndex = selectedTab) {
                    Tab(
                        selected = selectedTab == 0,
                        onClick = { selectedTab = 0 },
                        text = { Text(stringResource(R.string.touch_area_tab)) },
                    )
                    Tab(
                        selected = selectedTab == 1,
                        onClick = { selectedTab = 1 },
                        text = { Text(stringResource(R.string.touch_power_tab)) },
                    )
                }
                Column(
                    Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (selectedTab == 0) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(stringResource(R.string.touch_landscape), Modifier.weight(1f))
                            Switch(
                                checked = draft.landscape,
                                onCheckedChange = { draft = draft.copy(landscape = it) },
                            )
                        }
                        Text(stringResource(R.string.touch_landscape_hint))
                        Text(stringResource(R.string.touch_area_intro))
                        FlowRow(
                            maxItemsInEachRow = 3,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            listOf(
                                    stringResource(R.string.touch_full_screen) to
                                        TouchAreaPreset.FULL_SCREEN,
                                    stringResource(R.string.touch_center) to TouchAreaPreset.CENTER,
                                    stringResource(R.string.touch_top_left) to
                                        TouchAreaPreset.TOP_LEFT,
                                    stringResource(R.string.touch_top_right) to
                                        TouchAreaPreset.TOP_RIGHT,
                                    stringResource(R.string.touch_bottom_left) to
                                        TouchAreaPreset.BOTTOM_LEFT,
                                    stringResource(R.string.touch_bottom_right) to
                                        TouchAreaPreset.BOTTOM_RIGHT,
                                )
                                .forEach { (label, preset) ->
                                    OutlinedButton(onClick = { draft = draft.withPreset(preset) }) {
                                        Text(label)
                                    }
                                }
                        }
                        AreaPreview(draft, areaAspectRatio) { draft = it }
                        Text(
                            if (draft.restrictTouch) stringResource(R.string.touch_edit_hint)
                            else stringResource(R.string.touch_fullscreen_hint)
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(stringResource(R.string.touch_restrict), Modifier.weight(1f))
                            Switch(
                                checked = draft.restrictTouch,
                                onCheckedChange = { draft = draft.copy(restrictTouch = it) },
                            )
                        }
                        if (draft.restrictTouch) {
                            AreaSlider(
                                stringResource(R.string.touch_width),
                                draft.width,
                                TabletMode.MIN_AREA_FRACTION..1f,
                            ) {
                                draft = draft.copy(width = it)
                            }
                            AreaSlider(
                                stringResource(R.string.touch_height),
                                draft.height,
                                TabletMode.MIN_AREA_FRACTION..1f,
                            ) {
                                draft = draft.copy(height = it)
                            }
                            AreaSlider(
                                stringResource(R.string.touch_horizontal),
                                draft.horizontalPosition,
                                0f..1f,
                            ) {
                                draft = draft.copy(horizontalPosition = it)
                            }
                            AreaSlider(
                                stringResource(R.string.touch_vertical),
                                draft.verticalPosition,
                                0f..1f,
                            ) {
                                draft = draft.copy(verticalPosition = it)
                            }
                        }
                        Text(stringResource(R.string.touch_rotation_hint))
                        Text(stringResource(R.string.touch_filter_hint))
                        TextButton(
                            onClick = {
                                val defaults = TabletMode.defaultForScreen(smallestWidth)
                                draft =
                                    draft.copy(
                                        restrictTouch = defaults.restrictTouch,
                                        width = defaults.width,
                                        height = defaults.height,
                                        horizontalPosition = defaults.horizontalPosition,
                                        verticalPosition = defaults.verticalPosition,
                                    )
                            }
                        ) {
                            Text(stringResource(R.string.touch_recommended))
                        }
                    } else {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(stringResource(R.string.touch_reduce_idle), Modifier.weight(1f))
                            Switch(
                                checked = draft.idleLatencyProtection,
                                onCheckedChange = { draft = draft.copy(idleLatencyProtection = it) },
                            )
                        }
                        Text(stringResource(R.string.touch_idle_hint))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(stringResource(R.string.touch_dim), Modifier.weight(1f))
                            Switch(
                                checked = draft.minimumBrightness,
                                onCheckedChange = { draft = draft.copy(minimumBrightness = it) },
                            )
                        }
                        Text(stringResource(R.string.touch_brightness_hint))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(stringResource(R.string.touch_backlight_off), Modifier.weight(1f))
                            Switch(checked = draft.backlightOff, enabled = draft.minimumBrightness,
                                onCheckedChange = { draft = draft.copy(backlightOff = it) })
                        }
                        Text(stringResource(R.string.touch_backlight_hint))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(stringResource(R.string.touch_navigation), Modifier.weight(1f))
                            Switch(
                                checked = draft.twoFingerNavigation,
                                onCheckedChange = { draft = draft.copy(twoFingerNavigation = it) },
                            )
                        }
                        Text(stringResource(R.string.touch_navigation_hint))
                        val gestureContext = LocalContext.current
                        TextButton(onClick = {
                            gestureContext.startActivity(android.content.Intent(gestureContext,
                                com.dps.droidpadmacos.GestureSettingsActivity::class.java))
                        }) { Text(stringResource(R.string.gestures_title)) }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(stringResource(R.string.touch_pinch), Modifier.weight(1f))
                            Switch(
                                checked = draft.pinchZoom,
                                onCheckedChange = { draft = draft.copy(pinchZoom = it) },
                            )
                        }
                        Text(stringResource(R.string.touch_pinch_hint))
                        TextButton(
                            onClick = {
                                draft =
                                    draft.copy(
                                        minimumBrightness = true,
                                        backlightOff = true,
                                        twoFingerNavigation = true,
                                        pinchZoom = true,
                                        idleLatencyProtection = false,
                                    )
                            }
                        ) {
                            Text(stringResource(R.string.touch_reset))
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(draft) }) { Text(stringResource(R.string.touch_done)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.touch_cancel)) }
        },
    )
}

@Composable
private fun AreaPreview(mode: TabletMode, areaAspectRatio: Float, onChange: (TabletMode) -> Unit) {
    val previewDescription = stringResource(R.string.touch_preview_description)
    val currentMode by rememberUpdatedState(mode)
    val update by rememberUpdatedState(onChange)
    BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        val aspect = areaAspectRatio.coerceIn(.25f, 4f)
        val previewWidth = minOf(maxWidth, 220.dp * aspect)
        Canvas(
            Modifier.size(previewWidth, previewWidth / aspect)
                .background(Color(0xFF161A20))
                .semantics { contentDescription = previewDescription }
                .pointerInput(Unit) {
                    var handle: TouchAreaHandle? = null
                    var dragMode = currentMode
                    detectDragGestures(
                        onDragStart = { point ->
                            dragMode = currentMode
                            handle = null
                            if (dragMode.restrictTouch) {
                                val r = dragMode.bounds(size.width.toFloat(), size.height.toFloat())
                                val corners =
                                    listOf(
                                        TouchAreaHandle.TOP_LEFT to Offset(r.left, r.top),
                                        TouchAreaHandle.TOP_RIGHT to Offset(r.right, r.top),
                                        TouchAreaHandle.BOTTOM_LEFT to Offset(r.left, r.bottom),
                                        TouchAreaHandle.BOTTOM_RIGHT to Offset(r.right, r.bottom),
                                    )
                                handle =
                                    corners
                                        .firstOrNull { (_, corner) ->
                                            (point - corner).getDistance() <= 20.dp.toPx()
                                        }
                                        ?.first
                                        ?: if (r.contains(point.x, point.y)) TouchAreaHandle.MOVE
                                        else null
                            }
                        },
                        onDragEnd = { handle = null },
                        onDragCancel = { handle = null },
                    ) { change, amount ->
                        handle?.let {
                            change.consume()
                            dragMode =
                                dragMode.adjustArea(
                                    it,
                                    amount.x / size.width.coerceAtLeast(1),
                                    amount.y / size.height.coerceAtLeast(1),
                                )
                            update(dragMode)
                        }
                    }
                }
        ) {
            val r = mode.bounds(size.width, size.height)
            drawRect(
                Color(0xFF285D78),
                Offset(r.left, r.top),
                Size(r.right - r.left, r.bottom - r.top),
            )
            drawRect(
                Color(0xFF86CFF5),
                Offset(r.left, r.top),
                Size(r.right - r.left, r.bottom - r.top),
                style = Stroke(2.dp.toPx()),
            )
            if (mode.restrictTouch) {
                listOf(
                        Offset(r.left, r.top),
                        Offset(r.right, r.top),
                        Offset(r.left, r.bottom),
                        Offset(r.right, r.bottom),
                    )
                    .forEach { drawCircle(Color(0xFFB2E3FF), 7.dp.toPx(), it) }
            }
        }
    }
}

@Composable
private fun AreaSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onChange: (Float) -> Unit,
) {
    Text(stringResource(R.string.touch_slider_value, label, (value * 100).roundToInt()))
    Slider(value = value, onValueChange = onChange, valueRange = range)
}
