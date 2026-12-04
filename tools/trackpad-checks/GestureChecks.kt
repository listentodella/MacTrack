import android.os.Handler
import android.view.MotionEvent
import com.dps.droidpadmacos.touchpad.EnhancedGestureDetector
import com.dps.droidpadmacos.touchpad.GestureOptions
import com.dps.droidpadmacos.touchpad.GestureSlot
import kotlin.math.abs

private class Probe(navigationEnabled: Boolean = true, density: Float = 1f,
    options: GestureOptions = GestureOptions(inertia = false, doubleTap = false)) {
    val movement = mutableListOf<Pair<Int, Int>>()
    val actions = mutableListOf<String>()
    val zoomScales = mutableListOf<Float>()
    val movementWhilePressed = mutableListOf<Boolean>()
    private var pressed = false
    val detector =
        EnhancedGestureDetector(
            onMove = { x, y -> movement += x to y; movementWhilePressed += pressed },
            onLeftClick = { actions += "left" },
            onRightClick = { actions += "right" },
            onMiddleClick = { actions += "middle" },
            onScroll = { actions += "scroll:$it" },
            onThreeFingerSwipeUp = { actions += "three-up" },
            onThreeFingerSwipeDown = { actions += "three-down" },
            onThreeFingerSwipeLeft = { actions += "three-left" },
            onThreeFingerSwipeRight = { actions += "three-right" },
            onFourFingerSwipeLeft = { actions += "four-left" },
            onFourFingerSwipeRight = { actions += "four-right" },
            onPinchZoom = {
                actions += "pinch"
                zoomScales += it
            },
            onDragStart = { actions += "drag-start"; pressed = true },
            onDragEnd = { actions += "drag-end"; pressed = false },
            onTwoFingerSwipeRight = { actions += "back" },
            onTwoFingerSwipeLeft = { actions += "forward" },
            twoFingerNavigationEnabled = navigationEnabled,
            touchDensity = density,
            options = options,
            onHorizontalScroll = { actions += "horizontal:$it" },
            onGesture = { actions += it.name },
        )

    fun event(action: Int, vararg points: Pair<Float, Float>) {
        detector.handleTouchEvent(MotionEvent(action, points.toList(),
            actionIndex = if (action == MotionEvent.ACTION_POINTER_DOWN) points.lastIndex else 0))
    }

    fun contacts(action: Int, changed: Int, vararg points: Pair<Int, Pair<Float, Float>>) {
        detector.handleTouchEvent(MotionEvent(action, points.map { it.second },
            actionIndex = points.indexOfFirst { it.first == changed },
            pointerIds = points.map { it.first }))
    }

    fun tap() {
        event(MotionEvent.ACTION_DOWN, 0f to 0f)
        Handler.advance(30)
        event(MotionEvent.ACTION_UP, 0f to 0f)
    }

    fun move(x: Float, y: Float = 0f) = event(MotionEvent.ACTION_MOVE, x to y)

    fun xTotal() = movement.sumOf { it.first }

    fun startPair() {
        event(MotionEvent.ACTION_DOWN, 0f to 0f)
        event(MotionEvent.ACTION_POINTER_DOWN, 0f to 0f, 100f to 0f)
    }

    fun pairMove(x: Float, y: Float = 0f) = event(MotionEvent.ACTION_MOVE, x to y, x + 100f to y)

    fun endPair(x: Float, y: Float = 0f) {
        event(MotionEvent.ACTION_POINTER_UP, x to y, x + 100f to y)
        event(MotionEvent.ACTION_UP, x + 100f to y)
    }
}

