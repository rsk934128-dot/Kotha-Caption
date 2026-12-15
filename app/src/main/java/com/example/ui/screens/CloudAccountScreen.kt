package com.example.ui.screens

import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.CloudQueue
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Hearing
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.OpenInBrowser
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.R
import com.example.cloud.CloudLiveSession
import com.example.cloud.CloudPhoto
import com.example.cloud.CloudRecording
import com.example.data.CallAppSource
import com.example.data.RecordingRepository
import com.example.data.UserSettings
import com.example.ui.components.AppSourceBadge
import com.example.ui.components.LiveMonitorWaveformCanvas
import com.example.ui.theme.LivePulseRed
import com.example.ui.theme.WarmAmber
import com.example.viewmodel.CloudUiState
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class CloudFeedTab {
    RECORDINGS,
    PHOTOS
}

@Composable
fun CloudAccountScreen(
    userEmail: String,
    userName: String,
    pendingSyncCount: Int,
    settings: UserSettings,
    cloudState: CloudUiState<List<CloudRecording>>,
    cloudPhotosState: CloudUiState<List<CloudPhoto>>,
    liveCloudSession: CloudLiveSession?,
    isListeningLive: Boolean,
    downloadingCloudIds: Set<String>,
    isUploadingPhotos: Boolean,
    onSyncNow: () -> Unit,
    onOpenCloudRecording: (CloudRecording) -> Unit,
    onToggleLiveListen: () -> Unit,
    onSendPhotos: (List<Uri>) -> Unit,
    onDeleteCloudPhoto: (CloudPhoto) -> Unit,
    onSignOut: () -> Unit,
    modifier: Modifier = Modifier
) {
    var activeTab by remember { mutableStateOf(CloudFeedTab.RECORDINGS) }
    var previewPhoto by remember { mutableStateOf<CloudPhoto?>(null) }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(10)
    ) { uris ->
        if (uris.isNotEmpty()) {
            onSendPhotos(uris)
            activeTab = CloudFeedTab.PHOTOS
        }
    }

    previewPhoto?.let { photo ->
        FullScreenPhotoDialog(
            photo = photo,
            onDismiss = { previewPhoto = null },
            onDelete = {
                onDeleteCloudPhoto(photo)
                previewPhoto = null
            }
        )
    }

    val recordingCount = (cloudState as? CloudUiState.Success)?.data?.size ?: 0
    val photoCount = (cloudPhotosState as? CloudUiState.Success)?.data?.size ?: 0

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .widthIn(max = 720.dp)
                .fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Account & Offline Queue Summary Card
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
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.AccountCircle,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(38.dp)
                                )
                                Column {
                                    Text(
                                        text = userName.ifBlank { "Google Account" },
                                        style = MaterialTheme.typography.titleMedium,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = userEmail.ifBlank { "Authenticated" },
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }

                            OutlinedButton(
                                onClick = onSignOut,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("sign_out_button")
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.Logout,
                                    contentDescription = "Sign out",
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(4.dp))
                                Text("Sign Out")
                            }
                        }

                        Surface(
                            color = if (pendingSyncCount > 0) WarmAmber.copy(alpha = 0.14f)
                            else MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                            shape = MaterialTheme.shapes.medium,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = if (pendingSyncCount > 0) Icons.Rounded.CloudQueue
                                    else Icons.Rounded.CloudDone,
                                    contentDescription = null,
                                    tint = if (pendingSyncCount > 0) WarmAmber
                                    else MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    text = if (pendingSyncCount > 0) {
                                        "$pendingSyncCount টি ফাইল অফলাইন কিউতে আছে (অনলাইনে অটো পাঠানো হবে)"
                                    } else {
                                        "সব কল ও পিকচার অ্যাকাউন্ট ও ওয়েবসাইটে সিঙ্ক করা আছে"
                                    },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }

                        if (settings.websiteWebhookUrl.isNotBlank()) {
                            Text(
                                text = "ওয়েবসাইট Webhook: ${settings.websiteWebhookUrl}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Button(
                                onClick = onSyncNow,
                                modifier = Modifier
                                    .weight(1f)
                                    .minimumInteractiveComponentSize()
                                    .testTag("sync_all_now_button")
                            ) {
                                Icon(Icons.Rounded.CloudSync, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    if (pendingSyncCount > 0) "সিঙ্ক ($pendingSyncCount)"
                                    else "সিঙ্ক চেক"
                                )
                            }

                            FilledTonalButton(
                                onClick = {
                                    photoPickerLauncher.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                    )
                                },
                                enabled = !isUploadingPhotos,
                                modifier = Modifier
                                    .weight(1f)
                                    .minimumInteractiveComponentSize()
                                    .testTag("cloud_send_photo_button")
                            ) {
                                if (isUploadingPhotos) {
                                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                } else {
                                    Icon(Icons.Rounded.AddPhotoAlternate, contentDescription = null, modifier = Modifier.size(18.dp))
                                }
                                Spacer(Modifier.width(6.dp))
                                Text("পিকচার পাঠান")
                            }
                        }
                    }
                }
            }

            // Live Real-Time Call Listen Card
            item {
                LiveCallMonitorCard(
                    liveSession = liveCloudSession,
                    isListeningLive = isListeningLive,
                    onToggleListen = onToggleLiveListen
                )
            }

            // Hosted Web Portal Access Card
            item {
                HostedWebPortalCard()
            }

            // Tab Switcher: Call Recordings vs Shared Pictures
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    FilterChip(
                        selected = activeTab == CloudFeedTab.RECORDINGS,
                        onClick = { activeTab = CloudFeedTab.RECORDINGS },
                        leadingIcon = {
                            Icon(Icons.Rounded.GraphicEq, contentDescription = null, modifier = Modifier.size(16.dp))
                        },
                        label = { Text("কল রেকর্ডিং ($recordingCount)") },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("cloud_tab_recordings")
                    )
                    FilterChip(
                        selected = activeTab == CloudFeedTab.PHOTOS,
                        onClick = { activeTab = CloudFeedTab.PHOTOS },
                        leadingIcon = {
                            Icon(Icons.Rounded.PhotoLibrary, contentDescription = null, modifier = Modifier.size(16.dp))
                        },
                        label = { Text("পিকচার ($photoCount)") },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("cloud_tab_photos")
                    )
                }
            }

            when (activeTab) {
                CloudFeedTab.RECORDINGS -> {
                    when (cloudState) {
                        is CloudUiState.Loading -> {
                            item { CenteredLoader() }
                        }
                        is CloudUiState.Error -> {
                            item { CloudErrorCard(cloudState.message) }
                        }
                        is CloudUiState.Success -> {
                            val items = cloudState.data
                            if (items.isEmpty()) {
                                item {
                                    EmptyCloudCard("আপনার অ্যাকাউন্টে এখনও কোনো কল আপলোড হয়নি। WhatsApp বা imo-তে কল রেকর্ড করলেই এখানে এবং আপনার ওয়েবসাইটে যুক্ত হয়ে যাবে।")
                                }
                            } else {
                                items(items, key = { it.id }) { cloudRec ->
                                    CloudRecordingCard(
                                        cloudRec = cloudRec,
                                        isDownloading = downloadingCloudIds.contains(cloudRec.id),
                                        onOpenAndListen = { onOpenCloudRecording(cloudRec) }
                                    )
                                }
                            }
                        }
                    }
                }

                CloudFeedTab.PHOTOS -> {
                    when (cloudPhotosState) {
                        is CloudUiState.Loading -> {
                            item { CenteredLoader() }
                        }
                        is CloudUiState.Error -> {
                            item { CloudErrorCard(cloudPhotosState.message) }
                        }
                        is CloudUiState.Success -> {
                            val photos = cloudPhotosState.data
                            if (photos.isEmpty()) {
                                item {
                                    EmptyCloudCard("এখনও কোনো পিকচার পাঠানো হয়নি। উপরে 'পিকচার পাঠান' চাপুন অথবা WhatsApp/imo থেকে ছবি শেয়ার করুন—এখানে ও ওয়েবসাইটে সাথে সাথে দেখা যাবে।")
                                }
                            } else {
                                items(photos, key = { it.id }) { photo ->
                                    CloudPhotoCard(
                                        photo = photo,
                                        onClick = { previewPhoto = photo },
                                        onDelete = { onDeleteCloudPhoto(photo) }
                                    )
                                }
                            }
                        }
                    }
                }
            }

            item { Spacer(Modifier.height(16.dp)) }
        }
    }
}

