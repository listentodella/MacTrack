package com.dps.droidpadmacos.system

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class GuardSetupPhase { IDLE, SEARCHING, CODE, PAIRING, PAIRED, STARTING, READY, FAILED }

object GuardSetupState {
    private val mutablePhase = MutableStateFlow(GuardSetupPhase.IDLE)
    val phase = mutablePhase.asStateFlow()
    internal fun update(phase: GuardSetupPhase) { mutablePhase.value = phase }
}
