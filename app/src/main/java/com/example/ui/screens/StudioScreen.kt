package com.example.ui.screens

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.SpeakerPhone
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material.icons.rounded.VideoCall
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.R
import com.example.audio.AlwaysOnGuardService
import com.example.audio.CallNotificationListenerService
import com.example.audio.LiveRecordingState
import com.example.data.CallAppSource
import com.example.data.CaptureMode
import com.example.data.RecordingRepository
import com.example.data.UserSettings
import com.example.ui.components.AudioWaveformCanvas
import com.example.ui.theme.ImoBlue
import com.example.ui.theme.LivePulseRed
import com.example.ui.theme.WhatsAppGreen
import com.example.viewmodel.ImportUiState

@Composable
fun StudioScreen(
    settings: UserSettings,
    liveState: LiveRecordingState,
    importState: ImportUiState,
    isUploadingPhotos: Boolean,
    onSelectSource: (CallAppSource) -> Unit,
    onSelectMode: (CaptureMode) -> Unit,
    onStartRecording: (CallAppSource, CaptureMode, Int?, Intent?) -> Unit,
    onStopRecording: () -> Unit,
    onImportAudioUri: (android.net.Uri) -> Unit,
    onSendPhotos: (List<android.net.Uri>, CallAppSource, String) -> Unit,
    onClearImportState: () -> Unit,
    onClearCompletedBanner: () -> Unit,
    onOpenRecordingDetail: (Long) -> Unit,
    onEnterPipMode: () -> Unit,
    onOpenSettings: () -> Unit,
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var listenerEnabled by remember {
        mutableStateOf(CallNotificationListenerService.isEnabled(context))
    }
    var batteryIgnored by remember {
        mutableStateOf(AlwaysOnGuardService.isBatteryOptimizationIgnored(context))
    }

    androidx.compose.runtime.DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                listenerEnabled = CallNotificationListenerService.isEnabled(context)
                batteryIgnored = AlwaysOnGuardService.isBatteryOptimizationIgnored(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    var hasMicPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
        )
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { /* optional ongoing notification permission */ }

    val mediaProjectionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK && result.data != null) {
            onStartRecording(
                settings.defaultSourceApp,
                CaptureMode.MIC_AND_INTERNAL,
                result.resultCode,
                result.data
            )
        } else {
            onShowMessage("সিস্টেম অডিও অনুমতি বাতিল হয়েছে—মাইক্রোফোন ও স্পিকার মোডে রেকর্ড শুরু করা হচ্ছে।")
            onStartRecording(settings.defaultSourceApp, CaptureMode.MIC_SPEAKER, null, null)
        }
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasMicPermission = granted
        if (granted) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
                PackageManager.PERMISSION_GRANTED
            ) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
            launchCaptureFlow(
                context = context,
                source = settings.defaultSourceApp,
                mode = settings.captureMode,
                onLaunchProjection = { intent -> mediaProjectionLauncher.launch(intent) },
                onStartDirect = { onStartRecording(settings.defaultSourceApp, CaptureMode.MIC_SPEAKER, null, null) }
            )
        } else {
            onShowMessage("রেকর্ডিংয়ের জন্য মাইক্রোফোন অনুমতি প্রয়োজন।")
        }
    }

    val audioPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            onImportAudioUri(uri)
        }
    }

    var pendingPhotoNote by remember { mutableStateOf("") }
    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(10)
    ) { uris ->
        if (uris.isNotEmpty()) {
            onSendPhotos(uris, settings.defaultSourceApp, pendingPhotoNote)
            pendingPhotoNote = ""
        }
    }

    val liveListState = rememberLazyListState()
    LaunchedEffect(liveState.liveCaptions.size) {
        if (liveState.liveCaptions.isNotEmpty()) {
            liveListState.animateScrollToItem(liveState.liveCaptions.lastIndex)
        }
    }

    LaunchedEffect(importState) {
        if (importState is ImportUiState.Completed) {
            val id = importState.recordingId
            onClearImportState()
            onOpenRecordingDetail(id)
        }
    }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 680.dp)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Illustrated Acoustic Hero Card
            HeroStudioHeader(
                isRecording = liveState.isRecording,
                activeSource = if (liveState.isRecording) liveState.activeSource else settings.defaultSourceApp,
                languageLabel = settings.captionLanguage.displayLabel
            )

            // 24/7 Always-Active Guard Readiness Banner
            val guardFullyReady = settings.alwaysActiveGuardEnabled &&
                listenerEnabled &&
                batteryIgnored &&
                hasMicPermission
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = if (guardFullyReady) {
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.42f)
                    } else {
                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f)
                    }
                ),
                border = BorderStroke(
                    1.dp,
                    if (guardFullyReady) MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
                    else MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
                ),
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = if (guardFullyReady) {
                                "24/7 অটো কল গার্ড সচল আছে"
                            } else {
                                "অ্যাপ বন্ধ থাকলেও সচল রাখতে সেটআপ করুন"
                            },
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = when {
                                guardFullyReady -> "অ্যাপ বন্ধ থাকলেও WhatsApp ও imo কল অটো রেকর্ড ও সিঙ্ক হবে"
                                !hasMicPermission -> "নিচে থেকে মাইক্রোফোন অনুমতি দিলে কথা বলা শুরু হলেই রেকর্ড হবে"
                                !listenerEnabled -> "Settings থেকে Notification Access চালু করলে কল অটো-রেকর্ড হবে"
                                !batteryIgnored -> "Settings থেকে Battery Unrestricted করলে ব্যাকগ্রাউন্ডে বন্ধ হবে না"
                                else -> "Settings থেকে 24/7 Always-Active গার্ড চালু করুন"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (!guardFullyReady) {
                        FilledTonalButton(
                            onClick = onOpenSettings,
                            modifier = Modifier.testTag("studio_open_guard_settings")
                        ) {
                            Text("সেটআপ")
                        }
                    }
                }
            }

            // Completion / Error Callout Banner
            AnimatedVisibility(visible = liveState.lastCompletedRecordingId != null) {
                val completedId = liveState.lastCompletedRecordingId
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer
                    ),
                    shape = MaterialTheme.shapes.medium
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AutoAwesome,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = "কল রেকর্ডিং ও সম্পূর্ণ ক্যাপশন তৈরি হয়েছে!",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        FilledTonalButton(
                            onClick = {
                                onClearCompletedBanner()
                                if (completedId != null) onOpenRecordingDetail(completedId)
                            },
                            modifier = Modifier.testTag("view_completed_caption_button")
                        ) {
                            Text("দেখুন")
                        }
                    }
                }
            }

            AnimatedVisibility(visible = liveState.errorMessage != null) {
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer
                    ),
                    shape = MaterialTheme.shapes.medium
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = liveState.errorMessage.orEmpty(),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedButton(onClick = onClearCompletedBanner) {
                            Text("ঠিক আছে")
                        }
                    }
                }
            }

            // Permission Rationale Card if Mic not yet granted
            if (!hasMicPermission) {
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.secondaryContainer
                    ),
                    shape = MaterialTheme.shapes.medium
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.permission_mic_rationale),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                        Button(
                            onClick = { micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .minimumInteractiveComponentSize()
                                .testTag("grant_mic_button")
                        ) {
                            Icon(Icons.Rounded.Mic, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.grant_mic_permission))
                        }
                    }
                }
            }

            // Call App & Capture Mode Configurator
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surface
                ),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)),
                shape = MaterialTheme.shapes.large
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "কলের অ্যাপ নির্বাচন করুন",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        AppSelectorTile(
                            title = stringResource(R.string.source_whatsapp),
                            subtitle = "Voice / Video",
                            accentColor = WhatsAppGreen,
                            selected = settings.defaultSourceApp == CallAppSource.WHATSAPP,
                            enabled = !liveState.isRecording,
                            onClick = { onSelectSource(CallAppSource.WHATSAPP) },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("select_whatsapp_source")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Call,
                                contentDescription = null,
                                tint = WhatsAppGreen
                            )
                        }

                        AppSelectorTile(
                            title = stringResource(R.string.source_imo),
                            subtitle = "HD Call",
                            accentColor = ImoBlue,
                            selected = settings.defaultSourceApp == CallAppSource.IMO,
                            enabled = !liveState.isRecording,
                            onClick = { onSelectSource(CallAppSource.IMO) },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("select_imo_source")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.VideoCall,
                                contentDescription = null,
                                tint = ImoBlue
                            )
                        }
                    }

                    Text(
                        text = "অডিও ক্যাপচার মোড",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        CaptureMode.entries.forEach { mode ->
                            val selected = settings.captureMode == mode
                            FilterChip(
                                selected = selected,
                                enabled = !liveState.isRecording &&
                                    (mode == CaptureMode.MIC_SPEAKER || Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q),
                                onClick = { onSelectMode(mode) },
                                label = {
                                    Text(
                                        text = mode.displayLabel,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                },
                                leadingIcon = {
                                    Icon(
                                        imageVector = if (mode == CaptureMode.MIC_SPEAKER) {
                                            Icons.Rounded.SpeakerPhone
                                        } else {
                                            Icons.Rounded.GraphicEq
                                        },
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                    selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("capture_mode_${mode.name.lowercase()}")
                            )
                        }
                    }

                    Text(
                        text = settings.captureMode.helperText,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Main Live Studio Recorder Deck
            RecorderControlDeck(
                liveState = liveState,
                onToggleRecord = {
                    if (liveState.isRecording) {
                        onStopRecording()
                    } else if (hasMicPermission) {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                            ContextCompat.checkSelfPermission(
                                context,
                                Manifest.permission.POST_NOTIFICATIONS
                            ) != PackageManager.PERMISSION_GRANTED
                        ) {
                            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }
                        launchCaptureFlow(
                            context = context,
                            source = settings.defaultSourceApp,
                            mode = settings.captureMode,
                            onLaunchProjection = { intent -> mediaProjectionLauncher.launch(intent) },
                            onStartDirect = {
                                onStartRecording(
                                    settings.defaultSourceApp,
                                    CaptureMode.MIC_SPEAKER,
                                    null,
                                    null
                                )
                            }
                        )
                    } else {
                        micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                    }
                },
                onOpenWhatsApp = {
                    openExternalCallApp(
                        context = context,
                        packages = listOf("com.whatsapp", "com.whatsapp.w4b"),
                        appLabel = "WhatsApp",
                        onNotInstalled = onShowMessage
                    )
                },
                onOpenImo = {
                    openExternalCallApp(
                        context = context,
                        packages = listOf("com.imo.android.imoim", "com.imo.android.imoimbeta"),
                        appLabel = "imo",
                        onNotInstalled = onShowMessage
                    )
                },
                onEnterPip = onEnterPipMode
            )

            // Live Real-time Caption Feed Card
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surface
                ),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
                shape = MaterialTheme.shapes.large
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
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
                            Icon(
                                imageVector = Icons.Rounded.Subtitles,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = stringResource(R.string.live_captions_header),
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }

                        if (liveState.isChunkAnalyzing || liveState.isProcessingFinalCaptions) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(14.dp),
                                    strokeWidth = 2.dp
                                )
                                Text(
                                    text = if (liveState.isProcessingFinalCaptions) "Finalizing…" else "Listening…",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }

                    if (liveState.liveCaptions.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
                                .padding(16.dp)
                        ) {
                            Text(
                                text = if (liveState.isRecording) {
                                    "কথোপকথন শোনা হচ্ছে… প্রতি ১২ সেকেন্ডে লাইভ বাংলা ও ইংরেজি ক্যাপশন এখানে দেখা যাবে।"
                                } else {
                                    "রেকর্ডিং শুরু করে WhatsApp বা imo-তে কথা বলুন—লাইভ ক্যাপশন এখানে ভেসে উঠবে এবং শেষে সম্পূর্ণ স্পিকার-ভিত্তিক ট্রান্সক্রিপ্ট সেভ হবে।"
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    } else {
                        LazyColumn(
                            state = liveListState,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(160.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            contentPadding = PaddingValues(vertical = 4.dp)
                        ) {
                            items(liveState.liveCaptions, key = { it.id }) { line ->
                                Surface(
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 8.dp),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        verticalAlignment = Alignment.Top
                                    ) {
                                        Text(
                                            text = line.timestampLabel,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.padding(top = 3.dp)
                                        )
                                        Text(
                                            text = line.text,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Voice Note / Saved Audio Importer
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)
                ),
                shape = MaterialTheme.shapes.large
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "ভয়েস নোট বা পুরনো অডিও থেকে ক্যাপশন",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "WhatsApp বা imo থেকে ডাউনলোড করা যেকোনো অডিও/ভয়েস নোট সিলেক্ট করে সাথে সাথে বাংলা ও ইংরেজি ক্যাপশন বানান।",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    when (importState) {
                        is ImportUiState.Processing -> {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.5.dp)
                                Text(
                                    text = "${importState.fileName} ক্যাপশন করা হচ্ছে…",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                        is ImportUiState.Error -> {
                            Text(
                                text = importState.message,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                        else -> Unit
                    }

                    OutlinedButton(
                        onClick = { audioPickerLauncher.launch(arrayOf("audio/*")) },
                        enabled = importState !is ImportUiState.Processing && !liveState.isRecording,
                        modifier = Modifier
                            .fillMaxWidth()
                            .minimumInteractiveComponentSize()
                            .testTag("import_audio_button")
                    ) {
                        Icon(Icons.Rounded.AudioFile, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.import_audio))
                    }
                }
            }

            // Send Picture to Website & Account Card (Zero-Permission Photo Picker)
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surface
                ),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
                shape = MaterialTheme.shapes.large
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "পিকচার পাঠান (ওয়েবসাইট ও অ্যাকাউন্টে দেখুন)",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "যেকোনো ছবি সিলেক্ট করলে সাথে সাথে আপনার Google অ্যাকাউন্ট ও ওয়েবসাইটে পৌঁছে যাবে (অফলাইন হলে অনলাইনে অটো যাবে)। WhatsApp/imo থেকে সরাসরি Share-ও করতে পারবেন।",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = pendingPhotoNote,
                        onValueChange = { pendingPhotoNote = it },
                        label = { Text("ছবির নোট / ক্যাপশন (ঐচ্ছিক)") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("photo_caption_input")
                    )
                    Button(
                        onClick = {
                            photoPickerLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        enabled = !isUploadingPhotos,
                        modifier = Modifier
                            .fillMaxWidth()
                            .minimumInteractiveComponentSize()
                            .testTag("send_photo_picker_button")
                    ) {
                        if (isUploadingPhotos) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                            Spacer(Modifier.width(8.dp))
                            Text("পিকচার পাঠানো হচ্ছে…")
                        } else {
                            Icon(Icons.Rounded.AddPhotoAlternate, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("পিকচার নির্বাচন করে পাঠান")
                        }
                    }
                }
            }

            Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
private fun HeroStudioHeader(
    isRecording: Boolean,
    activeSource: CallAppSource,
    languageLabel: String
) {
    Card(
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(156.dp)
        ) {
            Image(
                painter = painterResource(id = R.drawable.img_hero_caption_1797155816326),
                contentDescription = stringResource(R.string.hero_banner_desc),
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color.Black.copy(alpha = 0.25f),
                                Color.Black.copy(alpha = 0.80f)
                            )
                        )
                    )
            )
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(18.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        color = if (isRecording) LivePulseRed.copy(alpha = 0.9f)
                        else MaterialTheme.colorScheme.primary.copy(alpha = 0.22f),
                        shape = RoundedCornerShape(999.dp)
                    ) {
                        Text(
                            text = if (isRecording) "LIVE • ${activeSource.displayLabel}" else "AI STUDIO READY",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                    Surface(
                        color = Color.Black.copy(alpha = 0.55f),
                        shape = RoundedCornerShape(999.dp)
                    ) {
                        Text(
                            text = languageLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = stringResource(R.string.app_name),
                        style = MaterialTheme.typography.headlineMedium,
                        color = Color.White
                    )
                    Text(
                        text = stringResource(R.string.app_subtitle_bn),
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White.copy(alpha = 0.88f)
                    )
                }
            }
        }
    }
}

@Composable
private fun AppSelectorTile(
    title: String,
    subtitle: String,
    accentColor: Color,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    iconContent: @Composable () -> Unit
) {
    val bgColor = if (selected) accentColor.copy(alpha = 0.14f)
    else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
    val borderColor = if (selected) accentColor else MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)

    Surface(
        modifier = modifier
            .clip(MaterialTheme.shapes.medium)
            .border(1.5.dp, borderColor, MaterialTheme.shapes.medium)
            .clickable(enabled = enabled, onClick = onClick)
            .minimumInteractiveComponentSize(),
        color = bgColor
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(accentColor.copy(alpha = 0.18f)),
                contentAlignment = Alignment.Center
            ) {
                iconContent()
            }
            Column {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun RecorderControlDeck(
    liveState: LiveRecordingState,
    onToggleRecord: () -> Unit,
    onOpenWhatsApp: () -> Unit,
    onOpenImo: () -> Unit,
    onEnterPip: () -> Unit
) {
    val infiniteTransition = rememberInfiniteTransition(label = "rec_pulse")
    val pulseScale by infiniteTransition.animateFloat(
        initialValue = 1f,
        targetValue = 1.12f,
        animationSpec = infiniteRepeatable(
            animation = tween(900, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse_scale"
    )

    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface
        ),
        border = BorderStroke(
            width = 1.dp,
            color = if (liveState.isRecording) LivePulseRed.copy(alpha = 0.55f)
            else MaterialTheme.colorScheme.primary.copy(alpha = 0.3f)
        ),
        shape = MaterialTheme.shapes.extraLarge
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (liveState.isRecording) "Recording ${liveState.activeSource.displayLabel}…"
                    else if (liveState.isProcessingFinalCaptions) "AI ক্যাপশন তৈরি হচ্ছে…"
                    else "Tap below before your call",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = RecordingRepository.formatMs(liveState.elapsedMs),
                    style = MaterialTheme.typography.titleMedium,
                    fontFamily = MaterialTheme.typography.labelMedium.fontFamily,
                    color = if (liveState.isRecording) LivePulseRed else MaterialTheme.colorScheme.primary
                )
            }

            AudioWaveformCanvas(
                bars = liveState.waveformBars,
                isActive = liveState.isRecording,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(64.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
                    .padding(horizontal = 10.dp, vertical = 8.dp)
            )

            Box(contentAlignment = Alignment.Center) {
                if (liveState.isRecording) {
                    Box(
                        modifier = Modifier
                            .size(84.dp)
                            .scale(pulseScale)
                            .clip(CircleShape)
                            .background(LivePulseRed.copy(alpha = 0.22f))
                    )
                }
                Button(
                    onClick = onToggleRecord,
                    enabled = !liveState.isProcessingFinalCaptions,
                    shape = RoundedCornerShape(999.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (liveState.isRecording) LivePulseRed
                        else MaterialTheme.colorScheme.primary,
                        contentColor = if (liveState.isRecording) Color.White
                        else MaterialTheme.colorScheme.onPrimary
                    ),
                    contentPadding = PaddingValues(horizontal = 28.dp, vertical = 16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .testTag("record_toggle_button")
                ) {
                    if (liveState.isProcessingFinalCaptions) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            strokeWidth = 2.5.dp,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                        Spacer(Modifier.width(10.dp))
                        Text("AI ক্যাপশন প্রসেস হচ্ছে…")
                    } else if (liveState.isRecording) {
                        Icon(Icons.Rounded.Stop, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.stop_recording))
                    } else {
                        Icon(Icons.Rounded.Mic, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.start_recording))
                    }
                }
            }

            // Quick App Launch + Floating PiP Controls
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilledTonalButton(
                    onClick = onOpenWhatsApp,
                    modifier = Modifier
                        .weight(1f)
                        .minimumInteractiveComponentSize()
                        .testTag("open_whatsapp_button"),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Call,
                        contentDescription = null,
                        tint = WhatsAppGreen,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text("WhatsApp", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }

                FilledTonalButton(
                    onClick = onOpenImo,
                    modifier = Modifier
                        .weight(1f)
                        .minimumInteractiveComponentSize()
                        .testTag("open_imo_button"),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.VideoCall,
                        contentDescription = null,
                        tint = ImoBlue,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text("imo", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    OutlinedButton(
                        onClick = onEnterPip,
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .testTag("enter_pip_button"),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PictureInPictureAlt,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text("Float PiP", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

private fun launchCaptureFlow(
    context: Context,
    source: CallAppSource,
    mode: CaptureMode,
    onLaunchProjection: (Intent) -> Unit,
    onStartDirect: () -> Unit
) {
    if (mode == CaptureMode.MIC_AND_INTERNAL && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        val mpm = context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        onLaunchProjection(mpm.createScreenCaptureIntent())
    } else {
        onStartDirect()
    }
}

private fun openExternalCallApp(
    context: Context,
    packages: List<String>,
    appLabel: String,
    onNotInstalled: (String) -> Unit
) {
    val pm = context.packageManager
    val launchIntent = packages.firstNotNullOfOrNull { pkg -> pm.getLaunchIntentForPackage(pkg) }
    if (launchIntent != null) {
        launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(launchIntent)
    } else {
        onNotInstalled("$appLabel এই ডিভাইসে ইনস্টল করা নেই।")
    }
}