@Composable
private fun LiveCallMonitorCard(
    liveSession: CloudLiveSession?,
    isListeningLive: Boolean,
    onToggleListen: () -> Unit
) {
    val isActive = liveSession?.active == true
    var displayElapsedMs by remember(liveSession?.sessionId, liveSession?.elapsedMs, isActive) {
        mutableLongStateOf(liveSession?.elapsedMs ?: 0L)
    }

    LaunchedEffect(isActive, liveSession?.sessionId, liveSession?.elapsedMs) {
        if (isActive) {
            while (true) {
                delay(1000L)
                displayElapsedMs += 1000L
            }
        }
    }

    Card(
        colors = CardDefaults.cardColors(
            containerColor = if (isActive) LivePulseRed.copy(alpha = 0.08f)
            else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.48f)
        ),
        border = BorderStroke(
            width = if (isActive) 1.5.dp else 1.dp,
            color = if (isActive) LivePulseRed.copy(alpha = 0.55f)
            else MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)
        ),
        shape = MaterialTheme.shapes.large,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("live_call_monitor_card")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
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
                    Surface(
                        color = if (isActive) LivePulseRed else MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
                        shape = RoundedCornerShape(999.dp)
                    ) {
                        Text(
                            text = if (isActive) "LIVE NOW" else "LIVE MONITOR",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isActive) Color.White else MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                    if (isActive && liveSession != null) {
                        val source = enumValues<CallAppSource>().firstOrNull { it.name == liveSession.appSource }
                            ?: CallAppSource.WHATSAPP
                        AppSourceBadge(source = source)
                    }
                }

                if (isActive) {
                    Text(
                        text = RecordingRepository.formatMs(displayElapsedMs),
                        style = MaterialTheme.typography.titleMedium,
                        color = LivePulseRed,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            if (isActive && liveSession != null) {
                val source = enumValues<CallAppSource>().firstOrNull { it.name == liveSession.appSource }
                    ?: CallAppSource.WHATSAPP

                Surface(
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
                    border = BorderStroke(1.dp, LivePulseRed.copy(alpha = 0.28f)),
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    LiveMonitorWaveformCanvas(
                        pcmBase64 = liveSession.latestPcmBase64,
                        isActive = true,
                        source = source,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(54.dp)
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                            .testTag("live_monitor_waveform_canvas")
                    )
                }

                Text(
                    text = liveSession.latestCaption.ifBlank {
                        "সরাসরি কল অডিও স্ট্রিম হচ্ছে… শুনতে নিচের বাটনে চাপুন"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )

                Button(
                    onClick = onToggleListen,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isListeningLive) LivePulseRed else MaterialTheme.colorScheme.primary
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .testTag("toggle_live_listen_button")
                ) {
                    Icon(
                        imageVector = if (isListeningLive) Icons.Rounded.Stop else Icons.Rounded.Hearing,
                        contentDescription = null
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        if (isListeningLive) "লাইভ শোনা বন্ধ করুন"
                        else "সরাসরি লাইভ শুনুন (${RecordingRepository.formatMs(displayElapsedMs)})"
                    )
                }
            } else {
                Text(
                    text = "WhatsApp বা imo-তে কল শুরু হওয়ার সাথে সাথেই এখানে 'LIVE NOW' কার্ড ও সময় দেখা যাবে এবং 'সরাসরি লাইভ শুনুন' বাটনে চাপলে রিয়েল-টাইম কথা শুনতে পারবেন।",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@SuppressLint("DiscouragedApi")
@Composable
private fun HostedWebPortalCard() {
    val context = LocalContext.current
    val projectId = remember(context) {
        val resId = context.resources.getIdentifier("project_id", "string", context.packageName)
        if (resId != 0) context.getString(resId) else "rubel-bank-4e09d"
    }
    val hostedUrl = remember(projectId) { "https://$projectId.web.app" }

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
        shape = MaterialTheme.shapes.large,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("hosted_web_portal_card")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Language,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "হোস্টেড ওয়েবসাইট পোর্টাল",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = hostedUrl,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Text(
                text = "প্রজেক্টের 'hosting/' ফোল্ডার Firebase Hosting বা যেকোনো হোস্টিংয়ে ডিপ্লয় করে একই Google অ্যাকাউন্ট দিয়ে ব্রাউজারে কল, লাইভ অডিও ও পিকচার দেখতে পারবেন।",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cm.setPrimaryClip(ClipData.newPlainText("Hosted Website URL", hostedUrl))
                        Toast.makeText(context, "ওয়েবসাইট লিংক কপি হয়েছে", Toast.LENGTH_SHORT).show()
                    },
                    modifier = Modifier
                        .weight(1f)
                        .minimumInteractiveComponentSize()
                        .testTag("copy_hosted_url_button")
                ) {
                    Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("লিংক কপি")
                }

                FilledTonalButton(
                    onClick = {
                        runCatching {
                            context.startActivity(
                                Intent(Intent.ACTION_VIEW, Uri.parse(hostedUrl))
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            )
                        }
                    },
                    modifier = Modifier
                        .weight(1f)
                        .minimumInteractiveComponentSize()
                        .testTag("open_hosted_url_button")
                ) {
                    Icon(Icons.Rounded.OpenInBrowser, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("ওয়েবসাইট খুলুন")
                }
            }
        }
    }
}

@Composable
private fun CenteredLoader() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(32.dp),
        contentAlignment = Alignment.Center
    ) {
        CircularProgressIndicator()
    }
}

