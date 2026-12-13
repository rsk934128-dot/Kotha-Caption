package com.example.viewmodel

import android.app.Application
import android.content.Intent
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.CaptionAiEngine
import com.example.audio.AlwaysOnGuardService
import com.example.audio.CallCaptionService
import com.example.audio.CallRecordingBus
import com.example.audio.LiveCallAudioPlayer
import com.example.audio.LiveRecordingState
import com.example.cloud.CloudLiveSession
import com.example.cloud.CloudPhoto
import com.example.cloud.CloudRecording
import com.example.cloud.CloudSyncRepository
import com.example.cloud.CloudSyncWorker
import com.example.data.CallAppSource
import com.example.data.CallRecordingEntity
import com.example.data.CaptionLanguage
import com.example.data.CaptionSegmentEntity
import com.example.data.CaptionStatus
import com.example.data.CaptureMode
import com.example.data.PhotoItemEntity
import com.example.data.PhotoRepository
import com.example.data.PhotoUtils
import com.example.data.RecordingRepository
import com.example.data.RecordingWithCaptions
import com.example.data.SyncStatus
import com.example.data.UserSettings
import com.example.data.UserSettingsRepository
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

private const val TAG = "KothaViewModel"

sealed interface ImportUiState {
    data object Idle : ImportUiState
    data class Processing(val fileName: String) : ImportUiState
    data class Completed(val recordingId: Long) : ImportUiState
    data class Error(val message: String) : ImportUiState
}

sealed interface CloudUiState<out T> {
    data object Loading : CloudUiState<Nothing>
    data class Success<T>(val data: T) : CloudUiState<T>
    data class Error(val message: String) : CloudUiState<Nothing>
}

enum class LibraryFilter(val label: String) {
    ALL("All"),
    WHATSAPP("WhatsApp"),
    IMO("imo"),
    VOICE_NOTE("Voice Notes")
}

