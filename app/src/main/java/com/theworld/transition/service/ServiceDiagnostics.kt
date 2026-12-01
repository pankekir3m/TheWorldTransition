package com.theworld.transition.service

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class DiagnosticsState(
    val serviceRunning: Boolean = false,
    val lastEvent: String = "Henüz kilit olayı yakalanmadı",
    val lastError: String? = null
)

object ServiceDiagnostics {
    private val _state = MutableStateFlow(DiagnosticsState())
    val state: StateFlow<DiagnosticsState> = _state.asStateFlow()

    private val timeFmt = SimpleDateFormat("HH:mm:ss", Locale.getDefault())

    fun setRunning(running: Boolean) {
        _state.value = _state.value.copy(serviceRunning = running)
    }

    fun recordEvent(message: String) {
        val stamp = timeFmt.format(Date())
        _state.value = _state.value.copy(
            lastEvent = "$stamp — $message",
            lastError = null
        )
    }

    fun recordError(error: String) {
        val stamp = timeFmt.format(Date())
        _state.value = _state.value.copy(lastError = "$stamp — $error")
    }
}
