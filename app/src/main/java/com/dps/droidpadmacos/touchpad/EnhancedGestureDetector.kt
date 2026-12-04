package com.dps.droidpadmacos.touchpad

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlin.math.atan2
import kotlin.math.exp

class EnhancedGestureDetector(
    private val onMove: (deltaX: Int, deltaY: Int) -> Unit,
    private val onLeftClick: () -> Unit,
    private val onRightClick: () -> Unit,
    private val onMiddleClick: () -> Unit,
    private val onScroll: (deltaY: Int) -> Unit,
    private val onThreeFingerSwipeUp: () -> Unit,
    private val onThreeFingerSwipeDown: () -> Unit,
    private val onThreeFingerSwipeLeft: () -> Unit,
    private val onThreeFingerSwipeRight: () -> Unit,
    private val onFourFingerSwipeLeft: () -> Unit,
    private val onFourFingerSwipeRight: () -> Unit,
    private val onPinchZoom: (scale: Float) -> Unit,
    private val onDragStart: () -> Unit = {},  // Called when drag begins (press button)
    private val onDragEnd: () -> Unit = {},    // Called when drag ends (release button)
    private val onTwoFingerSwipeLeft: () -> Unit = {},
    private val onTwoFingerSwipeRight: () -> Unit = {},
    private val twoFingerNavigationEnabled: Boolean = true,
    touchDensity: Float = 1f,
    private val options: GestureOptions = GestureOptions(inertia = false, doubleTap = false),
    private val onHorizontalScroll: (Int) -> Unit = {},
    private val onGesture: (GestureSlot) -> Unit = {},
    private val onStopScrolling: () -> Unit = {},
) {
    private val density = touchDensity.coerceAtLeast(1f)
    private var surfaceWidth = 0f
    fun setSurfaceWidth(width: Float) { surfaceWidth = width }

    private var lastX = 0f
    private var lastY = 0f
    private var touchStartX = 0f
    private var touchStartY = 0f
    private var furthestTapTravel = 0f
    private var lastPointerSampleTime = 0L
    private var sampledMotionTime = 0L
    private var trackingPointer = false
    private var singleTapCandidate = false
    private var touchStartTime = 0L
    private var initialPointerCount = 0
    private var isScrolling = false
    private var lastScrollY = 0f
    private var isGesturing = false
    private var isDragging = false  // Track if we're in drag mode
    private var pendingMoveX = 0f
    private var pendingMoveY = 0f
    private var anchorPointerId = -1
    private var dragPointerId = -1
    private var anchoredDrag = false
    private var tapDragCandidate = false
    private var lastTapTime = -1000L
    private var lastTapX = 0f
    private var lastTapY = 0f

    private enum class TwoFingerGesture { PENDING, SCROLL, PINCH, HORIZONTAL, ROTATE, EDGE }
    private var twoFingerGesture = TwoFingerGesture.PENDING
    private var twoFingerMoved = false
    private var twoFingerEnded = false
    private var twoFingerStartX = 0f
    private var twoFingerStartY = 0f
    private var firstFingerStartX = 0f
    private var secondFingerStartX = 0f
    private var pairStartsAtRightEdge = false
    private var lastScrollX = 0f
    private var scrollRemainder = 0f
    private var scrollVelocity = 0f
    private var lastScrollTime = 0L
    private var lastScrollMotionTime = 0L
    private var horizontalScroll = false
    private var momentumTime = 0L
    private var momentumStart = 0L
    private var initialAngle = 0f
    private var rotationAngle = 0f
    private var multiStartRadius = 0f
    private var multiStartPoints = emptyList<Pair<Float, Float>>()
    private var sequenceEnded = false
    private var canceledSequence = false
    private var multiMoved = false
    private var threeDrag = false
    private var threeFingerIds = emptySet<Int>()
    private var threeFingerLiftTime = -1L
    private var lastPairTapTime = -1000L
    private var lastPairTapX = 0f
    private var lastPairTapY = 0f
    private var pairTapX = 0f
    private var pairTapY = 0f
    private var secondPairTap = false
    private val twoFingerSlop = 8f * touchDensity.coerceAtLeast(1f)
    private val navigationThreshold = 64f * touchDensity.coerceAtLeast(1f)
    private val horizontalDominance = 1.5f
    private val pinchStartDistance = 32f * touchDensity.coerceAtLeast(1f)
    private val pinchStartFingerTravel = 12f * touchDensity.coerceAtLeast(1f)
    private val pinchStepFingerTravel = 8f * touchDensity.coerceAtLeast(1f)

    // For three/four finger gestures
    private var gestureStartX = 0f
    private var gestureStartY = 0f

    // For pinch zoom
    private var initialDistance = 0f
    private var pinchFirstX = 0f
    private var pinchFirstY = 0f
    private var pinchSecondX = 0f
    private var pinchSecondY = 0f

    // Handler for drag timer
    private val handler = Handler(Looper.getMainLooper())
    private val rightTapTimer = Runnable {
        lastPairTapTime = -1000L
        if (options.rightTapEnabled) onRightClick()
    }
    private val momentum = object : Runnable {
        override fun run() {
            val now = SystemClock.uptimeMillis()
            val dt = (now - momentumTime).coerceIn(1L, 40L)
            momentumTime = now
            if (now - momentumStart > 1200L || abs(scrollVelocity) < .003f) return
            emitScroll(scrollVelocity * dt)
            scrollVelocity *= exp(-dt / 180f)
            handler.postDelayed(this, 16)
        }
    }
    private val dragTimer = Runnable {
        // Timer fired - start drag if finger is still down and hasn't moved much
        if (initialPointerCount == 1 && singleTapCandidate) {
            startSingleFingerDrag()
        }
    }

    // Sensitivity settings
    private var movementSensitivity = DEFAULT_MOVEMENT_SENSITIVITY
    private var scrollSensitivity = 1.0f

    // Thresholds
    private val tapTimeThreshold = 200L
    private val tapSlop = 6f * density
    private val dragTimeThreshold = 250L    // Hold for 250ms to start dragging
    private val gestureThreshold = options.normalized().swipeDistanceDp * density

    fun handleTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                handleActionDown(event)
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                handlePointerDown(event)
            }
            MotionEvent.ACTION_MOVE -> {
                handleActionMove(event)
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> {
                handleActionUp(event)
            }
            MotionEvent.ACTION_CANCEL -> {
                reset()
            }
        }
        return true
    }

    private fun handleActionDown(event: MotionEvent) {
        handler.removeCallbacks(momentum)
        onStopScrolling()
        sequenceEnded = false
        canceledSequence = false
        secondPairTap = false
        multiMoved = false
        threeDrag = false
        threeFingerIds = emptySet()
        threeFingerLiftTime = -1L
        scrollRemainder = 0f
        scrollVelocity = 0f
        lastX = event.x
        lastY = event.y
        touchStartX = event.x
        touchStartY = event.y
        furthestTapTravel = 0f
        lastPointerSampleTime = event.eventTime
        sampledMotionTime = 0L
        touchStartTime = SystemClock.uptimeMillis()
        tapDragCandidate = options.tapEnabled && touchStartTime - lastTapTime in 0L..280L &&
            distance(event.x - lastTapX, event.y - lastTapY) <= 40f * density
        lastTapTime = -1000L
        anchorPointerId = event.getPointerId(0)
        dragPointerId = anchorPointerId
        anchoredDrag = false
        initialPointerCount = 1
        trackingPointer = false
        singleTapCandidate = true
        isScrolling = false
        isGesturing = false
        isDragging = false
        pendingMoveX = 0f
        pendingMoveY = 0f
        twoFingerMoved = false
        twoFingerEnded = false
        twoFingerGesture = TwoFingerGesture.PENDING

        // Start drag timer - will trigger after dragTimeThreshold if finger stays down
        handler.postDelayed(dragTimer, dragTimeThreshold)
    }

    private fun handlePointerDown(event: MotionEvent) {
        // After cancellation/reset, a new ACTION_DOWN must establish a new sequence.
        if (initialPointerCount == 0) return
        // Cancel drag timer when second finger goes down
        handler.removeCallbacks(dragTimer)
        if (!sequenceEnded && initialPointerCount == 1 && (isDragging || tapDragCandidate)) {
            if (event.pointerCount == 2 && event.findPointerIndex(anchorPointerId) >= 0) {
                if (!isDragging) startSingleFingerDrag()
                anchoredDrag = true
                dragPointerId = event.getPointerId(event.actionIndex)
                // Switching fingers must not move the cursor between their positions.
                lastX = event.getX(event.actionIndex)
                lastY = event.getY(event.actionIndex)
                lastPointerSampleTime = event.eventTime
                pendingMoveX = 0f
                pendingMoveY = 0f
            } else {
                endSingleFingerDrag()
            }
            return
        }
        tapDragCandidate = false
        if (isDragging) {
            onDragEnd()
            isDragging = false
            if (threeDrag) { sequenceEnded = true; canceledSequence = true }
        }
        // Some touch controllers briefly lose one contact. Resume only the same
        // uncommitted three-finger group, with a new origin after all three return.
        val recoveredThree = sequenceEnded && !canceledSequence && !isGesturing &&
            initialPointerCount == 3 && !options.threeFingerDrag && event.pointerCount == 3 &&
            threeFingerLiftTime >= 0 && event.eventTime - threeFingerLiftTime in 0L..80L &&
            (0 until event.pointerCount).map { event.getPointerId(it) }.toSet() == threeFingerIds
        if (recoveredThree) sequenceEnded = false
        if (isGesturing || sequenceEnded || event.pointerCount > 4) {
            sequenceEnded = true
            canceledSequence = true
            return
        }
        if (event.pointerCount > 2) {
            handler.removeCallbacks(rightTapTimer)
            lastPairTapTime = -1000L
            secondPairTap = false
        }
        if (event.pointerCount > 2) twoFingerEnded = true

        when (event.pointerCount) {
            2 -> {
                initialPointerCount = 2
                isScrolling = false
                twoFingerMoved = false
                twoFingerEnded = false
                twoFingerGesture = TwoFingerGesture.PENDING
                twoFingerStartX = calculateAverageX(event)
                twoFingerStartY = calculateAverageY(event)
                firstFingerStartX = event.getX(0)
                secondFingerStartX = event.getX(1)
                lastScrollY = calculateAverageY(event)
                lastScrollX = calculateAverageX(event)
                lastScrollTime = SystemClock.uptimeMillis()
                lastScrollMotionTime = lastScrollTime
                initialAngle = angle(event)
                rotationAngle = initialAngle
                pairStartsAtRightEdge = options.edgeSwipe && surfaceWidth > 0f &&
                    (0..1).all { event.getX(it) >= surfaceWidth - 40f * density }
                secondPairTap = options.doubleTap &&
                    SystemClock.uptimeMillis() - lastPairTapTime in 0L..280L &&
                    distance(lastScrollX - lastPairTapX, lastScrollY - lastPairTapY) < 40f * density
                if (secondPairTap) {
                    handler.removeCallbacks(rightTapTimer)
                    lastPairTapTime = -1000L
                }
                touchStartTime = SystemClock.uptimeMillis()
                rememberPinchPositions(event)
            }
            3 -> {
                initialPointerCount = 3
                isGesturing = false
                gestureStartX = calculateAverageX(event)
                gestureStartY = calculateAverageY(event)
                lastX = gestureStartX
                lastY = gestureStartY
                // A recovered group must move again; it must never become a three-finger tap.
                multiMoved = recoveredThree
                threeFingerIds = (0 until event.pointerCount).map { event.getPointerId(it) }.toSet()
                threeFingerLiftTime = -1L
                touchStartTime = SystemClock.uptimeMillis()
            }
            4 -> {
                initialPointerCount = 4
                isGesturing = false
                gestureStartX = calculateAverageX(event)
                gestureStartY = calculateAverageY(event)
                multiStartRadius = radius(event)
                multiStartPoints = (0 until 4).map { event.getX(it) to event.getY(it) }
                multiMoved = false
                touchStartTime = SystemClock.uptimeMillis()
            }
        }
    }

    private fun handleActionMove(event: MotionEvent) {
        if (sequenceEnded || initialPointerCount == 0) return
        if (isDragging && !threeDrag) {
            handleDragMove(event)
            return
        }
        when (event.pointerCount) {
            1 -> handleSingleFingerMove(event)
            2 -> handleTwoFingerMove(event)
            3 -> handleThreeFingerMove(event)
            4 -> handleFourFingerMove(event)
        }
    }

    private fun handleSingleFingerMove(event: MotionEvent) {
        if (initialPointerCount != 1) return

        val deltaX = event.x - lastX
        val deltaY = event.y - lastY
        if (deltaX == 0f && deltaY == 0f) return

        val elapsed = (event.eventTime - lastPointerSampleTime).coerceAtLeast(0L)
        if (singleTapCandidate) {
            val travel = distance(event.x - touchStartX, event.y - touchStartY)
            if (event.actionMasked == MotionEvent.ACTION_UP && options.tapEnabled && travel <= tapSlop) return

            if (tapDragCandidate && travel > tapSlop) startSingleFingerDrag()

            if (furthestTapTravel > 0f) sampledMotionTime += elapsed.coerceAtMost(MAX_MOTION_INTERVAL_MS)
            val continuesOutward = (lastX - touchStartX) * deltaX + (lastY - touchStartY) * deltaY > 0f
            if (travel > POINTER_START_PX || (travel > furthestTapTravel && continuesOutward)) trackingPointer = true
            furthestTapTravel = maxOf(furthestTapTravel, travel)
            if (travel > tapSlop || (trackingPointer && sampledMotionTime >= SUSTAINED_MOTION_MS)) {
                singleTapCandidate = false
                handler.removeCallbacks(dragTimer)
            }
        }

        lastPointerSampleTime = event.eventTime
        lastX = event.x
        lastY = event.y
        if (trackingPointer || isDragging) {
            emitPointerDelta(deltaX, deltaY, elapsed)
        }
    }

    private fun startSingleFingerDrag() {
        handler.removeCallbacks(dragTimer)
        tapDragCandidate = false
        singleTapCandidate = false
        isDragging = true
        onDragStart()
    }

    private fun endSingleFingerDrag() {
        handler.removeCallbacks(dragTimer)
        if (isDragging) onDragEnd()
        isDragging = false
        tapDragCandidate = false
        singleTapCandidate = false
        anchoredDrag = false
        dragPointerId = -1
        pendingMoveX = 0f
        pendingMoveY = 0f
        // After the holding finger lifts, remaining contacts cannot scroll or click.
        sequenceEnded = true
        canceledSequence = true
    }

    private fun handleDragMove(event: MotionEvent) {
        if (event.findPointerIndex(anchorPointerId) < 0 || event.pointerCount > 2) {
            endSingleFingerDrag()
            return
        }
        // Once a second finger takes over, the anchor only holds the button. The
        // moving finger may lift and return at a new position without ending the drag.
        if (anchoredDrag && dragPointerId == -1) return
        val index = event.findPointerIndex(dragPointerId)
        if (index < 0) {
            endSingleFingerDrag()
            return
        }
        val x = event.getX(index)
        val y = event.getY(index)
        val dx = x - lastX
        val dy = y - lastY
        if (dx == 0f && dy == 0f) return
        emitPointerDelta(dx, dy, event.eventTime - lastPointerSampleTime)
        lastX = x
        lastY = y
        lastPointerSampleTime = event.eventTime
    }

    private fun emitPointerDelta(deltaX: Float, deltaY: Float, elapsed: Long) {
        val speed = distance(deltaX, deltaY) / (density * elapsed.coerceAtLeast(1L))
        val fineGain = movementSensitivity / DEFAULT_MOVEMENT_SENSITIVITY
        val speedRange = FULL_SPEED_DP_PER_MS - FINE_SPEED_DP_PER_MS
        val fastFraction = ((speed - FINE_SPEED_DP_PER_MS) / speedRange).coerceIn(0f, 1f)
        val gain = fineGain + (movementSensitivity - fineGain) * fastFraction
        pendingMoveX += deltaX * gain
        pendingMoveY += deltaY * gain
        val sendX = pendingMoveX.roundToInt()
        val sendY = pendingMoveY.roundToInt()
        if (sendX != 0 || sendY != 0) {
            pendingMoveX -= sendX
            pendingMoveY -= sendY
            onMove(sendX, sendY)
        }
    }

    private fun handleTwoFingerMove(event: MotionEvent) {
        if (initialPointerCount != 2 || event.pointerCount < 2 || twoFingerEnded) return

        val deltaX = calculateAverageX(event) - twoFingerStartX
        val deltaY = calculateAverageY(event) - twoFingerStartY
        val firstDeltaX = event.getX(0) - firstFingerStartX
        val secondDeltaX = event.getX(1) - secondFingerStartX
        val currentDistance = calculateDistance(event)
        val distanceDelta = currentDistance - initialDistance
        if (abs(deltaX) > twoFingerSlop || abs(deltaY) > twoFingerSlop || abs(distanceDelta) > 20f) {
            twoFingerMoved = true
        }

        // Lock intent for this contact pair. Scrolling or pinching must never
        // turn into page navigation when the fingers drift sideways later.
        if (twoFingerGesture == TwoFingerGesture.PENDING) {
            twoFingerGesture = when {
                options.pinchEnabled && abs(distanceDelta) >= maxOf(pinchStartDistance, initialDistance * .2f) &&
                    abs(distanceDelta) > maxOf(abs(deltaX), abs(deltaY)) &&
                    bothFingersPinching(event, pinchStartFingerTravel) ->
                    TwoFingerGesture.PINCH
                options.rotation && abs(angleDelta(angle(event), initialAngle)) >= 18f &&
                    abs(distanceDelta) < maxOf(20f * density, initialDistance * .15f) &&
                    minOf(distance(event.getX(0) - pinchFirstX, event.getY(0) - pinchFirstY),
                        distance(event.getX(1) - pinchSecondX, event.getY(1) - pinchSecondY)) > 8f * density ->
                    TwoFingerGesture.ROTATE
                abs(deltaX) > twoFingerSlop && abs(deltaX) > abs(deltaY) * horizontalDominance &&
                    firstDeltaX * deltaX > 0f && secondDeltaX * deltaX > 0f &&
                    minOf(abs(firstDeltaX), abs(secondDeltaX)) > twoFingerSlop / 2f ->
                    if (pairStartsAtRightEdge && deltaX < 0f) TwoFingerGesture.EDGE
                    else TwoFingerGesture.HORIZONTAL
                abs(deltaY) > twoFingerSlop -> TwoFingerGesture.SCROLL
                else -> TwoFingerGesture.PENDING
            }
        }
        if (twoFingerGesture != TwoFingerGesture.PENDING) twoFingerMoved = true
        if (twoFingerMoved && secondPairTap) {
            secondPairTap = false
            lastPairTapTime = -1000L
        }

        when (twoFingerGesture) {
            TwoFingerGesture.PINCH -> if (initialDistance > 0f) {
                val scale = currentDistance / initialDistance
                // Browser zoom uses discrete shortcuts. Require a meaningful
                // relative change so finger jitter cannot spam zoom commands.
                if ((scale >= 1.2f || scale <= 1f / 1.2f) &&
                    bothFingersPinching(event, pinchStepFingerTravel)) {
                    onPinchZoom(scale)
                    rememberPinchPositions(event)
                }
            }
            TwoFingerGesture.SCROLL -> {
                val currentY = calculateAverageY(event)
                horizontalScroll = false
                updateScroll(currentY - lastScrollY)
                lastScrollY = currentY
            }
            TwoFingerGesture.HORIZONTAL -> if (options.horizontalScrolling) {
                horizontalScroll = true
                val currentX = calculateAverageX(event)
                updateScroll(currentX - lastScrollX)
                lastScrollX = currentX
            }
            TwoFingerGesture.ROTATE -> {
                val current = angle(event)
                val delta = angleDelta(current, rotationAngle)
                if (abs(delta) >= 18f) {
                    onGesture(if (delta > 0f) GestureSlot.ROTATE_RIGHT else GestureSlot.ROTATE_LEFT)
                    rotationAngle = current
                }
            }
            else -> Unit // Horizontal navigation is committed on release.
        }
    }

    private fun updateScroll(pixels: Float) {
        val now = SystemClock.uptimeMillis()
        val amount = -pixels * scrollSensitivity / (10f * density)
        if (abs(pixels) > .01f) {
            isScrolling = true
            val elapsed = (now - lastScrollTime).coerceIn(8L, 80L)
            val velocity = amount / elapsed
            scrollVelocity = if (velocity * scrollVelocity < 0f) velocity
                else scrollVelocity * .35f + velocity * .65f
            lastScrollMotionTime = now
            emitScroll(amount)
        }
        lastScrollTime = now
    }

    private fun emitScroll(amount: Float) {
        scrollRemainder += amount
        val ticks = scrollRemainder.toInt().coerceIn(-32, 32)
        if (ticks != 0) {
            scrollRemainder -= ticks
            val output = if (options.naturalScroll) ticks else -ticks
            if (horizontalScroll) onHorizontalScroll(output) else onScroll(output)
        }
    }

    private fun distance(x: Float, y: Float) = sqrt(x * x + y * y)
    private fun angle(event: MotionEvent) =
        (atan2(event.getY(1) - event.getY(0), event.getX(1) - event.getX(0)) * 180f / Math.PI).toFloat()
    private fun angleDelta(now: Float, start: Float) = ((now - start + 540f) % 360f) - 180f
    private fun radius(event: MotionEvent): Float {
        val x = calculateAverageX(event)
        val y = calculateAverageY(event)
        return (0 until event.pointerCount).sumOf {
            distance(event.getX(it) - x, event.getY(it) - y).toDouble()
        }.toFloat() / event.pointerCount
    }

    private fun rememberPinchPositions(event: MotionEvent) {
        initialDistance = calculateDistance(event)
        pinchFirstX = event.getX(0)
        pinchFirstY = event.getY(0)
        pinchSecondX = event.getX(1)
        pinchSecondY = event.getY(1)
    }

    private fun bothFingersPinching(event: MotionEvent, minimumTravel: Float): Boolean {
        if (initialDistance <= 0f) return false
        if (!options.conservativePinch) return true
        // Project each contact's movement onto the line between the fingers.
        // A stationary or slightly jittering palm plus one moving finger must
        // not qualify, even if their separation changes by a large amount.
        val axisX = (pinchSecondX - pinchFirstX) / initialDistance
        val axisY = (pinchSecondY - pinchFirstY) / initialDistance
        val first = (event.getX(0) - pinchFirstX) * axisX + (event.getY(0) - pinchFirstY) * axisY
        val second = (event.getX(1) - pinchSecondX) * axisX + (event.getY(1) - pinchSecondY) * axisY
        val increasing = calculateDistance(event) > initialDistance
        val opposite = if (increasing) first <= -minimumTravel && second >= minimumTravel
                       else first >= minimumTravel && second <= -minimumTravel
        return opposite && minOf(abs(first), abs(second)) >= maxOf(abs(first), abs(second)) * .3f
    }

    private fun finishTwoFingerGesture(event: MotionEvent) {
        if (initialPointerCount != 2 || twoFingerEnded || event.pointerCount != 2) return
        handleTwoFingerMove(event)
        twoFingerEnded = true
        pairTapX = calculateAverageX(event)
        pairTapY = calculateAverageY(event)
        if (twoFingerGesture == TwoFingerGesture.EDGE) {
            if (twoFingerStartX - pairTapX >= navigationThreshold &&
                firstFingerStartX - event.getX(0) >= navigationThreshold / 2f &&
                secondFingerStartX - event.getX(1) >= navigationThreshold / 2f &&
                abs(pairTapY - twoFingerStartY) < abs(pairTapX - twoFingerStartX) / horizontalDominance)
                onGesture(GestureSlot.RIGHT_EDGE)
            return
        }
        if (options.horizontalScrolling) return
        if (!twoFingerNavigationEnabled || twoFingerGesture != TwoFingerGesture.HORIZONTAL) return
        val deltaX = calculateAverageX(event) - twoFingerStartX
        val deltaY = calculateAverageY(event) - twoFingerStartY
        val firstDelta = event.getX(0) - firstFingerStartX
        val secondDelta = event.getX(1) - secondFingerStartX
        // Both fingers must translate together; an anchored finger or a pinch
        // is not a swipe. Reversing before release can cancel the navigation.
        if (abs(deltaX) < navigationThreshold || abs(deltaX) <= abs(deltaY) * horizontalDominance ||
            firstDelta * deltaX <= 0f || secondDelta * deltaX <= 0f ||
            minOf(abs(firstDelta), abs(secondDelta)) < navigationThreshold / 2f ||
            abs(calculateDistance(event) - initialDistance) > maxOf(20f, abs(deltaX) / 2f)) return
        if (deltaX > 0) onTwoFingerSwipeRight() else onTwoFingerSwipeLeft()
    }

    private fun handleThreeFingerMove(event: MotionEvent) {
        if (initialPointerCount != 3 || event.pointerCount < 3) return
        if (!options.threeFingerEnabled) return

        val currentX = calculateAverageX(event)
        val currentY = calculateAverageY(event)
        val deltaX = currentX - gestureStartX
        val deltaY = currentY - gestureStartY
        if (distance(deltaX, deltaY) > 6f * density) multiMoved = true
        if (options.threeFingerDrag) {
            if (!isDragging && multiMoved) {
                isDragging = true
                threeDrag = true
                onDragStart()
            }
            if (isDragging) {
                pendingMoveX += (currentX - lastX) * movementSensitivity
                pendingMoveY += (currentY - lastY) * movementSensitivity
                val x = pendingMoveX.roundToInt()
                val y = pendingMoveY.roundToInt()
                if (x != 0 || y != 0) { pendingMoveX -= x; pendingMoveY -= y; onMove(x, y) }
                lastX = currentX
                lastY = currentY
            }
            return
        }

        if (!isGesturing && (abs(deltaX) > gestureThreshold || abs(deltaY) > gestureThreshold)) {
            isGesturing = true

            // Determine if gesture is more horizontal or vertical
            if (abs(deltaX) > abs(deltaY)) {
                // Horizontal gesture - switch between desktops
                if (deltaX > 0) {
                    // Swipe right - Next desktop
                    onThreeFingerSwipeRight()
                } else {
                    // Swipe left - Previous desktop
                    onThreeFingerSwipeLeft()
                }
            } else {
                // Vertical gesture - Mission Control / Show Desktop
                if (deltaY > 0) {
                    // Swipe down - Show all windows (Mission Control)
                    onThreeFingerSwipeDown()
                } else {
                    // Swipe up - Show desktop
                    onThreeFingerSwipeUp()
                }
            }
        }
    }

    private fun handleFourFingerMove(event: MotionEvent) {
        if (initialPointerCount != 4 || event.pointerCount < 4) return
        if (!options.fourFingerEnabled) return

        val currentX = calculateAverageX(event)
        val deltaX = currentX - gestureStartX
        val currentY = calculateAverageY(event)
        val deltaY = currentY - gestureStartY
        val radialDelta = radius(event) - multiStartRadius
        if (distance(deltaX, deltaY) > 6f * density || abs(radialDelta) > 6f * density) multiMoved = true
        if (!isGesturing && multiStartRadius > 0f &&
            abs(radialDelta) > maxOf(24f * density, multiStartRadius * .25f) &&
            abs(radialDelta) > distance(deltaX, deltaY) &&
            multiStartPoints.indices.all { i ->
                val start = multiStartPoints[i]
                val dx = start.first - gestureStartX
                val dy = start.second - gestureStartY
                val r = distance(dx, dy).coerceAtLeast(1f)
                val travel = ((event.getX(i) - start.first) * dx + (event.getY(i) - start.second) * dy) / r
                travel * radialDelta > 0f && abs(travel) > 8f * density
            }) {
            isGesturing = true
            onGesture(if (radialDelta > 0f) GestureSlot.FOUR_SPREAD else GestureSlot.FOUR_PINCH)
            return
        }

        if (!isGesturing && maxOf(abs(deltaX), abs(deltaY)) > gestureThreshold) {
            isGesturing = true
            if (abs(deltaY) > abs(deltaX)) {
                onGesture(if (deltaY > 0) GestureSlot.FOUR_DOWN else GestureSlot.FOUR_UP)
            } else if (deltaX > 0) {
                // Swipe right - Forward
                onFourFingerSwipeRight()
            } else {
                // Swipe left - Back
                onFourFingerSwipeLeft()
            }
        }
    }

    private fun handleActionUp(event: MotionEvent) {
        if (isDragging && !threeDrag) {
            handleDragMove(event)
            if (isDragging) {
                if (event.actionMasked == MotionEvent.ACTION_UP ||
                    event.getPointerId(event.actionIndex) == anchorPointerId) {
                    endSingleFingerDrag()
                } else if (event.getPointerId(event.actionIndex) == dragPointerId) {
                    dragPointerId = -1
                    pendingMoveX = 0f
                    pendingMoveY = 0f
                }
            }
            if (event.actionMasked == MotionEvent.ACTION_UP) initialPointerCount = 0
            return
        }
        val touchDuration = SystemClock.uptimeMillis() - touchStartTime
        val isQuickTap = touchDuration < tapTimeThreshold

        when (event.actionMasked) {
            MotionEvent.ACTION_UP -> {
                if (!canceledSequence) handleSingleFingerMove(event)

                // If we were dragging, end the drag first
                if (isDragging) {
                    onDragEnd()
                    isDragging = false
                }

                // Then handle clicks if applicable
                if (canceledSequence) {
                    // Extra or returning contacts cannot downgrade to a tap or another action.
                } else if (initialPointerCount == 1 && singleTapCandidate && options.tapEnabled) {
                    // Single tap - left click
                    onLeftClick()
                    if (isQuickTap) {
                        lastTapTime = SystemClock.uptimeMillis()
                        lastTapX = event.x
                        lastTapY = event.y
                    }
                } else if (initialPointerCount == 2 && !twoFingerMoved && !isScrolling && isQuickTap) {
                    if (secondPairTap && options.doubleTap) {
                        lastPairTapTime = -1000L
                        onGesture(GestureSlot.TWO_DOUBLE_TAP)
                    } else if (options.doubleTap) {
                        lastPairTapTime = SystemClock.uptimeMillis()
                        lastPairTapX = pairTapX
                        lastPairTapY = pairTapY
                        handler.postDelayed(rightTapTimer, 280)
                    } else if (options.rightTapEnabled) onRightClick()
                } else if (initialPointerCount == 3 && !isGesturing && !multiMoved &&
                    isQuickTap && options.threeFingerEnabled) {
                    // Three-finger tap - middle click (optional)
                    onMiddleClick()
                }
                // Normal release keeps a pending double tap and bounded scroll momentum.
                val coast = !canceledSequence && initialPointerCount == 2 && options.inertia && isScrolling &&
                    SystemClock.uptimeMillis() - lastScrollMotionTime < 80L && abs(scrollVelocity) > .015f
                handler.removeCallbacks(dragTimer)
                initialPointerCount = 0
                isDragging = false
                tapDragCandidate = false
                anchorPointerId = -1
                dragPointerId = -1
                anchoredDrag = false
                if (coast) {
                    momentumTime = SystemClock.uptimeMillis()
                    momentumStart = momentumTime
                    handler.postDelayed(momentum, 16)
                }
            }
            MotionEvent.ACTION_POINTER_UP -> {
                finishTwoFingerGesture(event)
                threeFingerLiftTime = if (!sequenceEnded && !canceledSequence && !isGesturing &&
                    initialPointerCount == 3 && event.pointerCount == 3 && !options.threeFingerDrag)
                    event.eventTime else -1L
                sequenceEnded = true
                if (threeDrag && isDragging) { onDragEnd(); isDragging = false }
                // One finger lifted, but others remain
                if (event.pointerCount == 2) {
                    val remainingIndex = if (event.actionIndex == 0) 1 else 0
                    lastX = event.getX(remainingIndex)
                    lastY = event.getY(remainingIndex)
                }
            }
        }
    }

    private fun calculateAverageX(event: MotionEvent): Float {
        var sum = 0f
        for (i in 0 until event.pointerCount) {
            sum += event.getX(i)
        }
        return sum / event.pointerCount
    }

    private fun calculateAverageY(event: MotionEvent): Float {
        var sum = 0f
        for (i in 0 until event.pointerCount) {
            sum += event.getY(i)
        }
        return sum / event.pointerCount
    }

    private fun calculateDistance(event: MotionEvent): Float {
        if (event.pointerCount < 2) return 0f
        val dx = event.getX(0) - event.getX(1)
        val dy = event.getY(0) - event.getY(1)
        return sqrt(dx * dx + dy * dy)
    }

    fun reset() {
        // Cancel any pending drag timer
        handler.removeCallbacks(dragTimer)
        handler.removeCallbacks(momentum)
        onStopScrolling()
        handler.removeCallbacks(rightTapTimer)
        lastPairTapTime = -1000L
        lastTapTime = -1000L
        tapDragCandidate = false
        anchorPointerId = -1
        dragPointerId = -1
        anchoredDrag = false
        secondPairTap = false
        scrollVelocity = 0f
        scrollRemainder = 0f
        sequenceEnded = false
        canceledSequence = false
        multiMoved = false
        threeDrag = false
        threeFingerIds = emptySet()
        threeFingerLiftTime = -1L
        if (isDragging) onDragEnd()

        trackingPointer = false
        singleTapCandidate = false
        isScrolling = false
        isGesturing = false
        isDragging = false
        initialPointerCount = 0
        pendingMoveX = 0f
        pendingMoveY = 0f
        twoFingerGesture = TwoFingerGesture.PENDING
        twoFingerMoved = false
        twoFingerEnded = false
    }

    fun setMovementSensitivity(sensitivity: Float) {
        movementSensitivity = sensitivity.coerceIn(0.5f, 5.0f)
    }

    fun setScrollSensitivity(sensitivity: Float) {
        scrollSensitivity = sensitivity.coerceIn(0.5f, 3.0f)
    }

    fun triggerMissionControl() {
        onThreeFingerSwipeUp()
    }

    fun triggerShowDesktop() {
        onGesture(GestureSlot.FOUR_SPREAD)
    }

    companion object {
        const val DEFAULT_MOVEMENT_SENSITIVITY = 2.5f
        private const val POINTER_START_PX = 6f
        private const val SUSTAINED_MOTION_MS = 64L
        private const val MAX_MOTION_INTERVAL_MS = 24L
        private const val FINE_SPEED_DP_PER_MS = .1f
        private const val FULL_SPEED_DP_PER_MS = .4f
    }
}
