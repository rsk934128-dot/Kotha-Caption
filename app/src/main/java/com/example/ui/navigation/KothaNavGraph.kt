package com.example.ui.navigation

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CloudDone
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.R
import com.example.ui.components.PipLiveCaptionOverlay
import com.example.ui.screens.CloudAccountScreen
import com.example.ui.screens.DetailScreen
import com.example.ui.screens.LibraryScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.StudioScreen
import com.example.viewmodel.KothaViewModel
import kotlinx.coroutines.launch

object KothaRoutes {
    const val STUDIO = "studio"
    const val LIBRARY = "library"
    const val CLOUD = "cloud"
    const val SETTINGS = "settings"
    const val DETAIL = "detail/{recordingId}"

    fun detail(recordingId: Long) = "detail/$recordingId"
}

private data class NavTab(
    val route: String,
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
)

private val TopTabs = listOf(
    NavTab(
        route = KothaRoutes.STUDIO,
        labelRes = R.string.nav_studio,
        selectedIcon = Icons.Rounded.Mic,
        unselectedIcon = Icons.Outlined.Mic,
        testTag = "nav_tab_studio"
    ),
    NavTab(
        route = KothaRoutes.LIBRARY,
        labelRes = R.string.nav_library,
        selectedIcon = Icons.Rounded.LibraryMusic,
        unselectedIcon = Icons.Outlined.LibraryMusic,
        testTag = "nav_tab_library"
    ),
    NavTab(
        route = KothaRoutes.CLOUD,
        labelRes = R.string.nav_cloud,
        selectedIcon = Icons.Rounded.CloudDone,
        unselectedIcon = Icons.Outlined.CloudDone,
        testTag = "nav_tab_cloud"
    ),
    NavTab(
        route = KothaRoutes.SETTINGS,
        labelRes = R.string.nav_settings,
        selectedIcon = Icons.Rounded.Settings,
        unselectedIcon = Icons.Outlined.Settings,
        testTag = "nav_tab_settings"
    )
)

