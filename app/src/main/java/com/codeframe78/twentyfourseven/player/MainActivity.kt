package com.codeframe78.twentyfourseven.player

import android.Manifest
import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.view.animation.PathInterpolator
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import androidx.compose.ui.graphics.toArgb
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.codeframe78.twentyfourseven.player.ui.theme.stationPalette
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ApplicationInfo
import android.net.Uri
import android.os.Build
import com.codeframe78.twentyfourseven.player.ui.requestingNotificationPermission
import com.codeframe78.twentyfourseven.player.data.areChatMentionNotificationsBlocked
import android.provider.Settings
import android.os.Bundle
import android.os.SystemClock
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.browser.customtabs.CustomTabsIntent
import androidx.core.content.pm.PackageInfoCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.mediarouter.app.SystemOutputSwitcherDialogController
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.codeframe78.twentyfourseven.player.domain.StationPageTrustPolicy
import com.codeframe78.twentyfourseven.player.domain.StationId
import com.codeframe78.twentyfourseven.player.shortcuts.StationShortcuts
import com.codeframe78.twentyfourseven.player.domain.toSupportedStationIdOrNull
import com.codeframe78.twentyfourseven.player.domain.PlayerEmailDraft
import com.codeframe78.twentyfourseven.player.domain.feedbackEmailDraft
import com.codeframe78.twentyfourseven.player.domain.StationPageKind
import com.codeframe78.twentyfourseven.player.domain.stationContactEmailDraft
import com.codeframe78.twentyfourseven.player.data.AndroidCommunityNotificationRepository
import com.codeframe78.twentyfourseven.player.ui.AppGuideDialog
import com.codeframe78.twentyfourseven.player.ui.DoubleBackExitGate
import com.codeframe78.twentyfourseven.player.ui.AudioOutputActions
import com.codeframe78.twentyfourseven.player.ui.DiagnosticActions
import com.codeframe78.twentyfourseven.player.ui.DiagnosticEnvironment
import com.codeframe78.twentyfourseven.player.ui.DiagnosticUi
import com.codeframe78.twentyfourseven.player.ui.FeedbackActions
import com.codeframe78.twentyfourseven.player.ui.FeedbackUi
import com.codeframe78.twentyfourseven.player.ui.MainDestination
import com.codeframe78.twentyfourseven.player.ui.MainViewModel
import com.codeframe78.twentyfourseven.player.ui.RadioApp
import com.codeframe78.twentyfourseven.player.ui.PrivateMessageActions
import com.codeframe78.twentyfourseven.player.ui.AlbumActions
import com.codeframe78.twentyfourseven.player.ui.StationExtrasActions
import com.codeframe78.twentyfourseven.player.ui.SleepTimerActions
import com.codeframe78.twentyfourseven.player.ui.TrackActions
import com.codeframe78.twentyfourseven.player.ui.theme.TwentyFourSevenTheme
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import java.time.Instant

class MainActivity : AppCompatActivity() {
    private var audioOutputRefreshJob: Job? = null
    private val requestedChatStationId = MutableStateFlow<String?>(null)
    /** A launcher shortcut was used on the running app; it asks for its station, so a mention's chat is left. */
    private val stationShortcutOpened = MutableStateFlow(false)
    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { }

    private fun requestNotificationPermissionIfMissing() {
        if (
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        val splash = installSplashScreen()
        super.onCreate(savedInstanceState)
        // The launch screen stays until the station list and the remembered station are back, so the first frame
        // the listener sees is their station rather than an empty player.
        var stationRestored = false
        var restoredStation: StationId? = null
        splash.setKeepOnScreenCondition { !stationRestored }
        splash.setOnExitAnimationListener { view ->
            // The mark hands over to the station: its signal takes the station's colour while it shrinks toward the
            // station logo in the top bar, and the launch screen fades to reveal the Player underneath.
            val stationAccent = stationPalette(restoredStation).accent.toArgb()
            // A launch from a shortcut or a notification can show the launch screen without its icon; the
            // library then throws on iconView instead of returning null.
            val icon = runCatching { view.iconView }.getOrNull()
            if (icon != null) {
                val density = resources.displayMetrics.density
                val statusBarTop = ViewCompat.getRootWindowInsets(view.view)
                    ?.getInsets(WindowInsetsCompat.Type.statusBars())?.top ?: 0
                val targetCenterX = SPLASH_HANDOFF_LOGO_CENTER_X_DP * density
                val targetCenterY = statusBarTop + SPLASH_HANDOFF_LOGO_CENTER_Y_DP * density
                val iconCenterX = icon.left + icon.width / 2f
                val iconCenterY = icon.top + icon.height / 2f
                // Android 12 and later draw an animated launch icon on a SurfaceView, which cannot be tinted, so the
                // hand-off runs on a plain ImageView of the finished mark laid exactly over the system icon.
                val host = view.view as? ViewGroup
                val mark: View = if (host != null) {
                    ImageView(this).apply {
                        setImageResource(R.drawable.splash_icon)
                        scaleType = ImageView.ScaleType.FIT_CENTER
                        host.addView(
                            this,
                            FrameLayout.LayoutParams(icon.width, icon.height).apply {
                                leftMargin = icon.left
                                topMargin = icon.top
                            },
                        )
                        icon.visibility = View.INVISIBLE
                        val signal = getColor(R.color.splash_accent)
                        ValueAnimator.ofFloat(0f, 1f).apply {
                            duration = SPLASH_EXIT_MILLIS
                            addUpdateListener { animator ->
                                colorFilter = splashSignalFilter(signal, stationAccent, animator.animatedFraction)
                            }
                        }.start()
                    }
                } else {
                    icon
                }
                mark.animate()
                    .translationX(targetCenterX - iconCenterX)
                    .translationY(targetCenterY - iconCenterY)
                    .scaleX(SPLASH_HANDOFF_SCALE)
                    .scaleY(SPLASH_HANDOFF_SCALE)
                    .setInterpolator(PathInterpolator(0.4f, 0f, 0.2f, 1f))
                    .setDuration(SPLASH_EXIT_MILLIS)
                    .start()
                // A second animate() call returns the same animator, so the fade needs its own to keep its timing.
                ObjectAnimator.ofFloat(mark, View.ALPHA, 1f, 0f).apply {
                    startDelay = SPLASH_EXIT_MILLIS - SPLASH_HANDOFF_FADE_MILLIS
                    duration = SPLASH_HANDOFF_FADE_MILLIS
                }.start()
            }
            view.view.animate()
                .alpha(0f)
                .setDuration(SPLASH_EXIT_MILLIS)
                .withEndAction { view.remove() }
                .start()
        }
        // A recreated Activity still holds the launching intent; its chat destination was already applied.
        if (savedInstanceState == null) {
            requestedChatStationId.value = intent.chatStationId()
            intent.shortcutStation()?.let(::openShortcutStation)
        }
        enableEdgeToEdge()
        val container = (application as RadioApplication).appContainer
        setContent {
            val viewModel: MainViewModel = viewModel(
                factory = MainViewModel.Factory(
                    container.stationRepository,
                    container.playbackController,
                    container.nowPlayingRepository,
                    container.queueRepository,
                    container.authRepository,
                    container.chatRepository,
                    container.songRequestRepository,
                    container.favoriteTracksRepository,
                    container.listenerActivityRepository,
                    container.communitySafetyRepository,
                    container.communityNotificationRepository,
                    container.trackActionsRepository,
                    container.privateMessagesRepository,
                    container.stationExtrasRepository,
                    container.nowPlayingDetailsRepository,
                ),
            )
            val state = viewModel.uiState.collectAsStateWithLifecycle().value
            (state.otherSelectedStation ?: state.selectedStation)?.let { station ->
                restoredStation = station.id
                stationRestored = true
            }
            // Returning to the app is a moment to learn about new private messages.
            LifecycleEventEffect(Lifecycle.Event.ON_START) { viewModel.refreshUnreadPrivateMessages() }
            // A force stop, or a start Android refused, leaves the closed-app monitor stopped though it is on.
            LifecycleEventEffect(Lifecycle.Event.ON_START) { viewModel.reconcileChatMonitor() }
            val chatStationId = requestedChatStationId.collectAsStateWithLifecycle().value
            val appGuideState = container.appGuideRepository.state.collectAsStateWithLifecycle().value
            var manualGuideOpen by rememberSaveable { mutableStateOf(false) }
            val showAppGuide = manualGuideOpen || appGuideState.shouldShowAutomatically
            var showExitConfirmation by remember { mutableStateOf(false) }
            LaunchedEffect(chatStationId) {
                val stationId = chatStationId?.toSupportedStationIdOrNull() ?: return@LaunchedEffect
                // Only the chat changes: the selected station and whatever is playing are left as they are.
                viewModel.openStationChat(stationId)
                manualGuideOpen = false
                showExitConfirmation = false
                requestedChatStationId.value = null
            }
            val shortcutOpened = stationShortcutOpened.collectAsStateWithLifecycle().value
            LaunchedEffect(shortcutOpened) {
                if (!shortcutOpened) return@LaunchedEffect
                viewModel.showSelectedStationChat()
                stationShortcutOpened.value = false
            }
            val reportEmailDraft = state.abuseReport.emailDraft
            LaunchedEffect(reportEmailDraft) {
                reportEmailDraft?.let { draft ->
                    viewModel.reportEmailComposerResult(
                        openEmailComposer(draft),
                    )
                }
            }
            // Re-read on every return: the permission dialog and the system settings both pause the activity.
            var chatNotificationsBlocked by remember { mutableStateOf(false) }
            LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
                chatNotificationsBlocked = areChatMentionNotificationsBlocked()
            }
            TwentyFourSevenTheme {
                val exitGate = remember { DoubleBackExitGate() }
                BackHandler(enabled = !showExitConfirmation && !showAppGuide) {
                    if (exitGate.registerPress(SystemClock.elapsedRealtime())) {
                        showExitConfirmation = true
                    } else {
                        Toast.makeText(
                            this@MainActivity,
                            "Press Back again to review exit options",
                            Toast.LENGTH_SHORT,
                        ).show()
                    }
                }
                RadioApp(
                        state = state,
                        onSelectStation = viewModel::selectStation,
                        onSelectDestination = viewModel::selectDestination,
                        onPlay = {
                            // The playback notification is the first thing that needs the permission, so the
                            // question is asked when the listener presses Play rather than over the launch screen.
                            requestNotificationPermissionIfMissing()
                            viewModel.play()
                        },
                        onPause = viewModel::pause,
                        onStop = viewModel::stop,
                        sleepTimerActions = SleepTimerActions(
                            onSet = viewModel::setSleepTimer,
                            onCancel = viewModel::cancelSleepTimer,
                        ),
                        audioOutputActions = AudioOutputActions(
                            onOpenChooser = { showAudioOutputSwitcher(viewModel::refreshAudioOutput) },
                        ),
                        diagnosticUi = DiagnosticUi(
                            environment = diagnosticEnvironment(),
                            actions = DiagnosticActions(
                                onCopy = ::copyDiagnostics,
                                onShare = ::shareDiagnostics,
                            ),
                        ),
                        feedbackUi = FeedbackUi(
                            actions = FeedbackActions(
                                onReviewEmail = { submission, diagnosticSnapshot ->
                                    val opened = openEmailComposer(
                                        feedbackEmailDraft(
                                            stationName = state.selectedStation?.name,
                                            submittedAt = Instant.now(),
                                            submission = submission,
                                            diagnosticSnapshot = diagnosticSnapshot,
                                        ),
                                    )
                                    if (!opened) {
                                        Toast.makeText(
                                            this@MainActivity,
                                            "No email app is available on this device.",
                                            Toast.LENGTH_SHORT,
                                        ).show()
                                    }
                                },
                            ),
                        ),
                        trackActions = TrackActions(
                            onAddFavorite = viewModel::addCurrentTrackToFavorites,
                            onOpenRating = viewModel::openAlbumRating,
                            onSubmitRating = viewModel::submitAlbumRating,
                            onCloseRating = viewModel::closeAlbumRating,
                        ),
                        privateMessageActions = PrivateMessageActions(
                            onRefresh = viewModel::refreshPrivateMessages,
                            onOpen = viewModel::openPrivateMessage,
                            onClose = viewModel::closePrivateMessage,
                            onReply = viewModel::replyToPrivateMessage,
                            onNewMessage = viewModel::beginPrivateMessage,
                            onSend = viewModel::sendPrivateMessage,
                            onDraftChange = viewModel::updatePrivateMessageDraft,
                            onEditAgain = viewModel::editUnsentPrivateMessage,
                            onCancelCompose = viewModel::cancelPrivateMessage,
                        ),
                        albumActions = AlbumActions(
                            onOpen = { album -> viewModel.openAlbum(album.albumId, album.title, album.artworkUrl) },
                            onClose = viewModel::closeAlbum,
                            onRate = viewModel::rateAlbum,
                            onPrepareRequest = viewModel::prepareSongRequest,
                        ),
                        stationExtrasActions = StationExtrasActions(
                            onOpenProfile = viewModel::openMemberProfile,
                            onCloseProfile = viewModel::closeMemberProfile,
                            onOpenMemberFavorites = viewModel::openMemberFavorites,
                            onCloseMemberFavorites = viewModel::closeMemberFavorites,
                            onLoadMoreMemberFavorites = viewModel::loadMoreMemberFavorites,
                            onOpenHistory = viewModel::openPlayedHistory,
                            onLoadHistory = viewModel::loadPlayedHistory,
                            onCloseHistory = viewModel::closePlayedHistory,
                            onRefreshNews = viewModel::refreshStationNews,
                            onOpenLink = ::openWebLink,
                            onRefreshRecentlyAdded = viewModel::refreshRecentlyAdded,
                            onReloadAlbumReviews = viewModel::reloadAlbumReviews,
                            onOpenMembers = viewModel::openMembers,
                            onSearchMembers = viewModel::searchMembers,
                            onLoadMoreMembers = viewModel::loadMoreMembers,
                            onCloseMembers = viewModel::closeMembers,
                            onRefreshCalendar = viewModel::refreshCalendar,
                            onOpenProfileEditor = viewModel::openProfileEditor,
                            onProfileDraftChange = viewModel::updateProfileDraft,
                            onSaveProfile = viewModel::saveProfile,
                            onCloseProfileEditor = viewModel::closeProfileEditor,
                            onChangeFavorite = viewModel::changeFavorite,
                            onRefreshRankedFavorites = viewModel::refreshRankedFavorites,
                            onLoadMoreRankedFavorites = viewModel::loadMoreRankedFavorites,
                            onLoadMoreFavorites = viewModel::loadMoreFavorites,
                            onSetFavoritesRequestableOnly = viewModel::setFavoritesRequestableOnly,
                        ),
                        onRefreshQueue = viewModel::refreshQueue,
                        onRefreshChat = viewModel::refreshChat,
                        onRefreshFavorites = viewModel::refreshFavorites,
                        onRefreshListenerActivity = viewModel::refreshListenerActivity,
                        onSendChatMessage = viewModel::sendChatMessage,
                        onLoadChatEmoticons = viewModel::loadChatEmoticons,
                        onShowSelectedStationChat = viewModel::showSelectedStationChat,
                        communitySafetyActions = com.codeframe78.twentyfourseven.player.ui.CommunitySafetyActions(
                            onSubmitAgeScreen = viewModel::submitCommunityAgeScreen,
                            onAcceptTerms = viewModel::acceptCommunityTerms,
                            onSetCommunityContentVisible = viewModel::setCommunityContentVisible,
                            onAcknowledgeMessageActionsHint = viewModel::acknowledgeMessageActionsHint,
                            onBlockUser = viewModel::blockCommunityUser,
                            onUnblockUser = viewModel::unblockCommunityUser,
                            onBeginReport = viewModel::beginAbuseReport,
                            onRetryReport = viewModel::retryAbuseReport,
                            onSubmitReport = viewModel::submitAbuseReport,
                            onDismissReport = viewModel::dismissAbuseReport,
                            onSetChatMentionsEnabled = viewModel::setChatMentionNotificationsEnabled,
                            onSetForegroundChatMentionMonitorEnabled = viewModel::setForegroundChatMentionMonitorEnabled,
                            areChatNotificationsBlocked = chatNotificationsBlocked,
                            onOpenNotificationSettings = ::openNotificationSettings,
                        ).requestingNotificationPermission(::requestNotificationPermissionIfMissing),
                        onChatDraftChange = viewModel::setChatDraft,
                        onRefreshAuth = viewModel::refreshAuth,
                        onSignIn = viewModel::signIn,
                        onSignOut = viewModel::signOut,
                        onSearchRequests = viewModel::searchRequests,
                        onSuggestRequest = viewModel::suggestRequest,
                        onLoadMoreRequestResults = viewModel::loadMoreRequestResults,
                        onOpenRequestAlbum = viewModel::openRequestSearchResult,
                        onPrepareRequest = viewModel::prepareSongRequest,
                        onPrepareFavoriteRequest = viewModel::prepareFavoriteRequest,
                        onCancelRequest = viewModel::cancelSongRequest,
                        onConfirmRequest = viewModel::confirmSongRequest,
                        onUseLastStationAtStartup = viewModel::useLastStationAtStartup,
                        onSetStartupStation = viewModel::setStartupStation,
                        onOpenStationPage = { page ->
                            val station = state.selectedStation
                            val trustedRecipient = StationPageTrustPolicy.trustedEmailRecipient(station, page)
                            val trustedUrl = StationPageTrustPolicy.trustedUrl(station, page)
                            if (trustedRecipient != null && station != null && page.kind == StationPageKind.Contact) {
                                val opened = openEmailComposer(
                                    stationContactEmailDraft(station),
                                )
                                if (!opened) {
                                    Toast.makeText(
                                        this@MainActivity,
                                        "No email app is available on this device.",
                                        Toast.LENGTH_SHORT,
                                    ).show()
                                }
                            } else if (trustedUrl == null) {
                                Toast.makeText(this@MainActivity, "This station page is not available.", Toast.LENGTH_SHORT).show()
                            } else {
                                try {
                                    CustomTabsIntent.Builder()
                                        .setShowTitle(true)
                                        .build()
                                        .launchUrl(this@MainActivity, android.net.Uri.parse(trustedUrl))
                                } catch (_: ActivityNotFoundException) {
                                    Toast.makeText(this@MainActivity, "No browser is available on this device.", Toast.LENGTH_SHORT).show()
                                } catch (_: SecurityException) {
                                    Toast.makeText(this@MainActivity, "The browser could not open this station page.", Toast.LENGTH_SHORT).show()
                                }
                            }
                        },
                        onOpenAppGuide = { manualGuideOpen = true },
                    )
                if (showAppGuide) {
                    val automatic = appGuideState.shouldShowAutomatically && !manualGuideOpen
                    AppGuideDialog(
                        stations = state.stations,
                        selectedStationId = (state.otherSelectedStation ?: state.selectedStation)?.id,
                        onSelectStation = viewModel::selectStation,
                        onDismiss = {
                            if (automatic) {
                                lifecycleScope.launch { container.appGuideRepository.markCurrentVersionComplete() }
                            }
                            manualGuideOpen = false
                        },
                        onComplete = {
                            if (automatic) {
                                lifecycleScope.launch { container.appGuideRepository.markCurrentVersionComplete() }
                            }
                            manualGuideOpen = false
                            // The button says so: it starts the station picked above, as Play does.
                            requestNotificationPermissionIfMissing()
                            viewModel.play()
                        },
                    )
                }
                if (showExitConfirmation) {
                    AlertDialog(
                        onDismissRequest = {
                            showExitConfirmation = false
                            exitGate.reset()
                        },
                        title = { Text("Exit 24Seven.FM Player?") },
                        text = { Text("Exiting stops live playback. You can leave the app normally to keep listening in the background.") },
                        confirmButton = {
                            TextButton(
                                onClick = {
                                    viewModel.stop()
                                    finishAndRemoveTask()
                                },
                            ) { Text("Stop and exit") }
                        },
                        dismissButton = {
                            TextButton(
                                onClick = {
                                    showExitConfirmation = false
                                    exitGate.reset()
                                },
                            ) { Text("Keep listening") }
                        },
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        requestedChatStationId.value = intent.chatStationId()
        intent.shortcutStation()?.let { request ->
            stationShortcutOpened.value = true
            openShortcutStation(request)
        }
    }

    private fun openNotificationSettings() {
        try {
            startActivity(
                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName),
            )
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(this, "Open Android settings to allow notifications.", Toast.LENGTH_SHORT).show()
        }
    }

    private fun showAudioOutputSwitcher(refreshAudioOutput: () -> Unit) {
        val shown = runCatching {
            SystemOutputSwitcherDialogController.showDialog(this)
        }.getOrDefault(false)
        if (!shown) {
            Toast.makeText(
                this,
                "Audio output selection is unavailable on this device.",
                Toast.LENGTH_SHORT,
            ).show()
            return
        }
        audioOutputRefreshJob?.cancel()
        audioOutputRefreshJob = lifecycleScope.launch {
            repeat(30) {
                delay(500L)
                refreshAudioOutput()
            }
        }
    }

    private fun copyDiagnostics(report: String) {
        getSystemService(ClipboardManager::class.java)
            .setPrimaryClip(ClipData.newPlainText("24Seven.FM Player diagnostics", report))
        Toast.makeText(this, "Diagnostics copied", Toast.LENGTH_SHORT).show()
    }

    @Suppress("DEPRECATION")
    private fun diagnosticEnvironment(): DiagnosticEnvironment {
        val packageInfo = packageManager.getPackageInfo(packageName, 0)
        val appInfo = packageManager.getApplicationInfo(packageName, PackageManager.GET_META_DATA)
        return DiagnosticEnvironment(
            appVersion = packageInfo.versionName ?: "Unknown",
            versionCode = PackageInfoCompat.getLongVersionCode(packageInfo),
            buildType = if (appInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0) "debug" else "release",
            sourceRevision = appInfo.metaData
                ?.getString("com.codeframe78.twentyfourseven.player.BUILD_REVISION")
                ?: "unverified",
            androidRelease = Build.VERSION.RELEASE,
            apiLevel = Build.VERSION.SDK_INT,
            deviceManufacturer = Build.MANUFACTURER,
            deviceModel = Build.MODEL,
        )
    }

    private fun shareDiagnostics(report: String) {
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "24Seven.FM Player diagnostics")
            putExtra(Intent.EXTRA_TEXT, report)
        }
        try {
            startActivity(Intent.createChooser(shareIntent, "Share diagnostics"))
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(this, "No sharing app is available on this device.", Toast.LENGTH_SHORT).show()
        }
    }

    /** Opens a member's website or a station page in the browser; the Player's station session is not shared with it. */
    private fun openWebLink(url: String) {
        val uri = android.net.Uri.parse(url)
        if (uri.scheme != "https" && uri.scheme != "http") return
        try {
            CustomTabsIntent.Builder().setShowTitle(true).build().launchUrl(this, uri)
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(this, "No browser is available on this device.", Toast.LENGTH_SHORT).show()
        } catch (_: SecurityException) {
            Toast.makeText(this, "This link could not be opened.", Toast.LENGTH_SHORT).show()
        }
    }

    private fun openEmailComposer(draft: PlayerEmailDraft): Boolean {
        val emailIntent = Intent(Intent.ACTION_SENDTO).apply {
            data = Uri.parse(
                "mailto:${Uri.encode(draft.recipient)}" +
                    "?subject=${Uri.encode(draft.subject)}&body=${Uri.encode(draft.body)}",
            )
            putExtra(Intent.EXTRA_SUBJECT, draft.subject)
            putExtra(Intent.EXTRA_TEXT, draft.body)
        }
        return try {
            startActivity(emailIntent)
            true
        } catch (_: ActivityNotFoundException) {
            false
        } catch (_: SecurityException) {
            false
        }
    }
}

/** A launcher shortcut names a station and asks for it to play straight away. */
private fun MainActivity.openShortcutStation(request: Pair<StationId, Boolean>) {
    val controls = (application as RadioApplication).appContainer.listenerControls
    val (stationId, startPlayback) = request
    if (startPlayback) controls.playStation(stationId) else controls.selectStation(stationId)
}

private fun Intent.shortcutStation(): Pair<StationId, Boolean>? {
    val id = getStringExtra(StationShortcuts.EXTRA_STATION_ID)?.takeIf(String::isNotBlank) ?: return null
    return StationId(id) to getBooleanExtra(StationShortcuts.EXTRA_START_PLAYBACK, false)
}

private fun Intent.chatStationId(): String? =
    getStringExtra(AndroidCommunityNotificationRepository.EXTRA_CHAT_STATION_ID)
        ?.takeIf(String::isNotBlank)

private const val SPLASH_EXIT_MILLIS = 420L
private const val SPLASH_HANDOFF_FADE_MILLIS = 160L

/** The hand-off shrinks the launch mark to about the size of the station logo in the top bar. */
private const val SPLASH_HANDOFF_SCALE = 0.33f

/** Centre of the station logo in the top bar, in dp from the window's left edge and from below the status bar. */
private const val SPLASH_HANDOFF_LOGO_CENTER_X_DP = 36f
private const val SPLASH_HANDOFF_LOGO_CENTER_Y_DP = 32f

/**
 * A colour filter that moves the mark's signal colour toward the station accent while leaving white (the V) and
 * neutral greys unchanged. It is the linear map M = I + (target - signal) ⊗ w with w · (1,1,1) = 0 and
 * w · signal = 1, so white maps to white and the signal maps exactly to the blended target.
 */
private fun splashSignalFilter(signal: Int, stationAccent: Int, fraction: Float): ColorMatrixColorFilter {
    val from = floatArrayOf(Color.red(signal) / 255f, Color.green(signal) / 255f, Color.blue(signal) / 255f)
    val to = floatArrayOf(
        Color.red(stationAccent) / 255f,
        Color.green(stationAccent) / 255f,
        Color.blue(stationAccent) / 255f,
    )
    val target = FloatArray(3) { from[it] + (to[it] - from[it]) * fraction }
    val mean = (from[0] + from[1] + from[2]) / 3f
    val weight = FloatArray(3) { from[it] - mean }
    val norm = from[0] * from[0] + from[1] * from[1] + from[2] * from[2] - mean * (from[0] + from[1] + from[2])
    val matrix = FloatArray(20)
    for (row in 0 until 3) {
        for (column in 0 until 3) {
            val identity = if (row == column) 1f else 0f
            matrix[row * 5 + column] = identity + (target[row] - from[row]) * weight[column] / norm
        }
    }
    matrix[18] = 1f
    return ColorMatrixColorFilter(ColorMatrix(matrix))
}