class KothaViewModel(
    private val appContext: Application,
    private val repository: RecordingRepository,
    private val photoRepository: PhotoRepository,
    private val settingsRepository: UserSettingsRepository,
    private val cloudSyncRepository: CloudSyncRepository,
    private val currentUserId: String
) : ViewModel() {

    private val aiEngine = CaptionAiEngine()

    val settings: StateFlow<UserSettings> = settingsRepository.settingsFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = UserSettings()
        )

    val liveState: StateFlow<LiveRecordingState> = CallRecordingBus.state

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _libraryFilter = MutableStateFlow(LibraryFilter.ALL)
    val libraryFilter: StateFlow<LibraryFilter> = _libraryFilter.asStateFlow()

    private val _importState = MutableStateFlow<ImportUiState>(ImportUiState.Idle)
    val importState: StateFlow<ImportUiState> = _importState.asStateFlow()

    private val _recaptioningIds = MutableStateFlow<Set<Long>>(emptySet())
    val recaptioningIds: StateFlow<Set<Long>> = _recaptioningIds.asStateFlow()

    private val _syncActionMessage = MutableStateFlow<String?>(null)
    val syncActionMessage: StateFlow<String?> = _syncActionMessage.asStateFlow()

    private val _downloadingCloudIds = MutableStateFlow<Set<String>>(emptySet())
    val downloadingCloudIds: StateFlow<Set<String>> = _downloadingCloudIds.asStateFlow()

    private val _isUploadingPhotos = MutableStateFlow(false)
    val isUploadingPhotos: StateFlow<Boolean> = _isUploadingPhotos.asStateFlow()

    private val liveAudioPlayer = LiveCallAudioPlayer()
    private val _isListeningLive = MutableStateFlow(false)
    val isListeningLive: StateFlow<Boolean> = _isListeningLive.asStateFlow()

    val liveCloudSession: StateFlow<CloudLiveSession?> =
        cloudSyncRepository.observeLiveCallSession(currentUserId)
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                Log.w(TAG, "Error observing live call session", error)
                emit(null)
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5000L),
                initialValue = null
            )

    val cloudRecordingsState: StateFlow<CloudUiState<List<CloudRecording>>> =
        cloudSyncRepository.observeCloudRecordings(currentUserId)
            .map<List<CloudRecording>, CloudUiState<List<CloudRecording>>> { CloudUiState.Success(it) }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val rootError = firestoreError ?: error
                Log.w(TAG, "Error observing cloud recordings", rootError)
                emit(CloudUiState.Error(rootError.message ?: "Failed to load cloud recordings"))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5000L),
                initialValue = CloudUiState.Loading
            )

    val cloudPhotosState: StateFlow<CloudUiState<List<CloudPhoto>>> =
        cloudSyncRepository.observeCloudPhotos(currentUserId)
            .map<List<CloudPhoto>, CloudUiState<List<CloudPhoto>>> { CloudUiState.Success(it) }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val rootError = firestoreError ?: error
                Log.w(TAG, "Error observing cloud photos", rootError)
                emit(CloudUiState.Error(rootError.message ?: "Failed to load cloud photos"))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5000L),
                initialValue = CloudUiState.Loading
            )

    private val allRecordings: StateFlow<List<RecordingWithCaptions>> = repository.allRecordings
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    private val allLocalPhotos: StateFlow<List<PhotoItemEntity>> = photoRepository.allPhotos
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    val pendingSyncCount: StateFlow<Int> = combine(allRecordings, allLocalPhotos) { recs, photos ->
        val pendingRecs = recs.count {
            it.recording.syncStatus == SyncStatus.PENDING_UPLOAD ||
                it.recording.syncStatus == SyncStatus.FAILED
        }
        val pendingPhotos = photos.count {
            it.syncStatus == SyncStatus.PENDING_UPLOAD ||
                it.syncStatus == SyncStatus.FAILED
        }
        pendingRecs + pendingPhotos
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = 0
    )

    val filteredRecordings: StateFlow<List<RecordingWithCaptions>> = combine(
        allRecordings,
        _searchQuery,
        _libraryFilter
    ) { list, query, filter ->
        val q = query.trim().lowercase()
        list.filter { item ->
            val matchesFilter = when (filter) {
                LibraryFilter.ALL -> true
                LibraryFilter.WHATSAPP -> item.recording.appSource == CallAppSource.WHATSAPP
                LibraryFilter.IMO -> item.recording.appSource == CallAppSource.IMO
                LibraryFilter.VOICE_NOTE -> item.recording.appSource == CallAppSource.VOICE_NOTE
            }
            val matchesQuery = if (q.isEmpty()) {
                true
            } else {
                item.recording.title.lowercase().contains(q) ||
                    item.recording.summary.lowercase().contains(q) ||
                    item.segments.any {
                        it.text.lowercase().contains(q) || it.translatedText.lowercase().contains(q)
                    }
            }
            matchesFilter && matchesQuery
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    init {
        viewModelScope.launch {
            val currentSettings = settingsRepository.settingsFlow.first()
            if (!CallRecordingBus.state.value.isProcessingFinalCaptions) {
                repository.recoverStuckProcessingRecordings()
            }
            val user = Firebase.auth.currentUser
            if (user != null && user.uid == currentUserId) {
                cloudSyncRepository.ensureUserProfile(
                    user = user,
                    webhookUrl = currentSettings.websiteWebhookUrl,
                    autoSyncEnabled = currentSettings.autoSyncWebsiteEnabled
                )
            }
            AlwaysOnGuardService.syncState(appContext, currentSettings.alwaysActiveGuardEnabled)
            // Automatically flush any queued offline recordings once online & keep 15m periodic guard
            CloudSyncWorker.enqueueWhenOnline(appContext)
            CloudSyncWorker.ensurePeriodicSync(appContext)
        }

        viewModelScope.launch {
            combine(liveCloudSession, _isListeningLive) { session, listening ->
                session to listening
            }.collect { (session, listening) ->
                if (!listening) {
                    liveAudioPlayer.stop()
                } else if (session != null && session.active) {
                    liveAudioPlayer.playSessionChunkIfNew(session)
                } else if (session != null && !session.active) {
                    _isListeningLive.value = false
                    liveAudioPlayer.stop()
                }
            }
        }
    }

    fun toggleLiveListen() {
        val next = !_isListeningLive.value
        if (!next) {
            liveAudioPlayer.stop()
        } else {
            liveAudioPlayer.resetCursor()
        }
        _isListeningLive.value = next
    }

    override fun onCleared() {
        liveAudioPlayer.stop()
        super.onCleared()
    }

    fun observeRecording(id: Long) = repository.observeRecording(id)

    fun updateSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun updateLibraryFilter(filter: LibraryFilter) {
        _libraryFilter.value = filter
    }

    fun setDefaultSource(source: CallAppSource) {
        viewModelScope.launch { settingsRepository.setDefaultSourceApp(source) }
    }

    fun setCaptureMode(mode: CaptureMode) {
        viewModelScope.launch { settingsRepository.setCaptureMode(mode) }
    }

    fun setCaptionLanguage(language: CaptionLanguage) {
        viewModelScope.launch { settingsRepository.setCaptionLanguage(language) }
    }

    fun setLiveChunkCaptionsEnabled(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setLiveChunkCaptionsEnabled(enabled) }
    }

    fun setAutoRecordCallsEnabled(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setAutoRecordCallsEnabled(enabled) }
    }

    fun setAlwaysActiveGuardEnabled(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setAlwaysActiveGuardEnabled(enabled)
            AlwaysOnGuardService.syncState(appContext, enabled)
        }
    }

    fun setAutoSyncWebsiteEnabled(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setAutoSyncWebsiteEnabled(enabled)
            val user = Firebase.auth.currentUser
            if (user != null && user.uid == currentUserId) {
                cloudSyncRepository.ensureUserProfile(
                    user = user,
                    webhookUrl = settings.value.websiteWebhookUrl,
                    autoSyncEnabled = enabled
                )
            }
        }
    }

    fun saveWebsiteWebhookUrl(url: String) {
        viewModelScope.launch {
            settingsRepository.setWebsiteWebhookUrl(url)
            val user = Firebase.auth.currentUser
            if (user != null && user.uid == currentUserId) {
                cloudSyncRepository.ensureUserProfile(
                    user = user,
                    webhookUrl = url,
                    autoSyncEnabled = settings.value.autoSyncWebsiteEnabled
                )
            }
            _syncActionMessage.value = "ওয়েবসাইট সিঙ্ক URL সংরক্ষণ করা হয়েছে"
        }
    }

    fun clearSyncMessage() {
        _syncActionMessage.value = null
    }

    fun clearLiveCompletedBanner() {
        CallRecordingBus.clearCompletedNotification()
    }

    fun clearImportState() {
        _importState.value = ImportUiState.Idle
    }

    fun syncAllPendingNow() {
        viewModelScope.launch {
            val pending = repository.getPendingSyncRecordings()
            val pendingPhotos = photoRepository.getPendingSyncPhotos()
            if (pending.isEmpty() && pendingPhotos.isEmpty()) {
                _syncActionMessage.value = "সব কল ও পিকচার ইতিমধ্যে ক্লাউড ও ওয়েবসাইটে সিঙ্ক করা আছে।"
                return@launch
            }
            val currentSettings = settings.value
            var synced = 0
            var failed = 0
            for (item in pending) {
                val res = cloudSyncRepository.syncRecordingToCloudAndWebsite(
                    item = item,
                    localRepository = repository,
                    webhookUrl = currentSettings.websiteWebhookUrl
                )
                if (res.isSuccess) synced++ else failed++
            }
            for (photo in pendingPhotos) {
                val res = cloudSyncRepository.syncPhotoToCloudAndWebsite(
                    photo = photo,
                    photoRepository = photoRepository,
                    webhookUrl = currentSettings.websiteWebhookUrl
                )
                if (res.isSuccess) synced++ else failed++
            }
            if (failed > 0) {
                CloudSyncWorker.enqueueWhenOnline(appContext)
                _syncActionMessage.value = "$synced টি সিঙ্ক হয়েছে; $failed টি অফলাইনে কিউতে রাখা হয়েছে।"
            } else {
                _syncActionMessage.value = "$synced টি আইটেম সফলভাবে ওয়েবসাইট ও ক্লাউডে পাঠানো হয়েছে।"
            }
        }
    }

    fun sendPhotosFromUris(
        uris: List<Uri>,
        source: CallAppSource = CallAppSource.OTHER,
        caption: String = ""
    ) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            _isUploadingPhotos.value = true
            try {
                val currentSettings = settings.value
                var uploaded = 0
                var queued = 0
                for (uri in uris) {
                    runCatching {
                        val prepared = PhotoUtils.importAndCompressUri(appContext, uri)
                        val entity = PhotoItemEntity(
                            title = prepared.title,
                            appSource = source,
                            localFilePath = prepared.file.absolutePath,
                            mimeType = prepared.mimeType,
                            width = prepared.width,
                            height = prepared.height,
                            caption = caption.trim().take(1000),
                            syncStatus = SyncStatus.PENDING_UPLOAD,
                            ownerUid = currentUserId
                        )
                        val rowId = photoRepository.insertPhoto(entity)
                        val saved = entity.copy(id = rowId)
                        if (currentSettings.autoSyncWebsiteEnabled) {
                            val res = cloudSyncRepository.syncPhotoToCloudAndWebsite(
                                photo = saved,
                                photoRepository = photoRepository,
                                webhookUrl = currentSettings.websiteWebhookUrl
                            )
                            if (res.isSuccess) uploaded++ else queued++
                        } else {
                            queued++
                        }
                    }.onFailure { err ->
                        Log.e(TAG, "Failed importing shared photo uri: $uri", err)
                    }
                }

                if (queued > 0) {
                    CloudSyncWorker.enqueueWhenOnline(appContext)
                    _syncActionMessage.value = if (uploaded > 0) {
                        "$uploaded টি পিকচার ওয়েবসাইটে পাঠানো হয়েছে; $queued টি অনলাইনে পাঠানো হবে।"
                    } else {
                        "$queued টি পিকচার কিউতে সেভ হয়েছে—অনলাইন হলেই ওয়েবসাইটে চলে যাবে।"
                    }
                } else if (uploaded > 0) {
                    _syncActionMessage.value = "$uploaded টি পিকচার সফলভাবে ওয়েবসাইট ও অ্যাকাউন্টে পাঠানো হয়েছে।"
                }
            } finally {
                _isUploadingPhotos.value = false
            }
        }
    }

    fun deleteCloudPhoto(cloudPhoto: CloudPhoto) {
        viewModelScope.launch {
            val res = cloudSyncRepository.deleteCloudPhoto(currentUserId, cloudPhoto.id)
            if (res.isSuccess) {
                _syncActionMessage.value = "পিকচারটি অ্যাকাউন্ট থেকে মুছে ফেলা হয়েছে।"
            } else {
                _syncActionMessage.value = "পিকচারটি মুছতে সমস্যা হয়েছে।"
            }
        }
    }

    fun syncSingleRecording(recordingId: Long) {
        viewModelScope.launch {
            val item = repository.getRecording(recordingId) ?: return@launch
            val res = cloudSyncRepository.syncRecordingToCloudAndWebsite(
                item = item,
                localRepository = repository,
                webhookUrl = settings.value.websiteWebhookUrl
            )
            if (res.isSuccess) {
                _syncActionMessage.value = "কলটি ক্লাউড ও ওয়েবসাইটে পাঠানো হয়েছে।"
            } else {
                CloudSyncWorker.enqueueWhenOnline(appContext)
                _syncActionMessage.value = "অফলাইন/ত্রুটির কারণে কিউতে রাখা হয়েছে—অনলাইন হলেই অটো যাবে।"
            }
        }
    }

    fun openCloudRecording(
        cloudRecording: CloudRecording,
        onReadyLocalId: (Long) -> Unit,
        onError: (String) -> Unit
    ) {
        if (_downloadingCloudIds.value.contains(cloudRecording.id)) return
        viewModelScope.launch {
            _downloadingCloudIds.value = _downloadingCloudIds.value + cloudRecording.id
            try {
                val dir = File(appContext.filesDir, "recordings")
                val res = cloudSyncRepository.materializeCloudRecordingLocally(
                    cloud = cloudRecording,
                    localRepository = repository,
                    recordingsDir = dir
                )
                res.onSuccess { localId ->
                    onReadyLocalId(localId)
                }.onFailure { err ->
                    onError(err.localizedMessage ?: "Failed to load cloud recording.")
                }
            } finally {
                _downloadingCloudIds.value = _downloadingCloudIds.value - cloudRecording.id
            }
        }
    }

    fun startRecording(
        source: CallAppSource,
        mode: CaptureMode,
        projectionResultCode: Int? = null,
        projectionData: Intent? = null
    ) {
        val currentSettings = settings.value
        val intent = Intent(appContext, CallCaptionService::class.java).apply {
            action = CallCaptionService.ACTION_START
            putExtra(CallCaptionService.EXTRA_SOURCE, source.name)
            putExtra(CallCaptionService.EXTRA_MODE, mode.name)
            putExtra(CallCaptionService.EXTRA_LANGUAGE, currentSettings.captionLanguage.name)
            putExtra(CallCaptionService.EXTRA_LIVE_CHUNKS, currentSettings.liveChunkCaptionsEnabled)
            if (projectionResultCode != null && projectionData != null) {
                putExtra(CallCaptionService.EXTRA_PROJECTION_RESULT_CODE, projectionResultCode)
                putExtra(CallCaptionService.EXTRA_PROJECTION_DATA, projectionData)
            }
        }
        ContextCompat.startForegroundService(appContext, intent)
    }

    fun stopRecording() {
        val intent = Intent(appContext, CallCaptionService::class.java).apply {
            action = CallCaptionService.ACTION_STOP
        }
        appContext.startService(intent)
    }

    fun importAudioAndCaption(uri: Uri) {
        viewModelScope.launch {
            val currentSettings = settings.value
            val displayName = resolveFileName(uri) ?: "Voice Note"
            _importState.value = ImportUiState.Processing(displayName)

            try {
                val (copiedFile, mimeType, durationMs) = withContext(Dispatchers.IO) {
                    val mime = appContext.contentResolver.getType(uri) ?: guessMimeFromName(displayName)
                    val ext = extensionForMime(mime, displayName)
                    val recordingsDir = File(appContext.filesDir, "recordings").apply { mkdirs() }
                    val target = File(recordingsDir, "import_${System.currentTimeMillis()}.$ext")
                    appContext.contentResolver.openInputStream(uri)?.use { input ->
                        FileOutputStream(target).use { output ->
                            input.copyTo(output)
                        }
                    } ?: throw IllegalStateException("Could not open selected audio file.")

                    val duration = extractDurationMs(target.absolutePath)
                    Triple(target, mime, duration)
                }

                val initialEntity = CallRecordingEntity(
                    title = displayName.substringBeforeLast('.').ifBlank { "Imported Voice Note" },
                    appSource = CallAppSource.VOICE_NOTE,
                    audioFilePath = copiedFile.absolutePath,
                    mimeType = mimeType,
                    durationMs = durationMs,
                    captionStatus = CaptionStatus.PROCESSING,
                    syncStatus = SyncStatus.PENDING_UPLOAD,
                    ownerUid = currentUserId
                )
                val recordingId = repository.createRecording(initialEntity)

                val result = aiEngine.transcribeFullAudio(
                    audioFile = copiedFile,
                    mimeType = mimeType,
                    sourceLabel = CallAppSource.VOICE_NOTE.displayLabel,
                    language = currentSettings.captionLanguage
                )

                val segments = result.segments.mapIndexed { index, seg ->
                    CaptionSegmentEntity(
                        recordingId = recordingId,
                        startMs = seg.startMs,
                        endMs = seg.endMs,
                        speaker = seg.speaker,
                        text = seg.text,
                        translatedText = seg.translatedText,
                        sortOrder = index
                    )
                }
                repository.replaceCaptions(recordingId, segments)
                repository.updateRecording(
                    initialEntity.copy(
                        id = recordingId,
                        title = result.title,
                        languageDetected = result.languageDetected,
                        summary = result.summary,
                        captionStatus = CaptionStatus.COMPLETED
                    )
                )

                if (currentSettings.autoSyncWebsiteEnabled) {
                    val savedItem = repository.getRecording(recordingId)
                    if (savedItem != null) {
                        val syncRes = cloudSyncRepository.syncRecordingToCloudAndWebsite(
                            item = savedItem,
                            localRepository = repository,
                            webhookUrl = currentSettings.websiteWebhookUrl
                        )
                        if (syncRes.isFailure) {
                            CloudSyncWorker.enqueueWhenOnline(appContext)
                        }
                    }
                }

                _importState.value = ImportUiState.Completed(recordingId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Import & caption failed", e)
                _importState.value = ImportUiState.Error(
                    e.localizedMessage ?: "Failed to caption imported audio."
                )
            }
        }
    }

    fun recaptionRecording(recordingId: Long) {
        if (_recaptioningIds.value.contains(recordingId)) return
        viewModelScope.launch {
            _recaptioningIds.value = _recaptioningIds.value + recordingId
            try {
                val existing = repository.getRecording(recordingId) ?: return@launch
                val rec = existing.recording
                repository.updateRecording(
                    rec.copy(captionStatus = CaptionStatus.PROCESSING, errorMessage = null)
                )
                val result = aiEngine.transcribeFullAudio(
                    audioFile = File(rec.audioFilePath),
                    mimeType = rec.mimeType,
                    sourceLabel = rec.appSource.displayLabel,
                    language = settings.value.captionLanguage
                )
                val segments = result.segments.mapIndexed { index, seg ->
                    CaptionSegmentEntity(
                        recordingId = recordingId,
                        startMs = seg.startMs,
                        endMs = seg.endMs,
                        speaker = seg.speaker,
                        text = seg.text,
                        translatedText = seg.translatedText,
                        sortOrder = index
                    )
                }
                repository.replaceCaptions(recordingId, segments)
                repository.updateRecording(
                    rec.copy(
                        title = result.title,
                        languageDetected = result.languageDetected,
                        summary = result.summary,
                        captionStatus = CaptionStatus.COMPLETED,
                        errorMessage = null,
                        syncStatus = SyncStatus.PENDING_UPLOAD
                    )
                )
                if (settings.value.autoSyncWebsiteEnabled) {
                    val updated = repository.getRecording(recordingId)
                    if (updated != null) {
                        val syncRes = cloudSyncRepository.syncRecordingToCloudAndWebsite(
                            item = updated,
                            localRepository = repository,
                            webhookUrl = settings.value.websiteWebhookUrl
                        )
                        if (syncRes.isFailure) {
                            CloudSyncWorker.enqueueWhenOnline(appContext)
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Re-caption failed", e)
                val current = repository.getRecording(recordingId)?.recording
                if (current != null) {
                    repository.updateRecording(
                        current.copy(
                            captionStatus = CaptionStatus.FAILED,
                            errorMessage = e.localizedMessage ?: "AI captioning failed."
                        )
                    )
                }
            } finally {
                _recaptioningIds.value = _recaptioningIds.value - recordingId
            }
        }
    }

    fun deleteRecording(recording: CallRecordingEntity) {
        viewModelScope.launch {
            if (recording.cloudDocId.isNotBlank()) {
                cloudSyncRepository.deleteCloudRecording(currentUserId, recording.cloudDocId)
            }
            repository.deleteRecording(recording)
        }
    }

    fun formatPlainTranscript(item: RecordingWithCaptions): String =
        repository.formatPlainTranscript(item)

    fun formatSrtSubtitles(item: RecordingWithCaptions): String =
        repository.formatSrtSubtitles(item)

    private fun resolveFileName(uri: Uri): String? {
        return runCatching {
            appContext.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (idx >= 0) cursor.getString(idx) else null
                    } else null
                }
        }.getOrNull()
    }

    private fun extractDurationMs(path: String): Long {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(path)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
        } catch (_: Exception) {
            0L
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun guessMimeFromName(name: String): String {
        return when (name.substringAfterLast('.', "").lowercase()) {
            "wav" -> "audio/wav"
            "mp3" -> "audio/mpeg"
            "m4a", "aac" -> "audio/mp4"
            "ogg", "opus" -> "audio/ogg"
            "flac" -> "audio/flac"
            else -> "audio/mpeg"
        }
    }

    private fun extensionForMime(mime: String, name: String): String {
        val fromName = name.substringAfterLast('.', "").lowercase()
        if (fromName.length in 2..5 && fromName.all { it.isLetterOrDigit() }) {
            return fromName
        }
        return when {
            "wav" in mime -> "wav"
            "ogg" in mime || "opus" in mime -> "ogg"
            "mp4" in mime || "m4a" in mime || "aac" in mime -> "m4a"
            "flac" in mime -> "flac"
            else -> "mp3"
        }
    }
}
