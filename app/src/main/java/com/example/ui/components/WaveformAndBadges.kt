package com.example.ui.components

import android.util.Base64
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.CloudQueue
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material.icons.rounded.VideoCall
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.audio.LiveRecordingState
import com.example.data.CallAppSource
import com.example.data.CaptionStatus
import com.example.data.RecordingRepository
import com.example.data.SyncStatus
import com.example.ui.theme.ImoBlue
import com.example.ui.theme.LivePulseRed
import com.example.ui.theme.WarmAmber
import com.example.ui.theme.WhatsAppGreen
import kotlin.math.PI
import kotlin.math.sin
import kotlin.math.sqrt

@Composable
fun AudioWaveformCanvas(
    bars: List<Float>,
    isActive: Boolean,
    modifier: Modifier = Modifier
) {
    val primaryColor = MaterialTheme.colorScheme.primary
    val secondaryColor = MaterialTheme.colorScheme.secondary
    val mutedColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)

    val animatedBars = bars.map { level ->
        val animated by animateFloatAsState(
            targetValue = if (isActive) level.coerceIn(0.08f, 1f) else 0.1f,
            animationSpec = spring(stiffness = 500f),
            label = "wave_bar"
        )
        animated
    }

    Canvas(modifier = modifier) {
        val count = animatedBars.size.coerceAtLeast(1)
        val totalWidth = size.width
        val slotWidth = totalWidth / count
        val barWidth = (slotWidth * 0.56f).coerceAtLeast(3f)
        val centerY = size.height / 2f

        val activeBrush = Brush.verticalGradient(
            colors = listOf(primaryColor, secondaryColor)
        )

        animatedBars.forEachIndexed { index, amp ->
            val barHeight = (size.height * 0.86f * amp).coerceAtLeast(8f)
            val x = index * slotWidth + (slotWidth - barWidth) / 2f
            val y = centerY - barHeight / 2f
            if (isActive) {
                drawRoundRect(
                    brush = activeBrush,
                    topLeft = Offset(x, y),
                    size = Size(barWidth, barHeight),
                    cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f)
                )
            } else {
                drawRoundRect(
                    color = mutedColor,
                    topLeft = Offset(x, y),
                    size = Size(barWidth, barHeight),
                    cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f)
                )
            }
        }
    }
}

@Composable
fun LiveMonitorWaveformCanvas(
    pcmBase64: String,
    isActive: Boolean,
    source: CallAppSource,
    modifier: Modifier = Modifier
) {
    val barCount = 32
    val envelopeBars = remember(pcmBase64) {
        extractNormalizedPcmBars(pcmBase64, barCount)
    }

    val infiniteTransition = rememberInfiniteTransition(label = "live_monitor_waveform")
    val phase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = (2f * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1150, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "wave_phase"
    )
    val glowPulse by infiniteTransition.animateFloat(
        initialValue = 0.72f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 700, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "wave_glow"
    )

    val sourceAccent = when (source) {
        CallAppSource.WHATSAPP -> WhatsAppGreen
        CallAppSource.IMO -> ImoBlue
        else -> MaterialTheme.colorScheme.primary
    }
    val baselineColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)

    Canvas(modifier = modifier) {
        val totalWidth = size.width
        val totalHeight = size.height
        val centerY = totalHeight / 2f

        drawLine(
            color = baselineColor,
            start = Offset(0f, centerY),
            end = Offset(totalWidth, centerY),
            strokeWidth = 1.5f
        )

        val slotWidth = totalWidth / barCount
        val barWidth = (slotWidth * 0.56f).coerceAtLeast(3f)
        val brush = Brush.verticalGradient(
            colors = listOf(
                LivePulseRed.copy(alpha = glowPulse),
                sourceAccent,
                LivePulseRed.copy(alpha = glowPulse)
            )
        )

        for (index in 0 until barCount) {
            val baseEnv = envelopeBars[index]
            val animatedFactor = if (isActive) {
                val wave = 0.5f + 0.5f * sin(phase + index * 0.45f)
                (baseEnv * (0.48f + 0.52f * wave)).coerceIn(0.14f, 1f)
            } else {
                0.12f
            }
            val barHeight = (totalHeight * 0.88f * animatedFactor).coerceAtLeast(6f)
            val x = index * slotWidth + (slotWidth - barWidth) / 2f
            val y = centerY - barHeight / 2f

            drawRoundRect(
                brush = brush,
                topLeft = Offset(x, y),
                size = Size(barWidth, barHeight),
                cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f)
            )
        }
    }
}

