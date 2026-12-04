package com.dps.droidpadmacos.touchpad

import org.junit.Test

class MouseButtonStateTest {
    @Test
    fun `tap release cannot interrupt a drag started within 50ms`() {
        val reports = mutableListOf<Byte>()
        val state = MouseButtonState { reports += it }
        val click = state.beginClick(1)!!
        state.press(1)
        state.finishClick(click)
        check(state.current() == 1.toByte())
        check(reports.map { it.toInt() } == listOf(1, 0, 1))
        state.release()
        check(reports.last() == 0.toByte())
    }

    @Test
    fun `overlapping taps remain distinct and only latest release applies`() {
        val reports = mutableListOf<Byte>()
        val state = MouseButtonState { reports += it }
        val first = state.beginClick(1)!!
        val second = state.beginClick(1)!!
        state.finishClick(first)
        check(state.current() == 1.toByte())
        state.finishClick(second)
        check(reports.map { it.toInt() } == listOf(1, 0, 1, 0))
    }

    @Test
    fun `cancellation invalidates releases before a later click`() {
        val reports = mutableListOf<Byte>()
        val state = MouseButtonState { reports += it }
        val old = state.beginClick(2)!!
        state.release()
        val current = state.beginClick(4)!!
        state.finishClick(old)
        check(state.current() == 4.toByte())
        state.finishClick(current)
        state.finishClick(current)
        check(reports.map { it.toInt() } == listOf(2, 0, 4, 0))
    }

    @Test
    fun `queued right or middle clicks do not interrupt a held left button`() {
        val reports = mutableListOf<Byte>()
        val state = MouseButtonState { reports += it }
        state.press(1)
        check(state.beginClick(2) == null && state.beginClick(4) == null)
        check(state.current() == 1.toByte() && reports.size == 1)
        state.release()
        val click = state.beginClick(2)!!
        state.finishClick(click)
        check(reports.map { it.toInt() } == listOf(1, 0, 2, 0))
    }
}