fun main() {
    var checks = 0
    fun checkCase(
        name: String,
        navigationEnabled: Boolean = true,
        density: Float = 1f,
        options: GestureOptions = GestureOptions(inertia = false, doubleTap = false),
        body: (Probe) -> Unit,
    ) {
        Handler.clear()
        val p = Probe(navigationEnabled, density, options)
        body(p)
        p.detector.reset()
        println("PASS $name")
        checks++
    }
    checkCase("a fast first sample keeps its full movement") { p ->
        p.event(MotionEvent.ACTION_DOWN, 0f to 0f)
        Handler.advance(8)
        p.move(7f)
        check(p.movement == listOf(18 to 0))
        Handler.advance(2)
        p.move(8f)
        check(p.xTotal() == 20)
        p.event(MotionEvent.ACTION_UP, 8f to 0f)
        check(p.actions.isEmpty())
    }
    checkCase("one-pixel steps start on the second sample without a catch-up packet", density = 3f) { p ->
        p.event(MotionEvent.ACTION_DOWN, 0f to 0f)
        for (step in 1..8) {
            Handler.advance(20)
            p.move(step.toFloat())
            check(p.movement == List(step - 1) { 1 to 0 }) { "Step $step: ${p.movement}" }
        }
        p.event(MotionEvent.ACTION_UP, 8f to 0f)
        check(p.actions.isEmpty())
    }
    checkCase("reverse and diagonal micro-motion stays precise below tap slop") { p ->
        p.event(MotionEvent.ACTION_DOWN, 0f to 0f)
        for (step in listOf(-1, -2, -1, 0, 1, 2, 1)) {
            Handler.advance(16)
            p.move(step.toFloat(), -step.toFloat())
        }
        val expected = listOf(-1, 1, 1, 1, 1, -1).map { it to -it }
        check(p.movement == expected) { p.movement }
        p.event(MotionEvent.ACTION_UP, 1f to -1f)
        check(p.actions.isEmpty())
    }
    checkCase("slow fractional steps and reversals honor pointer sensitivity") { p ->
        p.detector.setMovementSensitivity(1.25f)
        p.event(MotionEvent.ACTION_DOWN, 0f to 0f)
        Handler.advance(10)
        p.move(.08f)
        for (step in 1..100) {
            Handler.advance(10)
            p.move(.08f + step * .08f)
        }
        check(p.xTotal() == 4 && p.movement.all { it == (1 to 0) }) { p.movement }
        for (step in 99 downTo 0) {
            Handler.advance(10)
            p.move(.08f + step * .08f)
        }
        p.event(MotionEvent.ACTION_UP, .08f to 0f)
        check(p.xTotal() == 0 && p.actions.isEmpty())
    }
    checkCase("tap jitter remains a click") { p ->
        p.event(MotionEvent.ACTION_DOWN, 0f to 0f)
        p.move(3f, 2f)
        p.move(3f, 2f)
        p.move(1f, 1f)
        p.event(MotionEvent.ACTION_UP, 3f to 2f)
        check(p.actions == listOf("left") && p.movement.isEmpty())
    }
    checkCase("stationary press and release still clicks once") { p ->
        p.event(MotionEvent.ACTION_DOWN, 100f to 40f)
        Handler.advance(80)
        p.event(MotionEvent.ACTION_UP, 100f to 40f)
        check(p.actions == listOf("left") && p.movement.isEmpty())
    }
    checkCase("a tiny move and a second step on lift give one click at the target") { p ->
        p.event(MotionEvent.ACTION_DOWN, 0f to 0f)
        Handler.advance(20)
        p.move(0f, -1f)
        Handler.advance(20)
        p.event(MotionEvent.ACTION_UP, 0f to -2f)
        check(p.actions == listOf("left") && p.movement.isEmpty())
    }
    checkCase("brief drift near the end of a recorded Honor 8 contact still clicks", density = 3f) { p ->
        p.event(MotionEvent.ACTION_DOWN, 0f to 0f)
        Handler.advance(80)
        p.move(1f)
        for (position in listOf(2f, 3f, 6f)) {
            Handler.advance(10)
            p.move(position)
        }
        val beforeLift = p.movement.toList()
        Handler.advance(9)
        p.event(MotionEvent.ACTION_UP, 8f to 0f)
        check(p.actions == listOf("left") && p.movement == beforeLift)
    }
    checkCase("lift-only wobble is tolerated in physical units", density = 3f) { p ->
        p.event(MotionEvent.ACTION_DOWN, 0f to 0f)
        Handler.advance(90)
        p.event(MotionEvent.ACTION_UP, 9f to 0f)
        check(p.actions == listOf("left") && p.movement.isEmpty())
    }
    checkCase("short slides beyond tap slop deliver their final movement", density = 3f) { p ->
        p.event(MotionEvent.ACTION_DOWN, 0f to 0f)
        Handler.advance(20)
        p.move(4f)
        Handler.advance(20)
        p.event(MotionEvent.ACTION_UP, 24f to 0f)
        check(p.actions.isEmpty() && p.xTotal() > 0)
        p.event(MotionEvent.ACTION_DOWN, 0f to 0f)
        p.move(24f)
        p.event(MotionEvent.ACTION_UP, 0f to 0f)
        check(p.actions.isEmpty() && p.movement.last().first < 0)
    }
    checkCase("stationary releases click once each until hold-to-drag takes over") { p ->
        for (duration in listOf(200L, 220L, 249L)) {
            p.event(MotionEvent.ACTION_DOWN, 0f to 0f)
            Handler.advance(duration)
            p.event(MotionEvent.ACTION_UP, 0f to 0f)
            Handler.advance(20)
        }
        check(p.actions == List(3) { "left" } && p.movement.isEmpty())
    }
    checkCase("a hold with slight drift presses and releases only once") { p ->
        p.event(MotionEvent.ACTION_DOWN, 0f to 0f)
        Handler.advance(20)
        p.move(1f)
        Handler.advance(180)
        p.move(2f)
        Handler.advance(50)
        check(p.actions == listOf("drag-start"))
        p.event(MotionEvent.ACTION_UP, 2f to 0f)
        check(p.actions == listOf("drag-start", "drag-end"))
    }
    checkCase("turning off tap-to-click suppresses a finger lift after slight drift", options = GestureOptions(tapEnabled = false)) { p ->
        p.event(MotionEvent.ACTION_DOWN, 0f to 0f)
        Handler.advance(20)
        p.move(1f)
        Handler.advance(20)
        p.event(MotionEvent.ACTION_UP, 2f to 0f)
        check(p.actions.isEmpty() && p.movement == listOf(1 to 0))
    }
    checkCase("cancel discards unconfirmed motion before the next tap or hold") { p ->
        p.event(MotionEvent.ACTION_DOWN, 0f to 0f)
        p.move(1f)
        p.event(MotionEvent.ACTION_CANCEL, 2f to 0f)
        Handler.advance(300)
        p.event(MotionEvent.ACTION_DOWN, 100f to 20f)
        p.event(MotionEvent.ACTION_UP, 100f to 20f)
        check(p.actions == listOf("left") && p.movement.isEmpty())
    }
    checkCase("hold-to-drag still presses and releases") { p ->
        p.event(MotionEvent.ACTION_DOWN, 0f to 0f)
        Handler.advance(250)
        p.move(-1f)
        p.event(MotionEvent.ACTION_UP, -1f to 0f)
        check(p.actions == listOf("drag-start", "drag-end"))
        check(p.movement == listOf(-1 to 0))
    }
    for (withTap in listOf(true, false)) {
        checkCase("held click keeps its button when another finger moves (tap=$withTap)") { p ->
            if (withTap) { p.tap(); Handler.advance(80) }
            p.contacts(MotionEvent.ACTION_DOWN, 7, 7 to (0f to 0f))
            if (!withTap) Handler.advance(250)
            p.contacts(MotionEvent.ACTION_POINTER_DOWN, 12, 7 to (0f to 0f), 12 to (100f to 100f))
            val expected = (if (withTap) listOf("left") else emptyList()) + "drag-start"
            check(p.actions == expected) { p.actions }
            check(p.movement.isEmpty())
            Handler.advance(20)
            // Pointer indices can change; only the moving finger controls the pointer.
            p.contacts(MotionEvent.ACTION_MOVE, 12, 12 to (100f to 101f), 7 to (9f to 20f))
            check(p.movement == listOf(0 to 1)) { p.movement }
            Handler.advance(20)
            p.contacts(MotionEvent.ACTION_MOVE, 12, 12 to (100f to 99f), 7 to (20f to 30f))
            check(p.movement == listOf(0 to 1, 0 to -2))
            p.contacts(MotionEvent.ACTION_POINTER_UP, 7, 12 to (100f to 99f), 7 to (20f to 30f))
            p.contacts(MotionEvent.ACTION_MOVE, 12, 12 to (100f to 200f))
            p.contacts(MotionEvent.ACTION_UP, 12, 12 to (100f to 200f))
            check(p.actions == expected + "drag-end") { p.actions }
            check(p.movement.size == 2 && p.movementWhilePressed.all { it })
        }
    }
    checkCase("moving finger can lift and reposition while anchor holds") { p ->
        p.contacts(MotionEvent.ACTION_DOWN, 7, 7 to (0f to 0f))
        Handler.advance(250)
        p.contacts(MotionEvent.ACTION_POINTER_DOWN, 12, 7 to (0f to 0f), 12 to (100f to 100f))
        Handler.advance(20)
        // A final movement on lift is still sent with the button held.
        p.contacts(MotionEvent.ACTION_POINTER_UP, 12, 7 to (0f to 0f), 12 to (100f to 101f))
        p.contacts(MotionEvent.ACTION_MOVE, 7, 7 to (3f to 4f))
        Handler.advance(400)
        p.contacts(MotionEvent.ACTION_POINTER_DOWN, 3, 3 to (500f to 500f), 7 to (3f to 4f))
        check(p.movement == listOf(0 to 1) && p.actions == listOf("drag-start"))
        Handler.advance(20)
        p.contacts(MotionEvent.ACTION_MOVE, 3, 7 to (3f to 4f), 3 to (499f to 500f))
        p.contacts(MotionEvent.ACTION_POINTER_UP, 3, 7 to (3f to 4f), 3 to (499f to 500f))
        p.contacts(MotionEvent.ACTION_UP, 7, 7 to (3f to 4f))
        check(p.movement == listOf(0 to 1, -1 to 0) && p.movementWhilePressed.all { it })
        check(p.actions == listOf("drag-start", "drag-end"))
    }
    for (end in listOf("cancel", "reset", "third finger", "missing anchor")) {
        checkCase("anchored drag releases once on $end without fallback") { p ->
            p.event(MotionEvent.ACTION_DOWN, 0f to 0f)
            Handler.advance(250)
            p.event(MotionEvent.ACTION_POINTER_DOWN, 0f to 0f, 100f to 0f)
            when (end) {
                "cancel" -> p.event(MotionEvent.ACTION_CANCEL, 0f to 0f, 100f to 0f)
                "reset" -> p.detector.reset()
                "third finger" -> p.event(MotionEvent.ACTION_POINTER_DOWN, 0f to 0f, 100f to 0f, 200f to 0f)
                else -> p.contacts(MotionEvent.ACTION_MOVE, 1, 1 to (100f to 0f))
            }
            p.event(MotionEvent.ACTION_MOVE, 0f to 200f, 100f to 200f, 200f to 200f)
            p.event(MotionEvent.ACTION_POINTER_UP, 0f to 200f, 100f to 200f, 200f to 200f)
            p.event(MotionEvent.ACTION_POINTER_UP, 100f to 200f, 200f to 200f)
            p.event(MotionEvent.ACTION_UP, 200f to 200f)
            p.detector.reset()
            Handler.advance(500)
            check(p.actions == listOf("drag-start", "drag-end") && p.movement.isEmpty()) { p.actions }
        }
    }
    checkCase("tap then single finger slide starts a drag without waiting 250ms") { p ->
        p.tap(); Handler.advance(80)
        p.event(MotionEvent.ACTION_DOWN, 0f to 0f)
        Handler.advance(20)
        p.move(10f)
        p.event(MotionEvent.ACTION_UP, 10f to 0f)
        check(p.actions == listOf("left", "drag-start", "drag-end")) { p.actions }
        check(p.xTotal() > 0 && p.movementWhilePressed.all { it })
    }
    checkCase("two quick taps remain two clicks") { p ->
        p.tap(); Handler.advance(80); p.tap()
        check(p.actions == listOf("left", "left") && p.movement.isEmpty())
    }
    for (reason in listOf("late", "distant", "reset", "disabled taps")) {
        checkCase("ordinary pair scroll after a tap stays scroll when $reason",
            options = GestureOptions(tapEnabled = reason != "disabled taps", inertia = false, doubleTap = false)) { p ->
            p.tap()
            Handler.advance(if (reason == "late") 400 else 80)
            if (reason == "reset") p.detector.reset()
            p.actions.clear()
            val x = if (reason == "distant") 100f else 0f
            p.event(MotionEvent.ACTION_DOWN, x to 0f)
            p.event(MotionEvent.ACTION_POINTER_DOWN, x to 0f, x + 100f to 0f)
            p.event(MotionEvent.ACTION_MOVE, x to 40f, x + 100f to 40f)
            p.event(MotionEvent.ACTION_POINTER_UP, x to 40f, x + 100f to 40f)
            p.event(MotionEvent.ACTION_UP, x + 100f to 40f)
            check(p.actions.isNotEmpty() && p.actions.all { it.startsWith("scroll:") }) { p.actions }
        }
    }
    checkCase("two-finger tap and scroll still work") { p ->
        p.event(MotionEvent.ACTION_DOWN, 0f to 0f)
        p.event(MotionEvent.ACTION_POINTER_DOWN, 0f to 0f, 50f to 0f)
        p.event(MotionEvent.ACTION_POINTER_UP, 0f to 0f, 50f to 0f)
        p.event(MotionEvent.ACTION_UP, 50f to 0f)
        check(p.actions == listOf("right"))
        p.actions.clear()
        p.event(MotionEvent.ACTION_DOWN, 0f to 0f)
        p.event(MotionEvent.ACTION_POINTER_DOWN, 0f to 0f, 50f to 0f)
        p.event(MotionEvent.ACTION_MOVE, 0f to 20f, 50f to 20f)
        check(p.actions == listOf("scroll:-2"))
    }
    checkCase("three- and four-finger swipe callbacks unchanged") { p ->
        p.event(MotionEvent.ACTION_DOWN, 0f to 200f)
        p.event(MotionEvent.ACTION_POINTER_DOWN, 0f to 200f, 50f to 200f, 100f to 200f)
        p.event(MotionEvent.ACTION_MOVE, 0f to 0f, 50f to 0f, 100f to 0f)
        check(p.actions == listOf("three-up"))
        p.detector.reset()
        p.actions.clear()
        p.event(MotionEvent.ACTION_DOWN, 200f to 0f)
        p.event(MotionEvent.ACTION_POINTER_DOWN, 200f to 0f, 250f to 0f, 300f to 0f, 350f to 0f)
        p.event(MotionEvent.ACTION_MOVE, 0f to 0f, 50f to 0f, 100f to 0f, 150f to 0f)
        check(p.actions == listOf("four-left"))
    }
    checkCase("cancel clears pending drag timer") { p ->
        p.event(MotionEvent.ACTION_DOWN, 0f to 0f)
        p.event(MotionEvent.ACTION_CANCEL, 0f to 0f)
        Handler.advance(300)
        check(p.actions.isEmpty())
    }
    checkCase("leaving the touch region releases an active drag") { p ->
        p.event(MotionEvent.ACTION_DOWN, 0f to 0f)
        Handler.advance(250)
        p.event(MotionEvent.ACTION_CANCEL, 0f to 0f)
        check(p.actions == listOf("drag-start", "drag-end"))
        p.detector.reset()
        check(p.actions.count { it == "drag-end" } == 1)
    }
    checkCase(
        "two-finger right swipe commits back once on release at tablet density",
        density = 2f,
    ) { p ->
        p.startPair()
        for (i in 1..12) p.pairMove(i * 20f, i.toFloat())
        check(p.actions.isEmpty()) { "Navigation fired before release: ${p.actions}" }
        p.endPair(240f, 12f)
        check(p.actions == listOf("back") && p.movement.isEmpty())
    }
    checkCase("two-finger left swipe commits forward without a right click", density = 2f) { p ->
        p.startPair()
        p.pairMove(-200f)
        p.endPair(-200f)
        check(p.actions == listOf("forward"))
    }
    checkCase("short horizontal movement is neither navigation nor a tap", density = 2f) { p ->
        p.startPair()
        p.pairMove(80f)
        p.endPair(80f)
        check(p.actions.isEmpty())
    }
    checkCase("reversing the swipe before release cancels navigation", density = 2f) { p ->
        p.startPair()
        p.pairMove(240f)
        p.pairMove(30f)
        p.endPair(30f)
        check(p.actions.isEmpty())
    }
    checkCase("vertical scrolling cannot turn into page navigation") { p ->
        p.startPair()
        p.pairMove(0f, 30f)
        p.pairMove(300f, 40f)
        p.endPair(300f, 40f)
        check(p.actions.any { it.startsWith("scroll:") })
        check(p.actions.none { it in listOf("back", "forward", "right") })
    }
    checkCase("pinch followed by horizontal drift never navigates or clicks") { p ->
        p.startPair()
        p.event(MotionEvent.ACTION_MOVE, -50f to 0f, 150f to 0f)
        p.event(MotionEvent.ACTION_MOVE, 150f to 0f, 350f to 0f)
        p.event(MotionEvent.ACTION_POINTER_UP, 150f to 0f, 350f to 0f)
        p.event(MotionEvent.ACTION_UP, 350f to 0f)
        check(p.actions == listOf("pinch"))
    }
    checkCase("an anchored contact and a moving finger are not a two-finger swipe") { p ->
        p.event(MotionEvent.ACTION_DOWN, 0f to 0f)
        p.event(MotionEvent.ACTION_POINTER_DOWN, 0f to 0f, 0f to 600f)
        p.event(MotionEvent.ACTION_MOVE, 0f to 0f, 300f to 600f)
        p.event(MotionEvent.ACTION_POINTER_UP, 0f to 0f, 300f to 600f)
        p.event(MotionEvent.ACTION_UP, 300f to 600f)
        check(p.actions.isEmpty())
    }
    checkCase("adding a third finger cancels the pending two-finger navigation") { p ->
        p.startPair()
        p.pairMove(200f)
        p.event(MotionEvent.ACTION_POINTER_DOWN, 200f to 0f, 300f to 0f, 400f to 0f)
        p.event(MotionEvent.ACTION_POINTER_UP, 200f to 0f, 300f to 0f, 400f to 0f)
        p.endPair(200f)
        check(p.actions.none { it == "back" || it == "forward" })
    }
    checkCase("cancel or leaving the region discards pending navigation") { p ->
        p.startPair()
        p.pairMove(200f)
        p.event(MotionEvent.ACTION_CANCEL, 200f to 0f, 300f to 0f)
        check(p.actions.isEmpty())
        p.startPair()
        p.endPair(0f)
        check(p.actions == listOf("right"))
    }
    checkCase(
        "turning navigation off suppresses swipes while retaining scroll",
        navigationEnabled = false,
    ) { p ->
        p.startPair()
        p.pairMove(200f)
        p.endPair(200f)
        check(p.actions.isEmpty())
        p.startPair()
        p.pairMove(0f, 30f)
        p.endPair(0f, 30f)
        check(p.actions == listOf("scroll:-3"))
    }
    checkCase("next contact pair can navigate again after both fingers lift") { p ->
        p.startPair()
        p.pairMove(200f)
        p.endPair(200f)
        p.startPair()
        p.pairMove(-200f)
        p.endPair(-200f)
        check(p.actions == listOf("back", "forward"))
    }
    checkCase("opening fingers zooms in by discrete steps without navigation") { p ->
        p.startPair()
        for (i in 1..50) p.event(MotionEvent.ACTION_MOVE, -i.toFloat() to 0f, 100f + i to 0f)
        p.event(MotionEvent.ACTION_POINTER_UP, -50f to 0f, 150f to 0f)
        p.event(MotionEvent.ACTION_UP, 150f to 0f)
        check(p.zoomScales.size in 2..4 && p.zoomScales.all { it > 1f })
        check(p.actions.all { it == "pinch" })
    }
    checkCase("closing fingers zooms out without scrolling or a right click") { p ->
        p.startPair()
        for (i in 1..25) p.event(MotionEvent.ACTION_MOVE, i.toFloat() to 0f, 100f - i to 0f)
        p.event(MotionEvent.ACTION_POINTER_UP, 25f to 0f, 75f to 0f)
        p.event(MotionEvent.ACTION_UP, 75f to 0f)
        check(p.zoomScales.size in 1..3 && p.zoomScales.all { it < 1f })
        check(p.actions.all { it == "pinch" })
    }
    checkCase("stationary pinch and small spacing jitter do not repeat zoom") { p ->
        p.startPair()
        p.event(MotionEvent.ACTION_MOVE, -30f to 0f, 130f to 0f)
        repeat(30) { p.event(MotionEvent.ACTION_MOVE, -31f to 0f, 131f to 0f) }
        check(p.zoomScales.size == 1)
    }
    checkCase("a stationary palm and one moving finger never zoom") { p ->
        p.startPair()
        p.event(MotionEvent.ACTION_MOVE, 0f to 0f, 120f to 0f)
        p.event(MotionEvent.ACTION_MOVE, 0f to 0f, 160f to 0f)
        p.event(MotionEvent.ACTION_POINTER_UP, 0f to 0f, 160f to 0f)
        p.event(MotionEvent.ACTION_UP, 160f to 0f)
        check(p.zoomScales.isEmpty() && p.actions.isEmpty())
    }
    checkCase("reversing a pinch changes zoom direction without navigation") { p ->
        p.startPair()
        p.event(MotionEvent.ACTION_MOVE, -40f to 0f, 140f to 0f)
        p.event(MotionEvent.ACTION_MOVE, 0f to 0f, 100f to 0f)
        p.endPair(0f)
        check(p.zoomScales.size == 2 && p.zoomScales[0] > 1f && p.zoomScales[1] < 1f)
        check(p.actions == listOf("pinch", "pinch"))
    }
    checkCase("slight palm drift plus a large finger movement never zooms", density = 2f) { p ->
        p.startPair()
        for (i in 1..30) p.event(MotionEvent.ACTION_MOVE, -i / 3f to 0f, 100f + i * 10f to 0f)
        p.event(MotionEvent.ACTION_POINTER_UP, -10f to 0f, 400f to 0f)
        p.event(MotionEvent.ACTION_UP, 400f to 0f)
        check(p.actions.isEmpty())
    }
    checkCase(
        "uneven hand drift is rejected even above absolute travel thresholds",
        density = 2f,
    ) { p ->
        p.startPair()
        p.event(MotionEvent.ACTION_MOVE, -30f to 0f, 400f to 0f)
        p.event(MotionEvent.ACTION_POINTER_UP, -30f to 0f, 400f to 0f)
        p.event(MotionEvent.ACTION_UP, 400f to 0f)
        check(p.actions.isEmpty())
    }
    checkCase("small symmetric spacing changes do not begin zoom", density = 2f) { p ->
        p.startPair()
        p.event(MotionEvent.ACTION_MOVE, -25f to 0f, 125f to 0f)
        p.event(MotionEvent.ACTION_POINTER_UP, -25f to 0f, 125f to 0f)
        p.event(MotionEvent.ACTION_UP, 125f to 0f)
        check(p.actions.isEmpty())
    }
    checkCase("intentional pinch at tablet density still zooms both ways", density = 2f) { p ->
        p.event(MotionEvent.ACTION_DOWN, 0f to 0f)
        p.event(MotionEvent.ACTION_POINTER_DOWN, 0f to 0f, 200f to 0f)
        for (i in 1..20) p.event(MotionEvent.ACTION_MOVE, -i * 5f to 0f, 200f + i * 5f to 0f)
        check(p.zoomScales.size == 3 && p.zoomScales.all { it > 1f })
        for (i in 1..20) p.event(MotionEvent.ACTION_MOVE, -100f + i * 5f to 0f, 300f - i * 5f to 0f)
        check(p.zoomScales.any { it < 1f } && p.actions.all { it == "pinch" })
    }
    checkCase("after pinch starts one stopped finger cannot keep zooming", density = 2f) { p ->
        p.startPair()
        p.event(MotionEvent.ACTION_MOVE, -40f to 0f, 140f to 0f)
        check(p.zoomScales.size == 1)
        for (i in 1..20) p.event(MotionEvent.ACTION_MOVE, -40f to 0f, 140f + i * 10f to 0f)
        check(p.zoomScales.size == 1)
    }
    checkCase("vertical stationary palm is not a pinch", density = 2f) { p ->
        p.event(MotionEvent.ACTION_DOWN, 0f to 0f)
        p.event(MotionEvent.ACTION_POINTER_DOWN, 0f to 0f, 0f to 200f)
        for (i in 1..20) p.event(MotionEvent.ACTION_MOVE, 0f to 0f, 0f to 200f + i * 10f)
        check(p.zoomScales.isEmpty())
    }
    checkCase("intentional vertical pinch remains available", density = 2f) { p ->
        p.event(MotionEvent.ACTION_DOWN, 0f to 0f)
        p.event(MotionEvent.ACTION_POINTER_DOWN, 0f to 0f, 0f to 200f)
        for (i in 1..20) p.event(MotionEvent.ACTION_MOVE, 0f to -i * 5f, 0f to 200f + i * 5f)
        check(p.zoomScales.size == 3 && p.actions.all { it == "pinch" })
    }
    checkCase("four-finger up and down have distinct actions") { p ->
        for ((dy, action) in listOf(-150f to "FOUR_UP", 150f to "FOUR_DOWN")) {
            p.detector.reset(); p.actions.clear()
            p.event(MotionEvent.ACTION_DOWN, 100f to 200f)
            p.event(MotionEvent.ACTION_POINTER_DOWN, 100f to 200f, 150f to 200f, 200f to 200f, 250f to 200f)
            p.event(MotionEvent.ACTION_MOVE, 100f to 200f + dy, 150f to 200f + dy, 200f to 200f + dy, 250f to 200f + dy)
            check(p.actions == listOf(action)) { p.actions }
        }
    }
    checkCase("four-finger spread triggers once without a swipe") { p ->
        p.event(MotionEvent.ACTION_DOWN, 150f to 150f)
        p.event(MotionEvent.ACTION_POINTER_DOWN, 150f to 150f, 250f to 150f, 150f to 250f, 250f to 250f)
        p.event(MotionEvent.ACTION_MOVE, 100f to 100f, 300f to 100f, 100f to 300f, 300f to 300f)
        p.event(MotionEvent.ACTION_MOVE, 80f to 80f, 320f to 80f, 80f to 320f, 320f to 320f)
        check(p.actions == listOf("FOUR_SPREAD")) { p.actions }
    }
    checkCase("four-finger pinch supports the app launcher binding") { p ->
        p.event(MotionEvent.ACTION_DOWN, 100f to 100f)
        p.event(MotionEvent.ACTION_POINTER_DOWN, 100f to 100f, 300f to 100f, 100f to 300f, 300f to 300f)
        p.event(MotionEvent.ACTION_MOVE, 150f to 150f, 250f to 150f, 150f to 250f, 250f to 250f)
        check(p.actions == listOf("FOUR_PINCH")) { p.actions }
    }
    checkCase("a stationary fourth contact blocks a four-finger pinch") { p ->
        p.event(MotionEvent.ACTION_DOWN, 100f to 100f)
        p.event(MotionEvent.ACTION_POINTER_DOWN, 100f to 100f, 300f to 100f, 100f to 300f, 300f to 300f)
        p.event(MotionEvent.ACTION_MOVE, 140f to 140f, 260f to 140f, 140f to 260f, 300f to 300f)
        check(p.actions.isEmpty()) { p.actions }
    }
    checkCase("disabled three and four finger gestures emit nothing", options = GestureOptions(
        threeFingerEnabled = false, fourFingerEnabled = false, inertia = false, doubleTap = false)) { p ->
        p.event(MotionEvent.ACTION_DOWN, 100f to 200f)
        p.event(MotionEvent.ACTION_POINTER_DOWN, 100f to 200f, 150f to 200f, 200f to 200f)
        p.event(MotionEvent.ACTION_MOVE, 100f to 0f, 150f to 0f, 200f to 0f)
        p.event(MotionEvent.ACTION_POINTER_DOWN, 100f to 0f, 150f to 0f, 200f to 0f, 250f to 0f)
        p.event(MotionEvent.ACTION_MOVE, 100f to 200f, 150f to 200f, 200f to 200f, 250f to 200f)
        check(p.actions.isEmpty())
    }
    checkCase("three-finger drag releases on the first lift without fallback", options = GestureOptions(threeFingerDrag = true)) { p ->
        p.event(MotionEvent.ACTION_DOWN, 100f to 100f)
        p.event(MotionEvent.ACTION_POINTER_DOWN, 100f to 100f, 150f to 100f, 200f to 100f)
        p.event(MotionEvent.ACTION_MOVE, 200f to 100f, 250f to 100f, 300f to 100f)
        check(p.actions == listOf("drag-start") && p.movement.isNotEmpty())
        p.event(MotionEvent.ACTION_POINTER_UP, 200f to 100f, 250f to 100f, 300f to 100f)
        p.event(MotionEvent.ACTION_MOVE, 250f to 300f, 300f to 300f)
        p.event(MotionEvent.ACTION_POINTER_UP, 250f to 300f, 300f to 300f)
        p.event(MotionEvent.ACTION_UP, 300f to 300f)
        check(p.actions == listOf("drag-start", "drag-end")) { p.actions }
    }
    checkCase("three-finger drag cancel releases exactly once", options = GestureOptions(threeFingerDrag = true)) { p ->
        p.event(MotionEvent.ACTION_DOWN, 0f to 0f)
        p.event(MotionEvent.ACTION_POINTER_DOWN, 0f to 0f, 50f to 0f, 100f to 0f)
        p.event(MotionEvent.ACTION_MOVE, 10f to 0f, 60f to 0f, 110f to 0f)
        p.detector.reset(); p.detector.reset()
        check(p.actions == listOf("drag-start", "drag-end"))
    }
    checkCase("three-finger tap remains distinct from a short drag", options = GestureOptions(threeFingerDrag = true)) { p ->
        p.event(MotionEvent.ACTION_DOWN, 0f to 0f)
        p.event(MotionEvent.ACTION_POINTER_DOWN, 0f to 0f, 50f to 0f, 100f to 0f)
        p.event(MotionEvent.ACTION_POINTER_UP, 0f to 0f, 50f to 0f, 100f to 0f)
        p.event(MotionEvent.ACTION_POINTER_UP, 50f to 0f, 100f to 0f)
        p.event(MotionEvent.ACTION_UP, 100f to 0f)
        check(p.actions == listOf("middle"))
    }
    checkCase("adding a fourth finger after a swipe cannot fire another action") { p ->
        p.event(MotionEvent.ACTION_DOWN, 0f to 200f)
        p.event(MotionEvent.ACTION_POINTER_DOWN, 0f to 200f, 50f to 200f, 100f to 200f)
        p.event(MotionEvent.ACTION_MOVE, 0f to 0f, 50f to 0f, 100f to 0f)
        p.event(MotionEvent.ACTION_POINTER_DOWN, 0f to 0f, 50f to 0f, 100f to 0f, 150f to 0f)
        p.event(MotionEvent.ACTION_MOVE, 200f to 0f, 250f to 0f, 300f to 0f, 350f to 0f)
        check(p.actions == listOf("three-up"))
    }
    checkCase("horizontal scrolling never sends history", options = GestureOptions(horizontalScrolling = true, inertia = false)) { p ->
        p.startPair()
        p.pairMove(25f)
        p.pairMove(45f)
        p.endPair(45f)
        check(p.actions == listOf("horizontal:-2", "horizontal:-2")) { p.actions }
    }
    checkCase("slow scroll retains sub-tick movements") { p ->
        p.startPair(); p.pairMove(0f, 10f)
        val before = p.actions.size
        for (i in 1..100) p.pairMove(0f, 10f + i * .1f)
        check(p.actions.size > before)
        check(p.actions.filter { it.startsWith("scroll:") }.sumOf { it.substringAfter(':').toInt() } == -2) { p.actions }
    }
    checkCase("scroll direction preference reverses output", options = GestureOptions(naturalScroll = false, inertia = false)) { p ->
        p.startPair(); p.pairMove(0f, 40f)
        check(p.actions == listOf("scroll:4")) { p.actions }
    }
    checkCase("inertia decays and has a hard duration bound", options = GestureOptions(inertia = true, doubleTap = false)) { p ->
        p.startPair()
        repeat(6) { Handler.advance(16); p.pairMove(0f, (it + 1) * 20f) }
        p.endPair(0f, 120f)
        val before = p.actions.size
        Handler.advance(1200)
        check(p.actions.size > before) { p.actions }
        val after = p.actions.size
        Handler.advance(2000)
        check(p.actions.size == after)
    }
    checkCase("new contact stops inertia immediately", options = GestureOptions(inertia = true, doubleTap = false)) { p ->
        p.startPair(); Handler.advance(16); p.pairMove(0f, 80f); p.endPair(0f, 80f)
        Handler.advance(32)
        p.event(MotionEvent.ACTION_DOWN, 0f to 0f)
        p.move(10f)
        val before = p.actions.size
        Handler.advance(1000)
        check(p.actions.size == before)
    }
    checkCase("pause before release suppresses inertia", options = GestureOptions(inertia = true, doubleTap = false)) { p ->
        p.startPair(); Handler.advance(16); p.pairMove(0f, 80f)
        Handler.advance(120); p.endPair(0f, 80f)
        val before = p.actions.size
        Handler.advance(1500)
        check(p.actions.size == before)
    }
    checkCase("cancel stops inertia and delayed right-click", options = GestureOptions()) { p ->
        p.startPair(); Handler.advance(16); p.pairMove(0f, 80f); p.endPair(0f, 80f)
        p.detector.reset()
        val before = p.actions.size
        Handler.advance(2000)
        check(p.actions.size == before)
        p.startPair(); p.endPair(0f); p.detector.reset(); Handler.advance(500)
        check(p.actions.size == before)
    }
    checkCase("double two-finger tap emits once without right-click", options = GestureOptions()) { p ->
        p.startPair(); p.endPair(0f)
        Handler.advance(100)
        p.startPair(); p.endPair(0f)
        Handler.advance(500)
        check(p.actions == listOf("TWO_DOUBLE_TAP")) { p.actions }
    }
    checkCase("single two-finger tap emits delayed right-click", options = GestureOptions()) { p ->
        p.startPair(); p.endPair(0f)
        check(p.actions.isEmpty())
        Handler.advance(280)
        check(p.actions == listOf("right"))
    }
    checkCase("moving the second tap does not zoom or click", options = GestureOptions()) { p ->
        p.startPair(); p.endPair(0f); Handler.advance(100)
        p.startPair(); p.pairMove(0f, 50f); p.endPair(0f, 50f)
        Handler.advance(1500)
        check(p.actions.all { it.startsWith("scroll:") }) { p.actions }
    }
    checkCase("optional anchored-finger pinch works", options = GestureOptions(conservativePinch = false)) { p ->
        p.startPair()
        p.event(MotionEvent.ACTION_MOVE, 0f to 0f, 160f to 0f)
        check(p.actions == listOf("pinch")) { p.actions }
    }
    checkCase("disabled pinch never sends zoom", options = GestureOptions(pinchEnabled = false)) { p ->
        p.startPair(); p.event(MotionEvent.ACTION_MOVE, -50f to 0f, 150f to 0f)
        check("pinch" !in p.actions)
    }
    checkCase("rotation locks intent and cannot fall through to right-click", options = GestureOptions(rotation = true)) { p ->
        p.startPair()
        p.event(MotionEvent.ACTION_MOVE, 6.7f to -25f, 93.3f to 25f)
        p.event(MotionEvent.ACTION_POINTER_UP, 6.7f to -25f, 93.3f to 25f)
        p.event(MotionEvent.ACTION_UP, 93.3f to 25f)
        Handler.advance(400)
        check(p.actions == listOf("ROTATE_RIGHT")) { p.actions }
    }
    checkCase("right-edge action takes priority and only commits on release", options = GestureOptions(edgeSwipe = true, horizontalScrolling = true)) { p ->
        p.detector.setSurfaceWidth(500f)
        p.event(MotionEvent.ACTION_DOWN, 480f to 0f)
        p.event(MotionEvent.ACTION_POINTER_DOWN, 480f to 0f, 485f to 100f)
        p.event(MotionEvent.ACTION_MOVE, 380f to 0f, 385f to 100f)
        check(p.actions.isEmpty())
        p.event(MotionEvent.ACTION_POINTER_UP, 380f to 0f, 385f to 100f)
        p.event(MotionEvent.ACTION_UP, 385f to 100f)
        check(p.actions == listOf("RIGHT_EDGE")) { p.actions }
    }
    checkCase("interior two-finger swipe keeps normal navigation", options = GestureOptions(edgeSwipe = true)) { p ->
        p.detector.setSurfaceWidth(500f)
        p.startPair(); p.pairMove(-100f); p.endPair(-100f)
        check(p.actions == listOf("forward"))
    }
    checkCase("swipe threshold scales with screen density", density = 3f) { p ->
        p.event(MotionEvent.ACTION_DOWN, 0f to 200f)
        p.event(MotionEvent.ACTION_POINTER_DOWN, 0f to 200f, 50f to 200f, 100f to 200f)
        p.event(MotionEvent.ACTION_MOVE, 0f to 80f, 50f to 80f, 100f to 80f)
        check(p.actions.isEmpty())
        p.event(MotionEvent.ACTION_MOVE, 0f to 40f, 50f to 40f, 100f to 40f)
        check(p.actions == listOf("three-up"))
    }
    checkCase("brief three-finger contact loss can recover and restart swipe travel", density = 3f) { p ->
        p.event(MotionEvent.ACTION_DOWN, 100f to 200f)
        p.event(MotionEvent.ACTION_POINTER_DOWN, 100f to 200f, 150f to 200f, 200f to 200f)
        p.event(MotionEvent.ACTION_MOVE, 90f to 200f, 140f to 200f, 190f to 200f)
        p.event(MotionEvent.ACTION_POINTER_UP, 90f to 200f, 140f to 200f, 190f to 200f)
        Handler.advance(40)
        // Rejoining at a different centroid must not itself trigger a swipe.
        p.event(MotionEvent.ACTION_POINTER_DOWN, 400f to 200f, 450f to 200f, 500f to 200f)
        check(p.actions.isEmpty())
        p.event(MotionEvent.ACTION_MOVE, 240f to 200f, 290f to 200f, 340f to 200f)
        p.event(MotionEvent.ACTION_MOVE, 200f to 200f, 250f to 200f, 300f to 200f)
        check(p.actions == listOf("three-left")) { p.actions }
    }
    checkCase("three-finger recovery without new movement never becomes a tap") { p ->
        p.event(MotionEvent.ACTION_DOWN, 100f to 200f)
        p.event(MotionEvent.ACTION_POINTER_DOWN, 100f to 200f, 150f to 200f, 200f to 200f)
        p.event(MotionEvent.ACTION_POINTER_UP, 100f to 200f, 150f to 200f, 200f to 200f)
        Handler.advance(40)
        p.event(MotionEvent.ACTION_POINTER_DOWN, 100f to 200f, 150f to 200f, 200f to 200f)
        p.event(MotionEvent.ACTION_POINTER_UP, 100f to 200f, 150f to 200f, 200f to 200f)
        p.event(MotionEvent.ACTION_POINTER_UP, 150f to 200f, 200f to 200f)
        p.event(MotionEvent.ACTION_UP, 200f to 200f)
        check(p.actions.isEmpty()) { p.actions }
    }
    for (scenario in listOf("late return", "two contacts lost", "different IDs", "already committed", "cancelled")) {
        checkCase("three-finger recovery rejects $scenario", density = 3f) { p ->
            p.event(MotionEvent.ACTION_DOWN, 100f to 200f)
            p.event(MotionEvent.ACTION_POINTER_DOWN, 100f to 200f, 150f to 200f, 200f to 200f)
            if (scenario == "already committed")
                p.event(MotionEvent.ACTION_MOVE, 300f to 200f, 350f to 200f, 400f to 200f)
            p.event(MotionEvent.ACTION_POINTER_UP, 100f to 200f, 150f to 200f, 200f to 200f)
            if (scenario == "two contacts lost") p.event(MotionEvent.ACTION_POINTER_UP, 150f to 200f, 200f to 200f)
            if (scenario == "cancelled") p.event(MotionEvent.ACTION_CANCEL, 150f to 200f, 200f to 200f)
            Handler.advance(if (scenario == "late return") 150 else 40)
            p.detector.handleTouchEvent(MotionEvent(MotionEvent.ACTION_POINTER_DOWN,
                listOf(100f to 200f, 150f to 200f, 200f to 200f),
                pointerIds = if (scenario == "different IDs") listOf(0, 1, 3) else listOf(0, 1, 2)))
            p.event(MotionEvent.ACTION_MOVE, 300f to 200f, 350f to 200f, 400f to 200f)
            check(p.actions == if (scenario == "already committed") listOf("three-right") else emptyList<String>()) { p.actions }
        }
    }
    println(
        "$checks gesture checks passed (host Android event/timer substitutes; device dispatch checked separately)."
    )
}