@Composable
private fun CloudErrorCard(message: String) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onErrorContainer,
            modifier = Modifier.padding(16.dp)
        )
    }
}

@Composable
private fun EmptyCloudCard(text: String) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
        ),
        shape = MaterialTheme.shapes.large
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(18.dp)
        )
    }
}

@Composable
private fun CloudPhotoCard(
    photo: CloudPhoto,
    onClick: () -> Unit,
    onDelete: () -> Unit
) {
    val imageBitmap = remember(photo.imageBase64) { decodeBase64Bitmap(photo.imageBase64) }
    val source = enumValues<CallAppSource>().firstOrNull { it.name == photo.appSource }
        ?: CallAppSource.OTHER
    val dateLabel = photo.createdAt?.toDate()?.let { date ->
        SimpleDateFormat("dd MMM yyyy • hh:mm a", Locale.getDefault()).format(date)
    } ?: "Syncing timestamp…"

    Card(
        onClick = onClick,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
        shape = MaterialTheme.shapes.large,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("cloud_photo_card_${photo.id}")
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (imageBitmap != null) {
                Image(
                    bitmap = imageBitmap,
                    contentDescription = photo.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(210.dp)
                        .clip(RoundedCornerShape(14.dp))
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        AppSourceBadge(source = source)
                        Text(
                            text = dateLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Text(
                        text = photo.title.ifBlank { "Shared Picture" },
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (photo.caption.isNotBlank()) {
                        Text(
                            text = photo.caption,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                IconButton(
                    onClick = onDelete,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("delete_cloud_photo_${photo.id}")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = "Delete picture",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun FullScreenPhotoDialog(
    photo: CloudPhoto,
    onDismiss: () -> Unit,
    onDelete: () -> Unit
) {
    val imageBitmap = remember(photo.imageBase64) { decodeBase64Bitmap(photo.imageBase64) }
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.94f))
                .clickable(onClick = onDismiss)
                .padding(16.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = photo.title.ifBlank { "Shared Picture" },
                    style = MaterialTheme.typography.titleMedium,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Row {
                    IconButton(onClick = onDelete) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = "Delete",
                            tint = Color.White
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Close",
                            tint = Color.White
                        )
                    }
                }
            }

            if (imageBitmap != null) {
                Image(
                    bitmap = imageBitmap,
                    contentDescription = photo.title,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.Center)
                )
            }

            if (photo.caption.isNotBlank()) {
                Surface(
                    color = Color.Black.copy(alpha = 0.7f),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.BottomCenter)
                ) {
                    Text(
                        text = photo.caption,
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White,
                        modifier = Modifier.padding(14.dp)
                    )
                }
            }
        }
    }
}

private fun decodeBase64Bitmap(b64: String): ImageBitmap? {
    if (b64.isBlank()) return null
    return runCatching {
        val bytes = Base64.decode(b64, Base64.DEFAULT)
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
    }.getOrNull()
}

@Composable
private fun CloudRecordingCard(
    cloudRec: CloudRecording,
    isDownloading: Boolean,
    onOpenAndListen: () -> Unit
) {
    val source = enumValues<CallAppSource>().firstOrNull { it.name == cloudRec.appSource }
        ?: CallAppSource.OTHER
    val dateLabel = cloudRec.createdAt?.toDate()?.let { date ->
        SimpleDateFormat("dd MMM yyyy • hh:mm a", Locale.getDefault()).format(date)
    } ?: "Syncing timestamp…"

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
        shape = MaterialTheme.shapes.large,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("cloud_card_${cloudRec.id}")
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
                AppSourceBadge(source = source)
                Text(
                    text = RecordingRepository.formatMs(cloudRec.durationMs),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            Text(
                text = cloudRec.title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.SemiBold
            )

            val snippet = cloudRec.captions.firstOrNull()?.text ?: cloudRec.summary
            if (snippet.isNotBlank()) {
                Text(
                    text = snippet,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = dateLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                FilledTonalButton(
                    onClick = onOpenAndListen,
                    enabled = !isDownloading,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("listen_cloud_${cloudRec.id}")
                ) {
                    if (isDownloading) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("লোড হচ্ছে…")
                    } else {
                        Icon(
                            imageVector = if (cloudRec.audioChunkCount > 0L) Icons.Rounded.PlayArrow
                            else Icons.Rounded.CloudDownload,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("শুনুন ও দেখুন")
                    }
                }
            }
        }
    }
}