private fun extractNormalizedPcmBars(pcmBase64: String, barCount: Int): List<Float> {
    if (pcmBase64.isBlank()) {
        return List(barCount) { idx ->
            0.28f + 0.34f * (0.5f + 0.5f * sin(idx * 0.65f))
        }
    }
    val bytes = runCatching { Base64.decode(pcmBase64, Base64.DEFAULT) }.getOrNull()
        ?: return List(barCount) { 0.35f }
    val sampleCount = bytes.size / 2
    if (sampleCount < barCount) {
        return List(barCount) { idx ->
            0.28f + 0.34f * (0.5f + 0.5f * sin(idx * 0.65f))
        }
    }

    val samplesPerBucket = (sampleCount / barCount).coerceAtLeast(1)
    val bars = MutableList(barCount) { 0.2f }
    for (bucket in 0 until barCount) {
        val startSample = bucket * samplesPerBucket
        val endSample = minOf(sampleCount, startSample + samplesPerBucket)
        var sumSquares = 0.0
        var count = 0
        for (s in startSample until endSample) {
            val byteIdx = s * 2
            val sample = ((bytes[byteIdx + 1].toInt() shl 8) or (bytes[byteIdx].toInt() and 0xFF)).toShort()
            val norm = sample / 32768.0
            sumSquares += norm * norm
            count++
        }
        val rms = if (count > 0) sqrt(sumSquares / count).toFloat() else 0f
        bars[bucket] = (0.22f + (rms * 4.5f)).coerceIn(0.22f, 1f)
    }
    return bars
}

@Composable
fun AppSourceBadge(
    source: CallAppSource,
    modifier: Modifier = Modifier
) {
    val (accent, icon) = when (source) {
        CallAppSource.WHATSAPP -> WhatsAppGreen to Icons.Rounded.Call
        CallAppSource.IMO -> ImoBlue to Icons.Rounded.VideoCall
        CallAppSource.VOICE_NOTE -> WarmAmber to Icons.Rounded.Headphones
        CallAppSource.OTHER -> MaterialTheme.colorScheme.primary to Icons.Rounded.GraphicEq
    }

    Surface(
        modifier = modifier,
        color = accent.copy(alpha = 0.16f),
        shape = RoundedCornerShape(999.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(14.dp)
            )
            Text(
                text = source.displayLabel,
                style = MaterialTheme.typography.labelSmall,
                color = accent,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

@Composable
fun CaptionStatusPill(
    status: CaptionStatus,
    modifier: Modifier = Modifier
) {
    val (label, color) = when (status) {
        CaptionStatus.RECORDING -> "Recording" to LivePulseRed
        CaptionStatus.PROCESSING -> "Captioning…" to WarmAmber
        CaptionStatus.COMPLETED -> "Captioned" to MaterialTheme.colorScheme.primary
        CaptionStatus.FAILED -> "Retry Needed" to MaterialTheme.colorScheme.error
    }

    Surface(
        modifier = modifier,
        color = color.copy(alpha = 0.15f),
        shape = RoundedCornerShape(999.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = color,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
        )
    }
}

@Composable
fun SyncStatusPill(
    status: SyncStatus,
    modifier: Modifier = Modifier
) {
    val (label, icon, color) = when (status) {
        SyncStatus.PENDING_UPLOAD -> Triple("Offline Queue", Icons.Rounded.CloudQueue, WarmAmber)
        SyncStatus.UPLOADING -> Triple("Sending…", Icons.Rounded.CloudSync, MaterialTheme.colorScheme.secondary)
        SyncStatus.SYNCED -> Triple("Synced", Icons.Rounded.CloudDone, MaterialTheme.colorScheme.primary)
        SyncStatus.FAILED -> Triple("Retry Sync", Icons.Rounded.CloudOff, MaterialTheme.colorScheme.error)
    }

    Surface(
        modifier = modifier,
        color = color.copy(alpha = 0.14f),
        shape = RoundedCornerShape(999.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = color,
                modifier = Modifier.size(13.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = color,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

@Composable
fun PipLiveCaptionOverlay(
    liveState: LiveRecordingState,
    modifier: Modifier = Modifier
) {
    val infiniteTransition = rememberInfiniteTransition(label = "pip_pulse")
    val pulseAlpha by infiniteTransition.animateFloat(
        initialValue = 0.35f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(700, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pip_dot"
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        MaterialTheme.colorScheme.background,
                        MaterialTheme.colorScheme.surface
                    )
                )
            )
            .border(
                width = 1.dp,
                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.35f),
                shape = RoundedCornerShape(16.dp)
            )
            .padding(12.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(
                                if (liveState.isRecording) LivePulseRed.copy(alpha = pulseAlpha)
                                else MaterialTheme.colorScheme.primary
                            )
                    )
                    Text(
                        text = "${liveState.activeSource.displayLabel} Live",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                Text(
                    text = RecordingRepository.formatMs(liveState.elapsedMs),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            AudioWaveformCanvas(
                bars = liveState.waveformBars,
                isActive = liveState.isRecording,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(28.dp)
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f))
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Rounded.Subtitles,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(8.dp))
                val latestCaption = liveState.liveCaptions.lastOrNull()?.text
                    ?: if (liveState.isProcessingFinalCaptions) "সম্পূর্ণ ক্যাপশন তৈরি হচ্ছে…"
                    else "কথা বলুন, ক্যাপশন এখানে দেখা যাবে…"
                Text(
                    text = latestCaption,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
