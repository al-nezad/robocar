package com.example.falldetector.monitor

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

enum class AlertStatus { NOT_CONFIGURED, PREPARING, SENDING, RETRYING, SENT, FAILED, TEST_NOT_SENT }

/** Monitoring state shared between [FallMonitorService] (writer) and the UI (reader). */
data class MonitorState(
    val monitoring: Boolean = false,
    val sensorError: String? = null,
    val fallDetected: Boolean = false,
    /** Id of the event being delivered for the current fall, once it has been handed to the reporter. */
    val fallEventId: String? = null,
    /** Status before WorkManager takes over (preparing / not configured). */
    val alertStatus: AlertStatus? = null,
    /** Wall-clock deadline of an "Are you OK?" prompt for an ambiguous event; null when none. */
    val confirmationDeadlineMs: Long? = null,
)

class FallStateHolder {

    private val _state = MutableStateFlow(MonitorState())
    val state: StateFlow<MonitorState> = _state.asStateFlow()

    fun update(transform: (MonitorState) -> MonitorState) = _state.update(transform)
}
