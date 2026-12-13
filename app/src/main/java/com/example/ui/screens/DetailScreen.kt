package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.media.MediaPlayer
import android.media.PlaybackParams
import android.os.Build
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.CaptionSegmentEntity
import com.example.data.CaptionStatus
import com.example.data.RecordingRepository
import com.example.data.RecordingWithCaptions
import com.example.data.SyncStatus
import com.example.ui.components.AppSourceBadge
import com.example.ui.components.CaptionStatusPill
import com.example.ui.components.SyncStatusPill
import com.example.ui.theme.WarmAmber
import kotlinx.coroutines.delay
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DetailScreen(
    item: RecordingWithCaptions?,
    isRecaptioning: Boolean,
    formatPlainText: (RecordingWithCaptions) -> String,
    formatSrt: (RecordingWithCaptions) -> String,
    onRecaption: (Long) -> Unit,
    onSyncRecording: (Long) -> Unit,
    onBack: () -> Unit,
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current

    var isPlaying by remember { mutableStateOf(false) }
    var currentPosMs by remember { mutableLongStateOf(0L) }
    var totalDurationMs by remember { mutableLongStateOf(item?.recording?.durationMs ?: 0L) }
    var playbackSpeed by remember { mutableFloatStateOf(1.0f) }
    var mediaReady by remember { mutableStateOf(false) }

    val audioPath = item?.recording?.audioFilePath
    val mediaPlayer = remember(audioPath) {
        if (audioPath != null && File(audioPath).exists()) {
            MediaPlayer().apply {
                runCatching {
                    setDataSource(audioPath)
                    prepare()
                    totalDurationMs = duration.toLong().coerceAtLeast(1L)
                    mediaReady = true
                }.onFailure {
                    mediaReady = false
                }
                setOnCompletionListener {
                    isPlaying = false
                    currentPosMs = 0L
                    seekTo(0)
                }
            }
        } else {
            null
        }
    }

    DisposableEffect(mediaPlayer) {
        onDispose {
            runCatching {
                if (mediaPlayer?.isPlaying == true) mediaPlayer.stop()
                mediaPlayer?.release()
            }
        }
    }

    LaunchedEffect(isPlaying, mediaPlayer) {
        while (isPlaying && mediaPlayer != null) {
            runCatching {
                currentPosMs = mediaPlayer.currentPosition.toLong()
            }
            delay(250L)
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        contentWindowInsets = androidx.compose.foundation.layout.WindowInsets(0, 0, 0, 0),
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = item?.recording?.title ?: "Call Transcript",
                        maxLines = 1,
                        style = MaterialTheme.typography.titleMedium
                    )
                },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("detail_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.back_button_desc)
                        )
                    }
                },
                actions = {
                    if (item != null) {
                        IconButton(
                            onClick = {
                                val text = formatPlainText(item)
                                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                clipboard.setPrimaryClip(ClipData.newPlainText("Call Captions", text))
                                onShowMessage("সম্পূর্ণ ক্যাপশন কপি করা হয়েছে")
                            },
                            modifier = Modifier.testTag("copy_transcript_button")
                        ) {
                            Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy transcript")
                        }
                        IconButton(
                            onClick = { shareText(context, item.recording.title, formatPlainText(item)) },
                            modifier = Modifier.testTag("share_transcript_button")
                        ) {
                            Icon(Icons.Rounded.Share, contentDescription = stringResource(R.string.share_transcript))
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
        }
    ) { innerPadding ->
        if (item == null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator()
            }
            return@Scaffold
        }

        val rec = item.recording
        val segments = item.orderedSegments
        val activeSegmentId = remember(currentPosMs, segments) {
            segments.firstOrNull { currentPosMs in it.startMs..maxOf(it.endMs, it.startMs + 1200L) }?.id
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            LazyColumn(
                modifier = Modifier
                    .widthIn(max = 720.dp)
                    .fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Header metadata & Audio Player
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
                        shape = MaterialTheme.shapes.large
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    AppSourceBadge(source = rec.appSource)
                                    CaptionStatusPill(status = rec.captionStatus)
                                    SyncStatusPill(status = rec.syncStatus)
                                }
                                if (rec.languageDetected.isNotBlank()) {
                                    Text(
                                        text = rec.languageDetected,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                FilledIconButton(
                                    onClick = {
                                        if (mediaPlayer != null && mediaReady) {
                                            if (isPlaying) {
                                                mediaPlayer.pause()
                                                isPlaying = false
                                            } else {
                                                mediaPlayer.start()
                                                isPlaying = true
                                            }
                                        }
                                    },
                                    enabled = mediaReady,
                                    modifier = Modifier
                                        .size(48.dp)
                                        .testTag("play_pause_button")
                                ) {
                                    Icon(
                                        imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                        contentDescription = if (isPlaying) "Pause" else "Play"
                                    )
                                }

                                Column(modifier = Modifier.weight(1f)) {
                                    Slider(
                                        value = if (totalDurationMs > 0L) {
                                            (currentPosMs.toFloat() / totalDurationMs.toFloat()).coerceIn(0f, 1f)
                                        } else 0f,
                                        onValueChange = { fraction ->
                                            val newPos = (fraction * totalDurationMs).toLong()
                                            currentPosMs = newPos
                                            mediaPlayer?.seekTo(newPos.toInt())
                                        },
                                        enabled = mediaReady
                                    )
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = RecordingRepository.formatMs(currentPosMs),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Text(
                                            text = RecordingRepository.formatMs(totalDurationMs),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }

                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable(enabled = mediaReady) {
                                            val nextSpeed = when (playbackSpeed) {
                                                1.0f -> 1.25f
                                                1.25f -> 1.5f
                                                else -> 1.0f
                                            }
                                            playbackSpeed = nextSpeed
                                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && mediaPlayer != null) {
                                                runCatching {
                                                    val params = mediaPlayer.playbackParams ?: PlaybackParams()
                                                    params.speed = nextSpeed
                                                    mediaPlayer.playbackParams = params
                                                }
                                            }
                                        }
                                        .minimumInteractiveComponentSize()
                                        .testTag("speed_toggle_button")
                                ) {
                                    Text(
                                        text = "${playbackSpeed}x",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                                    )
                                }
                            }

                            // Action strip: Re-caption + Export SRT
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                FilledTonalButton(
                                    onClick = { onRecaption(rec.id) },
                                    enabled = !isRecaptioning && rec.captionStatus != CaptionStatus.PROCESSING,
                                    modifier = Modifier
                                        .weight(1f)
                                        .minimumInteractiveComponentSize()
                                        .testTag("recaption_button")
                                ) {
                                    if (isRecaptioning || rec.captionStatus == CaptionStatus.PROCESSING) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(16.dp),
                                            strokeWidth = 2.dp
                                        )
                                        Spacer(Modifier.width(6.dp))
                                        Text("প্রসেস হচ্ছে…")
                                    } else {
                                        Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("পুনরায় ক্যাপশন")
                                    }
                                }

                                OutlinedButton(
                                    onClick = {
                                        if (segments.isNotEmpty()) {
                                            shareText(context, "${rec.title}.srt", formatSrt(item))
                                        } else {
                                            onShowMessage("এক্সপোর্ট করার জন্য কোনো ক্যাপশন পাওয়া যায়নি।")
                                        }
                                    },
                                    enabled = segments.isNotEmpty(),
                                    modifier = Modifier
                                        .weight(1f)
                                        .minimumInteractiveComponentSize()
                                        .testTag("export_srt_button")
                                ) {
                                    Icon(Icons.Rounded.Subtitles, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("SRT এক্সপোর্ট")
                                }
                            }

                            if (rec.syncStatus != SyncStatus.SYNCED) {
                                Button(
                                    onClick = { onSyncRecording(rec.id) },
                                    enabled = rec.syncStatus != SyncStatus.UPLOADING,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .minimumInteractiveComponentSize()
                                        .testTag("detail_sync_website_button")
                                ) {
                                    Icon(Icons.Rounded.CloudUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        if (rec.syncStatus == SyncStatus.UPLOADING) "ওয়েবসাইটে পাঠানো হচ্ছে…"
                                        else "এখনই ক্লাউড ও ওয়েবসাইটে পাঠান"
                                    )
                                }
                            }
                        }
                    }
                }

                // Summary Card
                if (rec.summary.isNotBlank()) {
                    item {
                        Card(
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                            ),
                            shape = MaterialTheme.shapes.large
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.AutoAwesome,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = "কথোপকথনের সারসংক্ষেপ",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                }
                                Text(
                                    text = rec.summary,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                        }
                    }
                }

                // Error Card if failed
                if (rec.captionStatus == CaptionStatus.FAILED && !rec.errorMessage.isNullOrBlank()) {
                    item {
                        Card(
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.errorContainer
                            ),
                            shape = MaterialTheme.shapes.medium
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = rec.errorMessage,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onErrorContainer
                                )
                                Button(onClick = { onRecaption(rec.id) }) {
                                    Text("আবার চেষ্টা করুন")
                                }
                            }
                        }
                    }
                }

                // Transcript Segments Header
                item {
                    Text(
                        text = "টাইমস্ট্যাম্প ও স্পিকার ক্যাপশন (${segments.size})",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }

                items(segments, key = { it.id }) { segment ->
                    CaptionSegmentCard(
                        segment = segment,
                        isActive = segment.id == activeSegmentId,
                        onSeek = {
                            if (mediaPlayer != null && mediaReady) {
                                currentPosMs = segment.startMs
                                mediaPlayer.seekTo(segment.startMs.toInt())
                                if (!isPlaying) {
                                    mediaPlayer.start()
                                    isPlaying = true
                                }
                            }
                        }
                    )
                }

                item { Spacer(Modifier.height(24.dp)) }
            }
        }
    }
}

