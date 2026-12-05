package com.example.agent

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow

enum class AssistantPhase { HIDDEN, LISTENING, THINKING, SPEAKING, DONE }

data class AssistantState(
    val phase: AssistantPhase = AssistantPhase.HIDDEN,
    val heard: String = "",
    val reply: String = "",
    val status: String = "",
    val actions: List<String> = emptyList(),
    val micLevel: Float = 0f
)

sealed interface OverlayEvent {
    data object ListenAgain : OverlayEvent
    data object Dismiss : OverlayEvent
    data class Typed(val text: String) : OverlayEvent
}

/** Shared state between the wake-word service and the floating overlay UI. */
object AssistantBus {
    private val _state = MutableStateFlow(AssistantState())
    val state: StateFlow<AssistantState> = _state.asStateFlow()

    private val _events = MutableSharedFlow<OverlayEvent>(extraBufferCapacity = 8)
    val events: SharedFlow<OverlayEvent> = _events.asSharedFlow()

    private val _wakeActive = MutableStateFlow(false)
    val wakeActive: StateFlow<Boolean> = _wakeActive.asStateFlow()

    fun update(transform: (AssistantState) -> AssistantState) { _state.value = transform(_state.value) }
    fun set(state: AssistantState) { _state.value = state }
    fun send(event: OverlayEvent) { _events.tryEmit(event) }
    fun setWakeActive(active: Boolean) { _wakeActive.value = active }
}
