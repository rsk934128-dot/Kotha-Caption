package com.example.audio

import com.example.data.CallAppSource
import com.example.data.CaptureMode
import com.example.data.LiveCaptionLine
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class LiveRecordingState(
    val isRecording: Boolean = false,
    val isProcessingFinalCaptions: Boolean = false,
    val activeSource: CallAppSource = CallAppSource.WHATSAPP,
    val activeMode: CaptureMode = CaptureMode.MIC_SPEAKER,
    val elapsedMs: Long = 0L,
    val waveformBars: List<Float> = List(36) { 0.08f },
    val liveCaptions: List<LiveCaptionLine> = emptyList(),
    val isChunkAnalyzing: Boolean = false,
    val lastCompletedRecordingId: Long? = null,
    val errorMessage: String? = null
)

object CallRecordingBus {
    private val _state = MutableStateFlow(LiveRecordingState())
    val state: StateFlow<LiveRecordingState> = _state.asStateFlow()

    fun update(transform: (LiveRecordingState) -> LiveRecordingState) {
        _state.update(transform)
    }

    fun pushWaveformSample(level: Float) {
        _state.update { current ->
            val updated = (current.waveformBars.drop(1) + level.coerceIn(0.06f, 1f))
            current.copy(waveformBars = updated)
        }
    }

    fun appendLiveCaption(line: LiveCaptionLine) {
        _state.update { current ->
            current.copy(liveCaptions = (current.liveCaptions + line).takeLast(30))
        }
    }

    fun clearCompletedNotification() {
        _state.update { it.copy(lastCompletedRecordingId = null, errorMessage = null) }
    }
}