@Composable
fun KothaCaptionApp(
    viewModel: KothaViewModel,
    userEmail: String,
    userName: String,
    isInPictureInPicture: Boolean,
    onEnterPipMode: () -> Unit,
    onSignOut: () -> Unit
) {
    val liveState by viewModel.liveState.collectAsStateWithLifecycle()

    if (isInPictureInPicture) {
        PipLiveCaptionOverlay(liveState = liveState)
        return
    }

    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val recordings by viewModel.filteredRecordings.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val libraryFilter by viewModel.libraryFilter.collectAsStateWithLifecycle()
    val importState by viewModel.importState.collectAsStateWithLifecycle()
    val recaptioningIds by viewModel.recaptioningIds.collectAsStateWithLifecycle()
    val pendingSyncCount by viewModel.pendingSyncCount.collectAsStateWithLifecycle()
    val cloudRecordingsState by viewModel.cloudRecordingsState.collectAsStateWithLifecycle()
    val cloudPhotosState by viewModel.cloudPhotosState.collectAsStateWithLifecycle()
    val liveCloudSession by viewModel.liveCloudSession.collectAsStateWithLifecycle()
    val isListeningLive by viewModel.isListeningLive.collectAsStateWithLifecycle()
    val downloadingCloudIds by viewModel.downloadingCloudIds.collectAsStateWithLifecycle()
    val isUploadingPhotos by viewModel.isUploadingPhotos.collectAsStateWithLifecycle()
    val syncActionMessage by viewModel.syncActionMessage.collectAsStateWithLifecycle()

    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    val showTopLevelNav = currentRoute in TopTabs.map { it.route }

    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val showMessage: (String) -> Unit = { msg ->
        scope.launch { snackbarHostState.showSnackbar(msg) }
    }

    LaunchedEffect(syncActionMessage) {
        val msg = syncActionMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearSyncMessage()
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp

        Scaffold(
            modifier = Modifier.fillMaxSize(),
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            bottomBar = {
                if (showTopLevelNav && !useRail) {
                    NavigationBar(
                        containerColor = MaterialTheme.colorScheme.surface
                    ) {
                        TopTabs.forEach { tab ->
                            val selected = currentRoute == tab.route
                            NavigationBarItem(
                                selected = selected,
                                onClick = {
                                    navController.navigate(tab.route) {
                                        popUpTo(KothaRoutes.STUDIO) { saveState = true }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                },
                                icon = {
                                    TabIconWithBadge(
                                        tab = tab,
                                        selected = selected,
                                        pendingSyncCount = pendingSyncCount
                                    )
                                },
                                label = { Text(stringResource(tab.labelRes)) },
                                modifier = Modifier.testTag(tab.testTag)
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (showTopLevelNav && useRail) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surface
                    ) {
                        TopTabs.forEach { tab ->
                            val selected = currentRoute == tab.route
                            NavigationRailItem(
                                selected = selected,
                                onClick = {
                                    navController.navigate(tab.route) {
                                        popUpTo(KothaRoutes.STUDIO) { saveState = true }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                },
                                icon = {
                                    TabIconWithBadge(
                                        tab = tab,
                                        selected = selected,
                                        pendingSyncCount = pendingSyncCount
                                    )
                                },
                                label = { Text(stringResource(tab.labelRes)) },
                                modifier = Modifier.testTag(tab.testTag)
                            )
                        }
                    }
                }

                NavHost(
                    navController = navController,
                    startDestination = KothaRoutes.STUDIO,
                    modifier = Modifier.weight(1f)
                ) {
                    composable(KothaRoutes.STUDIO) {
                        StudioScreen(
                            settings = settings,
                            liveState = liveState,
                            importState = importState,
                            isUploadingPhotos = isUploadingPhotos,
                            onSelectSource = viewModel::setDefaultSource,
                            onSelectMode = viewModel::setCaptureMode,
                            onStartRecording = { source, mode, code, data ->
                                viewModel.startRecording(source, mode, code, data)
                            },
                            onStopRecording = viewModel::stopRecording,
                            onImportAudioUri = viewModel::importAudioAndCaption,
                            onSendPhotos = viewModel::sendPhotosFromUris,
                            onClearImportState = viewModel::clearImportState,
                            onClearCompletedBanner = viewModel::clearLiveCompletedBanner,
                            onOpenRecordingDetail = { recId ->
                                navController.navigate(KothaRoutes.detail(recId))
                            },
                            onEnterPipMode = onEnterPipMode,
                            onOpenSettings = {
                                navController.navigate(KothaRoutes.SETTINGS) {
                                    popUpTo(KothaRoutes.STUDIO) { saveState = true }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            onShowMessage = showMessage
                        )
                    }

                    composable(KothaRoutes.LIBRARY) {
                        LibraryScreen(
                            recordings = recordings,
                            searchQuery = searchQuery,
                            activeFilter = libraryFilter,
                            onSearchQueryChange = viewModel::updateSearchQuery,
                            onFilterChange = viewModel::updateLibraryFilter,
                            onOpenDetail = { recId ->
                                navController.navigate(KothaRoutes.detail(recId))
                            },
                            onSyncRecording = viewModel::syncSingleRecording,
                            onDeleteRecording = viewModel::deleteRecording
                        )
                    }

                    composable(KothaRoutes.CLOUD) {
                        CloudAccountScreen(
                            userEmail = userEmail,
                            userName = userName,
                            pendingSyncCount = pendingSyncCount,
                            settings = settings,
                            cloudState = cloudRecordingsState,
                            cloudPhotosState = cloudPhotosState,
                            liveCloudSession = liveCloudSession,
                            isListeningLive = isListeningLive,
                            downloadingCloudIds = downloadingCloudIds,
                            isUploadingPhotos = isUploadingPhotos,
                            onSyncNow = viewModel::syncAllPendingNow,
                            onOpenCloudRecording = { cloudRec ->
                                viewModel.openCloudRecording(
                                    cloudRecording = cloudRec,
                                    onReadyLocalId = { localId ->
                                        navController.navigate(KothaRoutes.detail(localId))
                                    },
                                    onError = showMessage
                                )
                            },
                            onToggleLiveListen = viewModel::toggleLiveListen,
                            onSendPhotos = { uris ->
                                viewModel.sendPhotosFromUris(uris, settings.defaultSourceApp, "")
                            },
                            onDeleteCloudPhoto = viewModel::deleteCloudPhoto,
                            onSignOut = onSignOut
                        )
                    }

                    composable(KothaRoutes.SETTINGS) {
                        SettingsScreen(
                            settings = settings,
                            onSelectLanguage = viewModel::setCaptionLanguage,
                            onToggleLiveChunks = viewModel::setLiveChunkCaptionsEnabled,
                            onToggleAutoRecordCalls = viewModel::setAutoRecordCallsEnabled,
                            onToggleAlwaysActiveGuard = viewModel::setAlwaysActiveGuardEnabled,
                            onToggleAutoSyncWebsite = viewModel::setAutoSyncWebsiteEnabled,
                            onSaveWebhookUrl = viewModel::saveWebsiteWebhookUrl
                        )
                    }

                    composable(
                        route = KothaRoutes.DETAIL,
                        arguments = listOf(navArgument("recordingId") { type = NavType.LongType })
                    ) { entry ->
                        val recordingId = entry.arguments?.getLong("recordingId") ?: -1L
                        val item by viewModel.observeRecording(recordingId)
                            .collectAsStateWithLifecycle(initialValue = null)

                        DetailScreen(
                            item = item,
                            isRecaptioning = recaptioningIds.contains(recordingId),
                            formatPlainText = viewModel::formatPlainTranscript,
                            formatSrt = viewModel::formatSrtSubtitles,
                            onRecaption = viewModel::recaptionRecording,
                            onSyncRecording = viewModel::syncSingleRecording,
                            onBack = { navController.popBackStack() },
                            onShowMessage = showMessage
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TabIconWithBadge(
    tab: NavTab,
    selected: Boolean,
    pendingSyncCount: Int
) {
    if (tab.route == KothaRoutes.CLOUD && pendingSyncCount > 0) {
        BadgedBox(
            badge = {
                Badge {
                    Text(pendingSyncCount.toString())
                }
            }
        ) {
            Icon(
                imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                contentDescription = stringResource(tab.labelRes)
            )
        }
    } else {
        Icon(
            imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
            contentDescription = stringResource(tab.labelRes)
        )
    }
}