@Composable
private fun CaptionSegmentCard(
    segment: CaptionSegmentEntity,
    isActive: Boolean,
    onSeek: () -> Unit
) {
    val isSecondSpeaker = segment.speaker.contains("2") || segment.speaker.contains("২")
    val speakerColor = if (isSecondSpeaker) WarmAmber else MaterialTheme.colorScheme.primary

    Card(
        onClick = onSeek,
        colors = CardDefaults.cardColors(
            containerColor = if (isActive) {
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f)
            } else {
                MaterialTheme.colorScheme.surface
            }
        ),
        border = BorderStroke(
            width = if (isActive) 1.5.dp else 1.dp,
            color = if (isActive) MaterialTheme.colorScheme.primary
            else MaterialTheme.colorScheme.outline.copy(alpha = 0.28f)
        ),
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("caption_segment_${segment.id}")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(speakerColor)
                    )
                    Text(
                        text = segment.speaker,
                        style = MaterialTheme.typography.labelLarge,
                        color = speakerColor,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                Text(
                    text = "${RecordingRepository.formatMs(segment.startMs)} - ${RecordingRepository.formatMs(segment.endMs)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Text(
                text = segment.text,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface
            )

            if (segment.translatedText.isNotBlank()) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Text(
                        text = segment.translatedText,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
            }
        }
    }
}

private fun shareText(context: Context, subject: String, body: String) {
    val sendIntent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_SUBJECT, subject)
        putExtra(Intent.EXTRA_TEXT, body)
    }
    context.startActivity(Intent.createChooser(sendIntent, "Share Captions"))
}
