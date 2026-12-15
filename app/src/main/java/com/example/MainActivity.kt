package com.example

import android.app.PictureInPictureParams
import android.content.Intent
import android.content.res.Configuration
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.util.Rational
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.ai.configureAppCheck
import com.example.audio.CallRecordingBus
import com.example.cloud.CloudSyncRepository
import com.example.data.CallAppSource
import com.example.data.PhotoRepository
import com.example.data.RecordingRepository
import com.example.data.UserSettingsRepository
import com.example.ui.navigation.KothaCaptionApp
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.signOutAccount
import com.example.ui.theme.KothaCaptionTheme
import com.example.viewmodel.KothaViewModel
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore

class MainActivity : ComponentActivity() {

    private var isInPipState by mutableStateOf(false)
    private var pendingSharedPhotos by mutableStateOf<Pair<List<Uri>, String>?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // STEP 1: Configure App Check with launch intent before any UI or Firebase operations
        configureAppCheck(this, intent)
        runCatching { extractSharedPhotos(intent) }

        enableEdgeToEdge()

        setContent {
            val firebaseReady = remember {
                runCatching {
                    if (FirebaseApp.getApps(this).isEmpty()) {
                        FirebaseApp.initializeApp(this)
                    }
                    FirebaseApp.getApps(this).isNotEmpty()
                }.getOrDefault(false)
            }

            KothaCaptionTheme {
                Surface(
                    color = MaterialTheme.colorScheme.background,
                    modifier = if (isInPipState) {
                        Modifier
                    } else {
                        Modifier.windowInsetsPadding(WindowInsets.safeDrawing)
                    }
                ) {
                    if (!firebaseReady) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(24.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text(
                                    text = "Firebase কনফিগারেশন পাওয়া যায়নি",
                                    style = MaterialTheme.typography.titleLarge,
                                    color = MaterialTheme.colorScheme.onBackground,
                                    textAlign = TextAlign.Center
                                )
                                Text(
                                    text = "এই APK-তে google-services.json যুক্ত নেই। GitHub Secrets-এ GOOGLE_SERVICES_JSON এবং DEBUG_KEYSTORE_BASE64 যোগ করে পুনরায় APK তৈরি করুন অথবা AI Studio থেকে APK ডাউনলোড করুন।",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    } else {
                        val auth = remember { Firebase.auth }
                        var currentUser by remember { mutableStateOf<FirebaseUser?>(auth.currentUser) }

                        DisposableEffect(auth) {
                            val listener = FirebaseAuth.AuthStateListener { firebaseAuth ->
                                currentUser = firebaseAuth.currentUser
                            }
                            auth.addAuthStateListener(listener)
                            onDispose {
                                auth.removeAuthStateListener(listener)
                            }
                        }

                        val user = currentUser
                        if (user == null) {
                            AuthScreen(
                                onAuthSuccess = {
                                    currentUser = auth.currentUser
                                }
                            )
                        } else {
                        val context = LocalContext.current
                        val scope = rememberCoroutineScope()
                        val credentialManager = remember(context) { CredentialManager.create(context) }

                        key(user.uid) {
                            val kothaViewModel: KothaViewModel = viewModel(
                                key = user.uid,
                                factory = viewModelFactory {
                                    initializer {
                                        val app = this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY]
                                            ?: application
                                        val db = FirebaseFirestore.getInstance(
                                            app.getString(R.string.firestore_database_id)
                                        )
                                        KothaViewModel(
                                            appContext = app,
                                            repository = RecordingRepository(app),
                                            photoRepository = PhotoRepository(app),
                                            settingsRepository = UserSettingsRepository(app),
                                            cloudSyncRepository = CloudSyncRepository(db, auth),
                                            currentUserId = user.uid
                                        )
                                    }
                                }
                            )

                            val incoming = pendingSharedPhotos
                            LaunchedEffect(incoming, user.uid) {
                                if (incoming != null && incoming.first.isNotEmpty()) {
                                    kothaViewModel.sendPhotosFromUris(
                                        uris = incoming.first,
                                        source = CallAppSource.OTHER,
                                        caption = incoming.second
                                    )
                                    pendingSharedPhotos = null
                                }
                            }

                            KothaCaptionApp(
                                viewModel = kothaViewModel,
                                userEmail = user.email.orEmpty(),
                                userName = user.displayName.orEmpty(),
                                isInPictureInPicture = isInPipState,
                                onEnterPipMode = { triggerPictureInPicture() },
                                onSignOut = {
                                    signOutAccount(
                                        credentialManager = credentialManager,
                                        scope = scope
                                    )
                                }
                            )
                        }
                        }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        runCatching { extractSharedPhotos(intent) }
    }

    private fun extractSharedPhotos(intent: Intent?) {
        if (intent == null) return
        val type = intent.type.orEmpty()
        if (!type.startsWith("image/")) return

        val caption = intent.getStringExtra(Intent.EXTRA_TEXT).orEmpty()
        val uris = when (intent.action) {
            Intent.ACTION_SEND -> {
                val uri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(Intent.EXTRA_STREAM)
                }
                listOfNotNull(uri)
            }
            Intent.ACTION_SEND_MULTIPLE -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java).orEmpty()
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM).orEmpty()
                }
            }
            else -> emptyList()
        }
        if (uris.isNotEmpty()) {
            pendingSharedPhotos = uris to caption
        }
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (CallRecordingBus.state.value.isRecording) {
            triggerPictureInPicture()
        }
    }

    override fun onPictureInPictureModeChanged(
        isInPictureInPictureMode: Boolean,
        newConfig: Configuration
    ) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        isInPipState = isInPictureInPictureMode
    }

    private fun triggerPictureInPicture() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val params = PictureInPictureParams.Builder()
                .setAspectRatio(Rational(16, 9))
                .build()
            runCatching { enterPictureInPictureMode(params) }
        }
    }
}
