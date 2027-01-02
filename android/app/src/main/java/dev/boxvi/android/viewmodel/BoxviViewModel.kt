package dev.boxvi.android.viewmodel

import android.app.Application
import android.os.Build
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.boxvi.android.BoxviApp
import dev.boxvi.android.BuildConfig
import dev.boxvi.android.core.*
import dev.boxvi.android.service.BoxviNotifications
import dev.boxvi.android.service.CloudTransferCheckJobService
import dev.boxvi.android.service.DownloadForegroundService
import dev.boxvi.android.ui.components.MainTab
import dev.boxvi.android.util.getAvailableStorageBytes
import dev.boxvi.android.util.getBoxviDownloadDir
import dev.boxvi.android.util.isIgnoringBatteryOptimizations
import dev.boxvi.android.util.launchExternalVideoPlayer
import dev.boxvi.android.util.launchM3uPlaylist
import dev.boxvi.android.util.openOrShareTempBytes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface SubRoute {
    data object Stats : SubRoute
    data object AiAssistant : SubRoute
    data class Details(val kind: ItemKind, val id: Long) : SubRoute
    data class DeviceDownloadDetail(val taskId: String) : SubRoute
    data class WatchDetail(val mediaType: String, val imdbId: String) : SubRoute
    data class SettingsPage(val page: String) : SubRoute
}

data class AiChatMessage(
    val id: String = java.util.UUID.randomUUID().toString(),
    val isUser: Boolean,
    val text: String,
    val attachments: List<String> = emptyList(),
    val toolsUsed: List<String> = emptyList(),
    val supportId: String? = null,
    val isStreaming: Boolean = false,
    val isError: Boolean = false
)

data class SpeedTelemetryState(
    val tbDownHist: List<Float> = List(16) { 0f },
    val tbUpHist: List<Float> = List(16) { 0f },
    val devDownHist: List<Float> = List(16) { 0f },
    val hasNonZero: Boolean = false
)

data class AiChatState(
    val aiSessionId: String? = null,
    val aiSessionTitle: String = "",
    val aiMessages: List<AiChatMessage> = emptyList(),
    val aiUsage: AssistantUsage? = null,
    val aiBusy: Boolean = false,
    val aiActiveTool: String? = null,
    val aiErrorBanner: String? = null,
    val aiConversations: List<AssistantConversationSummary> = emptyList(),
    val aiLoadingHistory: Boolean = false
)

data class UpdateCheckState(
    val isChecking: Boolean = false,
    val hasChecked: Boolean = false,
    val isUpdateAvailable: Boolean = false,
    val currentVersion: String = BuildConfig.VERSION_NAME.removeSuffix("-debug"),
    val latestVersion: String = "",
    val tag: String = "",
    val releaseUrl: String = "",
    val publishedAt: String = "",
    val changelog: String = "",
    val errorMessage: String? = null
)

private fun defaultAppPreferences(): AppPreferences = AppPreferences(
    palette = "default",
    watchEnabled = true,
    cleanTitles = false,
    hapticsEnabled = true,
    biometricLock = false,
    hideInRecents = false,
    speedLimitMbps = 0,
    wifiOnly = true,
    chargingOnly = false,
    nightSchedule = false,
    autoVerifyMd5 = true,
    maxConcurrent = 2,
    preferredCdn = "auto",
    batteryBannerDismissed = false,
    cinemetaEnabled = true,
    phoneCloudAlerts = true,
    phoneDeviceAlerts = true,
    userWatchAddons = emptyList(),
    continueWatching = emptyList()
)

data class BoxviUiState(
    val isSignedIn: Boolean = false,
    val isBootstrapping: Boolean = true,
    val isRefreshing: Boolean = false,
    val refreshProgress: Float = 0f,
    val refreshCycleId: Int = 0,
    val lastRefreshDelta: Int = 0,
    val lastRefreshError: Boolean = false,
    val activeTab: MainTab = MainTab.HOME,
    val subRouteStack: List<SubRoute> = emptyList(),
    val prefs: AppPreferences = defaultAppPreferences(),
    val profile: UserProfile? = null,
    val torboxSettings: TorboxSettingsView = parseTorboxSettings("{}"),
    val apiKeyMasked: String = "",
    val library: List<LibraryItem> = emptyList(),
    val queued: List<QueuedItem> = emptyList(),
    val deviceDownloads: List<DeviceDownloadTask> = emptyList(),
    val cloudJobs: List<CloudJob> = emptyList(),
    val rssFeeds: List<RssFeedItem> = emptyList(),
    val rssItemsByFeed: Map<Long, List<RssEntryItem>> = emptyMap(),
    val tags: List<TagRecord> = emptyList(),
    val notifications: List<TorboxNotificationItem> = emptyList(),
    val userStats: UserStats? = null,
    val subscriptions: List<SubscriptionRecord> = emptyList(),
    val transactions: List<TransactionRecord> = emptyList(),
    val referralData: ReferralData? = null,
    val serviceStatus: ServiceStatus? = null,
    val oauthTrackers: List<OAuthTrackerStatus> = emptyList(),
    val hosters: List<HosterRecord> = emptyList(),
    val usenetProvider: UsenetProviderInfo? = null,
    val cdnNodes: List<CdnNode> = emptyList(),
    val benchmarkingCdnCode: String? = null,
    val lastCdnBenchmark: CdnBenchmarkResult? = null,
    val freeStorageBytes: Long = 0L,
    val batteryOptimizedIgnored: Boolean = true,
    val watchMovies: List<WatchCatalogItem> = emptyList(),
    val watchSeries: List<WatchCatalogItem> = emptyList(),
    val watchSearchResults: List<WatchCatalogItem>? = null,
    val libraryPosters: Map<Long, WatchCatalogItem> = emptyMap(),
    val watchDetail: WatchDetailMeta? = null,
    val watchStreams: List<WatchStreamCandidate> = emptyList(),
    val watchLoading: Boolean = false,
    val loginBusy: Boolean = false,
    val loginError: String? = null,
    val deviceAuth: DeviceAuthStart? = null,
    val deviceAuthSecondsLeft: Int = 600,
    val pendingSharedInput: String? = null,
    val toastMessage: String? = null
) {
    val subRoute: SubRoute? get() = subRouteStack.lastOrNull()
}

class BoxviViewModel(application: Application) : AndroidViewModel(application) {
    private val engine = BoxviApp.engine
    private val vault = BoxviApp.vault

    private val _ui = MutableStateFlow(BoxviUiState())
    val ui: StateFlow<BoxviUiState> = _ui.asStateFlow()

    private val _telemetry = MutableStateFlow(SpeedTelemetryState())
    val telemetry: StateFlow<SpeedTelemetryState> = _telemetry.asStateFlow()

    private val _aiState = MutableStateFlow(AiChatState())
    val aiState: StateFlow<AiChatState> = _aiState.asStateFlow()

    private val _updateState = MutableStateFlow(UpdateCheckState())
    val updateState: StateFlow<UpdateCheckState> = _updateState.asStateFlow()

    private var devicePollJob: Job? = null
    private var liveLoopJob: Job? = null

    init {
        val loadedPrefs = runCatching { engine.loadPrefs() }.getOrElse { defaultAppPreferences() }
        _ui.update { it.copy(prefs = loadedPrefs) }
        refreshDeviceSystemInfo()
        bootstrapSession()
    }

    private fun applyTelemetry(snap: SpeedTelemetrySnapshot) {
        _telemetry.value = SpeedTelemetryState(
            tbDownHist = snap.tbDownHist,
            tbUpHist = snap.tbUpHist,
            devDownHist = snap.devDownHist,
            hasNonZero = snap.hasNonZero
        )
    }

    private fun dispatchAlertsAndJobSchedule(alerts: List<TransferAlert>, hasActive: Boolean) {
        val ctx = getApplication<Application>()
        val st = _ui.value
        if (st.prefs.phoneCloudAlerts) {
            alerts.forEach { BoxviNotifications.postTransferAlert(ctx, it) }
        }
        CloudTransferCheckJobService.syncSchedule(
            ctx,
            shouldMonitor = st.isSignedIn && st.prefs.phoneCloudAlerts && hasActive
        )
    }

    private fun persistSnapshotAsync() {
        val s = _ui.value
        if (!s.isSignedIn) return
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                engine.saveSnapshot(
                    HomeSnapshot(
                        profile = s.profile,
                        library = s.library,
                        notifications = s.notifications,
                        serviceStatus = s.serviceStatus
                    )
                )
            }
        }
    }

    private fun updatePrefs(transform: (AppPreferences) -> AppPreferences) {
        val next = transform(_ui.value.prefs)
        _ui.update { st ->
            val nextTab = if (!next.watchEnabled && st.activeTab == MainTab.WATCH) MainTab.HOME else st.activeTab
            st.copy(prefs = next, activeTab = nextTab)
        }
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { engine.savePrefs(next) }
        }
    }

    fun refreshDeviceSystemInfo() {
        val ctx = getApplication<Application>()
        _ui.update {
            it.copy(
                freeStorageBytes = getAvailableStorageBytes(ctx),
                batteryOptimizedIgnored = isIgnoringBatteryOptimizations(ctx)
            )
        }
    }

    private fun bootstrapSession() {
        viewModelScope.launch {
            val savedKey = vault.loadApiKey()
            if (savedKey.isNullOrBlank()) {
                _ui.update { it.copy(isBootstrapping = false, isSignedIn = false) }
                CloudTransferCheckJobService.cancel(getApplication())
                return@launch
            }
            engine.setApiKey(savedKey)
            val masked = maskApiKey(savedKey)
            val cached = withContext(Dispatchers.IO) { runCatching { engine.bootstrapSnapshot() }.getOrNull() }
            if (cached != null && (cached.profile != null || cached.library.isNotEmpty())) {
                val tbSettings = parseTorboxSettings(cached.profile?.settingsJson ?: "{}")
                _ui.update {
                    it.copy(
                        isSignedIn = true,
                        isBootstrapping = false,
                        profile = cached.profile,
                        torboxSettings = tbSettings,
                        library = cached.library,
                        notifications = cached.notifications,
                        serviceStatus = cached.serviceStatus,
                        apiKeyMasked = masked
                    )
                }
                startLiveLoops()
                // Silent background sync on cached cold launch so Pure Ticket does NOT drop unrequested!
                refreshAll(bypassCache = true, showSpinner = false)
                enrichLibraryPosters(cached.library)
                return@launch
            }

            val profileRes = withContext(Dispatchers.IO) {
                runCatching { engine.verifyAndGetProfile(savedKey) }
            }
            profileRes.onSuccess { prof ->
                val syncedPrefs = runCatching { engine.loadPrefs() }.getOrElse { _ui.value.prefs }
                _ui.update {
                    it.copy(
                        isSignedIn = true,
                        isBootstrapping = false,
                        profile = prof,
                        torboxSettings = parseTorboxSettings(prof.settingsJson),
                        prefs = syncedPrefs,
                        apiKeyMasked = masked
                    )
                }
                startLiveLoops()
                refreshAll(bypassCache = true, showSpinner = false)
            }.onFailure { err ->
                val isAuthErr = err is BoxviException.Api && (err.status == 401.toUShort() || err.status == 403.toUShort())
                if (isAuthErr) {
                    vault.clearApiKey()
                    engine.wipeSession()
                    _ui.update {
                        it.copy(
                            isBootstrapping = false,
                            isSignedIn = false,
                            loginError = "Your TorBox session expired. Please sign in again."
                        )
                    }
                } else {
                    _ui.update {
                        it.copy(
                            isSignedIn = true,
                            isBootstrapping = false,
                            apiKeyMasked = masked
                        )
                    }
                    startLiveLoops()
                    refreshAll(bypassCache = false, showSpinner = false)
                }
            }
        }
    }

    // =========================================================================
    // AUTHENTICATION
    // =========================================================================

    fun signInWithApiKey(rawKey: String) {
        val clean = rawKey.trim()
        if (clean.length < 16) {
            _ui.update { it.copy(loginError = "Please paste a valid TorBox API key.") }
            return
        }
        viewModelScope.launch {
            _ui.update { it.copy(loginBusy = true, loginError = null) }
            val res = withContext(Dispatchers.IO) { runCatching { engine.verifyAndGetProfile(clean) } }
            res.onSuccess { prof ->
                vault.saveApiKey(clean)
                engine.setApiKey(clean)
                stopDeviceAuth()
                val syncedPrefs = runCatching { engine.loadPrefs() }.getOrElse { _ui.value.prefs }
                _ui.update {
                    it.copy(
                        isSignedIn = true,
                        isBootstrapping = false,
                        loginBusy = false,
                        loginError = null,
                        profile = prof,
                        torboxSettings = parseTorboxSettings(prof.settingsJson),
                        prefs = syncedPrefs,
                        apiKeyMasked = maskApiKey(clean),
                        activeTab = MainTab.HOME,
                        subRouteStack = emptyList()
                    )
                }
                showToast("Welcome to Boxvi, ${prof.planName}!")
                startLiveLoops()
                refreshAll(bypassCache = true, showSpinner = true)
            }.onFailure { err ->
                _ui.update { it.copy(loginBusy = false, loginError = err.message ?: "Invalid API key.") }
            }
        }
    }

    fun startQuickSignIn() {
        devicePollJob?.cancel()
        viewModelScope.launch {
            _ui.update { it.copy(loginBusy = true, loginError = null) }
            val startRes = withContext(Dispatchers.IO) { runCatching { engine.startDeviceAuth() } }
            startRes.onSuccess { info ->
                _ui.update { it.copy(loginBusy = false, deviceAuth = info, deviceAuthSecondsLeft = 600) }
                devicePollJob = viewModelScope.launch {
                    val intervalMs = (info.intervalSecs.toLong().coerceAtLeast(5L)) * 1000L
                    var elapsed = 0L
                    while (isActive && elapsed < 600_000L) {
                        delay(1000)
                        elapsed += 1000
                        _ui.update { it.copy(deviceAuthSecondsLeft = ((600_000L - elapsed) / 1000L).toInt().coerceAtLeast(0)) }
                        if (elapsed % intervalMs == 0L) {
                            val poll = withContext(Dispatchers.IO) {
                                runCatching { engine.pollDeviceAuth(info.deviceCode) }.getOrNull()
                            }
                            val token = poll?.accessToken
                            if (poll?.status == "approved" && !token.isNullOrBlank()) {
                                signInWithApiKey(token)
                                break
                            } else if (poll?.status == "expired") {
                                _ui.update { it.copy(loginError = poll.message ?: "Code expired. Try again.", deviceAuth = null) }
                                break
                            }
                        }
                    }
                }
            }.onFailure { err ->
                _ui.update { it.copy(loginBusy = false, loginError = err.message ?: "Could not start Quick Sign In.") }
            }
        }
    }

    fun stopDeviceAuth() {
        devicePollJob?.cancel()
        _ui.update { it.copy(deviceAuth = null) }
    }

    fun signOut() {
        devicePollJob?.cancel()
        liveLoopJob?.cancel()
        vault.clearApiKey()
        engine.wipeSession()
        CloudTransferCheckJobService.cancel(getApplication())
        _telemetry.value = SpeedTelemetryState()
        _aiState.value = AiChatState()
        _ui.update {
            BoxviUiState(
                isSignedIn = false,
                isBootstrapping = false,
                prefs = it.prefs
            )
        }
    }

    fun getRawApiKeyForSensitiveView(): String = vault.loadApiKey() ?: ""

    // =========================================================================
    // NAVIGATION & SHARED INTENTS
    // =========================================================================

    fun selectTab(tab: MainTab) {
        _ui.update { it.copy(activeTab = tab, subRouteStack = emptyList()) }
        if (tab == MainTab.WATCH) loadWatchCatalogIfNeeded()
        if (tab == MainTab.DOWNLOADS) {
            refreshDeviceSystemInfo()
            refreshCloudJobs()
        }
    }

    fun openSubRoute(route: SubRoute) {
        _ui.update { it.copy(subRouteStack = it.subRouteStack + route) }
        when (route) {
            is SubRoute.Details -> refreshSingleItem(route.kind, route.id)
            is SubRoute.Stats -> loadStatistics("day")
            is SubRoute.WatchDetail -> loadWatchDetail(route.mediaType, route.imdbId)
            is SubRoute.SettingsPage -> loadSettingsPageData(route.page)
            is SubRoute.AiAssistant -> {
                loadAiUsage()
                loadAiConversations()
            }
            else -> {}
        }
    }

    fun popSubRoute(): Boolean {
        val stack = _ui.value.subRouteStack
        if (stack.isEmpty()) return false
        _ui.update { it.copy(subRouteStack = stack.dropLast(1)) }
        return true
    }

    fun handleBackNavigation(): Boolean {
        if (popSubRoute()) return true
        if (_ui.value.activeTab != MainTab.HOME) {
            _ui.update { it.copy(activeTab = MainTab.HOME) }
            return true
        }
        return false
    }

    fun handleIncomingSharedText(text: String?) {
        if (!text.isNullOrBlank()) {
            _ui.update { it.copy(pendingSharedInput = text.trim(), activeTab = MainTab.HOME, subRouteStack = emptyList()) }
        }
    }

    fun consumePendingSharedInput() {
        _ui.update { it.copy(pendingSharedInput = null) }
    }

    fun showToast(msg: String) {
        _ui.update { it.copy(toastMessage = msg) }
    }

    fun showCopyToast(msg: String) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            showToast(msg)
        }
    }

    fun clearToast() {
        _ui.update { it.copy(toastMessage = null) }
    }

    // =========================================================================
    // UPDATES (GITHUB FLAVOR ONLY)
    // =========================================================================

    fun checkForUpdates() {
        if (!BuildConfig.UPDATE_CHECK_ENABLED || _updateState.value.isChecking) return
        val installed = BuildConfig.VERSION_NAME.removeSuffix("-debug")
        _updateState.update { it.copy(isChecking = true, currentVersion = installed, errorMessage = null) }
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) { runCatching { engine.checkReleaseStatus(installed) } }
            res.onSuccess { st ->
                _updateState.value = UpdateCheckState(
                    isChecking = false,
                    hasChecked = true,
                    isUpdateAvailable = st.isUpdateAvailable,
                    currentVersion = st.currentVersion.ifBlank { installed },
                    latestVersion = st.latestVersion,
                    tag = st.tag,
                    releaseUrl = st.releaseUrl,
                    publishedAt = st.publishedAt,
                    changelog = st.changelog
                )
            }.onFailure { err ->
                _updateState.update {
                    it.copy(
                        isChecking = false,
                        hasChecked = true,
                        errorMessage = err.message ?: "Could not check GitHub Releases"
                    )
                }
            }
        }
    }

    // =========================================================================
    // GLOBAL REFRESH & RUST FAST ACTIVE POLLING LOOP
    // =========================================================================

    fun refreshEverything() {
        if (_ui.value.isRefreshing) return
        val cycleId = _ui.value.refreshCycleId + 1
        val prevCount = _ui.value.library.size

        viewModelScope.launch {
            _ui.update {
                it.copy(
                    isRefreshing = true,
                    refreshProgress = 0.08f,
                    refreshCycleId = cycleId,
                    lastRefreshError = false
                )
            }
            var hadCriticalError = false
            var latestLibrary: List<LibraryItem> = _ui.value.library
            try {
                refreshDeviceSystemInfo()
                var doneSteps = 0
                val totalSteps = 10f
                val stepDone: () -> Unit = {
                    doneSteps += 1
                    _ui.update { it.copy(refreshProgress = (doneSteps / totalSteps).coerceIn(0.12f, 0.96f)) }
                }

                coroutineScope {
                    val profileJob = async(Dispatchers.IO) {
                        runCatching { engine.verifyAndGetProfile(null) }.also { stepDone() }
                    }
                    val libJob = async(Dispatchers.IO) {
                        runCatching { engine.syncFullLibrary(true) }.also { stepDone() }
                    }
                    val queuedJob = async(Dispatchers.IO) {
                        runCatching { engine.getQueuedDownloads() }.also { stepDone() }
                    }
                    val jobsJob = async(Dispatchers.IO) {
                        runCatching { engine.getCloudJobs() }.also { stepDone() }
                    }
                    val notifJob = async(Dispatchers.IO) {
                        runCatching { engine.getNotifications() }.also { stepDone() }
                    }
                    val statusJob = async(Dispatchers.IO) {
                        runCatching { engine.getServiceStatus() }.also { stepDone() }
                    }
                    val rssJob = async(Dispatchers.IO) {
                        runCatching { engine.getRssFeeds() }.also { stepDone() }
                    }
                    val tagsJob = async(Dispatchers.IO) {
                        runCatching { engine.getTags() }.also { stepDone() }
                    }
                    val statsJob = async(Dispatchers.IO) {
                        runCatching { engine.getUserStats("day") }.also { stepDone() }
                    }
                    val trackersJob = async(Dispatchers.IO) {
                        runCatching { engine.getOauthTrackers() }.also { stepDone() }
                    }

                    val prof = profileJob.await().getOrNull()
                    val libRes = libJob.await()
                    val tick = libRes.getOrNull()
                    if (libRes.isFailure) hadCriticalError = true
                    if (tick != null) {
                        latestLibrary = tick.library
                        applyTelemetry(tick.telemetry)
                        dispatchAlertsAndJobSchedule(tick.alerts, tick.hasActiveTransfers)
                    }

                    val devTasks = runCatching { engine.listDeviceDownloads() }.getOrElse { _ui.value.deviceDownloads }
                    val syncedPrefs = runCatching { engine.loadPrefs() }.getOrElse { _ui.value.prefs }

                    _ui.update { cur ->
                        val nextProf = prof ?: cur.profile
                        cur.copy(
                            profile = nextProf,
                            torboxSettings = parseTorboxSettings(nextProf?.settingsJson ?: "{}"),
                            prefs = syncedPrefs,
                            library = latestLibrary,
                            queued = queuedJob.await().getOrElse { cur.queued },
                            cloudJobs = jobsJob.await().getOrElse { cur.cloudJobs },
                            notifications = notifJob.await().getOrElse { cur.notifications },
                            serviceStatus = statusJob.await().getOrElse { cur.serviceStatus },
                            rssFeeds = rssJob.await().getOrElse { cur.rssFeeds },
                            tags = tagsJob.await().getOrElse { cur.tags },
                            userStats = statsJob.await().getOrElse { cur.userStats },
                            oauthTrackers = trackersJob.await().getOrElse { cur.oauthTrackers },
                            deviceDownloads = devTasks,
                            refreshProgress = 1f,
                            lastRefreshDelta = latestLibrary.size - prevCount,
                            lastRefreshError = hadCriticalError
                        )
                    }
                }
                persistSnapshotAsync()
                enrichLibraryPosters(latestLibrary)
                if (_ui.value.prefs.watchEnabled) loadWatchCatalogIfNeeded(force = true)
            } finally {
                _ui.update { it.copy(isRefreshing = false, refreshProgress = 1f) }
            }
        }
    }

    fun refreshAll(bypassCache: Boolean = true, showSpinner: Boolean = true) {
        viewModelScope.launch {
            if (showSpinner) _ui.update { it.copy(isRefreshing = true) }
            try {
                val (prof, tick, q, jobs, notifs, status, rss, tags, stats, trackers) = withContext(Dispatchers.IO) {
                    coroutineScope {
                        val p = async { runCatching { engine.verifyAndGetProfile(null) }.getOrNull() }
                        val l = async { runCatching { engine.syncFullLibrary(bypassCache) }.getOrNull() }
                        val qd = async { runCatching { engine.getQueuedDownloads() }.getOrNull() }
                        val cj = async { runCatching { engine.getCloudJobs() }.getOrNull() }
                        val nf = async { runCatching { engine.getNotifications() }.getOrNull() }
                        val st = async { runCatching { engine.getServiceStatus() }.getOrNull() }
                        val rs = async { runCatching { engine.getRssFeeds() }.getOrNull() }
                        val tg = async { runCatching { engine.getTags() }.getOrNull() }
                        val us = async { runCatching { engine.getUserStats("day") }.getOrNull() }
                        val tr = async { runCatching { engine.getOauthTrackers() }.getOrNull() }
                        TenTuple(p.await(), l.await(), qd.await(), cj.await(), nf.await(), st.await(), rs.await(), tg.await(), us.await(), tr.await())
                    }
                }
                val devTasks = runCatching { engine.listDeviceDownloads() }.getOrElse { _ui.value.deviceDownloads }
                val syncedPrefs = runCatching { engine.loadPrefs() }.getOrElse { _ui.value.prefs }

                if (tick != null) {
                    applyTelemetry(tick.telemetry)
                    dispatchAlertsAndJobSchedule(tick.alerts, tick.hasActiveTransfers)
                }

                _ui.update { cur ->
                    val nextProf = prof ?: cur.profile
                    cur.copy(
                        profile = nextProf,
                        torboxSettings = parseTorboxSettings(nextProf?.settingsJson ?: "{}"),
                        prefs = syncedPrefs,
                        library = tick?.library ?: cur.library,
                        queued = q ?: cur.queued,
                        cloudJobs = jobs ?: cur.cloudJobs,
                        notifications = notifs ?: cur.notifications,
                        serviceStatus = status ?: cur.serviceStatus,
                        rssFeeds = rss ?: cur.rssFeeds,
                        tags = tags ?: cur.tags,
                        userStats = stats ?: cur.userStats,
                        oauthTrackers = trackers ?: cur.oauthTrackers,
                        deviceDownloads = devTasks
                    )
                }
                persistSnapshotAsync()
                if (tick != null) enrichLibraryPosters(tick.library)
            } finally {
                if (showSpinner) _ui.update { it.copy(isRefreshing = false) }
            }
        }
    }

    private fun startLiveLoops() {
        liveLoopJob?.cancel()
        liveLoopJob = viewModelScope.launch {
            var tickCount = 0
            while (isActive) {
                delay(1500)
                val tasks = runCatching { engine.listDeviceDownloads() }.getOrElse { emptyList() }
                if (tasks != _ui.value.deviceDownloads) {
                    _ui.update { it.copy(deviceDownloads = tasks) }
                }
                applyTelemetry(engine.pushDeviceTelemetryTick())

                tickCount++
                val hasActive = _ui.value.library.any { it.isActive }
                val detailRoute = _ui.value.subRoute as? SubRoute.Details
                val pollEvery = if (hasActive || detailRoute != null) 3 else 14 // ~4.5s active, ~21s idle
                if (tickCount % pollEvery == 0 && _ui.value.isSignedIn && !_ui.value.isRefreshing) {
                    if (detailRoute != null) {
                        val updated = withContext(Dispatchers.IO) {
                            runCatching { engine.getItemDetail(detailRoute.kind, detailRoute.id) }.getOrNull()
                        }
                        if (updated != null) {
                            _ui.update { cur ->
                                val exists = cur.library.any { it.kind == updated.kind && it.id == updated.id }
                                cur.copy(
                                    library = if (exists) {
                                        cur.library.map { if (it.kind == updated.kind && it.id == updated.id) updated else it }
                                    } else {
                                        listOf(updated) + cur.library
                                    }
                                )
                            }
                        }
                    } else if (hasActive) {
                        val tick = withContext(Dispatchers.IO) {
                            runCatching { engine.pollActiveTick() }.getOrNull()
                        }
                        if (tick != null) {
                            applyTelemetry(tick.telemetry)
                            dispatchAlertsAndJobSchedule(tick.alerts, tick.hasActiveTransfers)
                            _ui.update { it.copy(library = tick.library) }
                        }
                    } else {
                        val tick = withContext(Dispatchers.IO) {
                            runCatching { engine.syncFullLibrary(false) }.getOrNull()
                        }
                        if (tick != null) {
                            applyTelemetry(tick.telemetry)
                            dispatchAlertsAndJobSchedule(tick.alerts, tick.hasActiveTransfers)
                            _ui.update { it.copy(library = tick.library) }
                            persistSnapshotAsync()
                        }
                    }
                }
            }
        }
    }

    fun refreshSingleItem(kind: ItemKind, id: Long) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { engine.getItemDetail(kind, id) }.onSuccess { updated ->
                _ui.update { cur ->
                    val exists = cur.library.any { it.kind == kind && it.id == id }
                    cur.copy(
                        library = if (exists) cur.library.map { if (it.kind == kind && it.id == id) updated else it }
                        else listOf(updated) + cur.library
                    )
                }
            }
        }
    }

    fun refreshCloudJobs() {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { engine.getCloudJobs() }.onSuccess { jobs ->
                _ui.update { it.copy(cloudJobs = jobs) }
            }
        }
    }

    fun loadStatistics(grouping: String) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { engine.getUserStats(grouping) }.onSuccess { s ->
                _ui.update { it.copy(userStats = s) }
            }
        }
    }

    // =========================================================================
    // CDN SELECTION & LIVE BENCHMARKING (20 TorBox Hyperdrive Nodes)
    // =========================================================================

    fun loadCdnNodes(forceRefresh: Boolean = false) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { engine.getCdnNodes(forceRefresh) }.onSuccess { nodes ->
                _ui.update { it.copy(cdnNodes = nodes) }
            }
        }
    }

    fun selectCdn(regionCode: String) {
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) { runCatching { engine.selectCdn(regionCode) } }
            res.onSuccess {
                val syncedPrefs = runCatching { engine.loadPrefs() }.getOrElse { _ui.value.prefs }
                _ui.update { it.copy(prefs = syncedPrefs) }
                val prof = withContext(Dispatchers.IO) { runCatching { engine.verifyAndGetProfile(null) }.getOrNull() }
                if (prof != null) {
                    _ui.update { it.copy(profile = prof, torboxSettings = parseTorboxSettings(prof.settingsJson)) }
                }
                showToast("Download server set to ${cdnDisplayLabel(regionCode)}")
            }.onFailure { err ->
                showToast(err.message ?: "Could not switch download server")
            }
        }
    }

    fun benchmarkCdn(regionCode: String) {
        if (_ui.value.benchmarkingCdnCode != null) return
        val norm = normalizeCdnCode(regionCode)
        viewModelScope.launch {
            _ui.update { it.copy(benchmarkingCdnCode = norm) }
            val res = withContext(Dispatchers.IO) { runCatching { engine.benchmarkCdn(norm) } }
            res.onSuccess { bench ->
                val nodes = withContext(Dispatchers.IO) { runCatching { engine.getCdnNodes(false) }.getOrNull() }
                _ui.update {
                    it.copy(
                        benchmarkingCdnCode = null,
                        lastCdnBenchmark = bench,
                        cdnNodes = nodes ?: it.cdnNodes
                    )
                }
                showToast("${bench.name}: ${bench.pingMs} ms · ${formatDecimal(bench.speedMbps, 1)} MB/s")
            }.onFailure { err ->
                _ui.update { it.copy(benchmarkingCdnCode = null) }
                showToast(err.message ?: "Speedtest failed")
            }
        }
    }

    // =========================================================================
    // LIBRARY ADD, PREVIEW, SEARCH, CONTROL, EXPORT & PLAYBACK
    // =========================================================================

    suspend fun previewTorrentInfo(hashOrMagnet: String): TorrentPreviewInfo? =
        withContext(Dispatchers.IO) { runCatching { engine.getTorrentInfo(hashOrMagnet) }.getOrNull() }

    suspend fun searchServerDownloads(query: String): List<LibraryItem> =
        withContext(Dispatchers.IO) { runCatching { engine.searchDownloads(query, null) }.getOrDefault(emptyList()) }

    fun addMagnetOrLink(
        input: ParsedInputItem,
        customName: String?,
        password: String?,
        seed: Int,
        allowZip: Boolean,
        asQueued: Boolean,
        onlyIfCached: Boolean,
        alsoDownloadToDevice: Boolean = false
    ) {
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                runCatching {
                    when (input.kind) {
                        ItemKind.TORRENT -> engine.createTorrentMagnet(
                            input.rawInput, customName, seed, allowZip, asQueued, onlyIfCached
                        )
                        ItemKind.USENET -> engine.createUsenetLink(
                            input.rawInput, password, customName, -1, asQueued, onlyIfCached
                        )
                        ItemKind.WEBDL -> engine.createWebdl(
                            input.rawInput, password, customName, asQueued, onlyIfCached
                        )
                    }
                }
            }
            res.onSuccess { msg ->
                showToast(msg)
                refreshAll(bypassCache = true, showSpinner = false)
                if (alsoDownloadToDevice) {
                    val needle = input.cacheHash?.lowercase()
                    val latest = withContext(Dispatchers.IO) {
                        runCatching { engine.getUnifiedLibrary(true) }.getOrDefault(emptyList())
                    }
                    val matched = latest.firstOrNull { it.downloadFinished && needle != null && it.hash.equals(needle, true) }
                        ?: latest.firstOrNull { it.downloadFinished && it.kind == input.kind }
                    if (matched != null) {
                        val targetFile = if (matched.files.size == 1) matched.files.first() else null
                        startDeviceDownload(matched, targetFile)
                    }
                }
            }.onFailure { e -> showToast(e.message ?: "Could not add link") }
        }
    }

    fun addTorrentOrNzbFile(
        bytes: ByteArray,
        filename: String,
        kind: ItemKind,
        seed: Int = 1,
        allowZip: Boolean = true,
        asQueued: Boolean = false,
        onlyIfCached: Boolean = false
    ) {
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                runCatching {
                    if (kind == ItemKind.USENET) {
                        engine.createUsenetFile(bytes, filename, null, -1, asQueued, onlyIfCached)
                    } else {
                        engine.createTorrentFile(bytes, filename, seed, allowZip, asQueued, onlyIfCached)
                    }
                }
            }
            res.onSuccess { msg ->
                showToast(msg)
                refreshAll(bypassCache = true, showSpinner = false)
            }.onFailure { e -> showToast(e.message ?: "Upload failed") }
        }
    }

    suspend fun checkHashesCached(kind: ItemKind, hashes: List<String>): Set<String> =
        withContext(Dispatchers.IO) { runCatching { engine.checkCached(kind, hashes).toSet() }.getOrDefault(emptySet()) }

    fun controlItem(kind: ItemKind, id: Long, operation: String) {
        val prevLib = _ui.value.library
        if (operation == "delete") {
            _ui.update { it.copy(library = it.library.filterNot { x -> x.kind == kind && x.id == id }) }
            if ((_ui.value.subRoute as? SubRoute.Details)?.id == id) popSubRoute()
        }
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) { runCatching { engine.controlItem(kind, id, operation) } }
            res.onSuccess { msg ->
                showToast(msg)
                if (operation != "delete") refreshSingleItem(kind, id)
                persistSnapshotAsync()
            }.onFailure { e ->
                if (operation == "delete") _ui.update { it.copy(library = prevLib) }
                showToast(e.message ?: "Action failed")
            }
        }
    }

    fun controlQueued(queuedId: Long, operation: String) {
        val prev = _ui.value.queued
        _ui.update { it.copy(queued = it.queued.filterNot { q -> q.id == queuedId }) }
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) { runCatching { engine.controlQueued(queuedId, operation) } }
            res.onSuccess { msg ->
                showToast(msg)
                refreshAll(bypassCache = true, showSpinner = false)
            }.onFailure { e ->
                _ui.update { it.copy(queued = prev) }
                showToast(e.message ?: "Queue action failed")
            }
        }
    }

    fun toggleAirlock(item: LibraryItem) {
        val target = !item.airlocked
        _ui.update { cur ->
            cur.copy(library = cur.library.map { if (it.kind == item.kind && it.id == item.id) it.copy(airlocked = target) else it })
        }
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) { runCatching { engine.editItem(item.kind, item.id, null, null, target) } }
            res.onSuccess {
                showToast(if (target) "Airlock protected" else "Airlock removed")
                persistSnapshotAsync()
            }.onFailure { e ->
                _ui.update { cur ->
                    cur.copy(library = cur.library.map { if (it.kind == item.kind && it.id == item.id) it.copy(airlocked = !target) else it })
                }
                showToast(e.message ?: "Could not update Airlock")
            }
        }
    }

    fun renameItem(item: LibraryItem, newName: String) {
        val trimmed = newName.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) { runCatching { engine.editItem(item.kind, item.id, trimmed, null, null) } }
            res.onSuccess {
                showToast("Item renamed")
                refreshSingleItem(item.kind, item.id)
            }.onFailure { e -> showToast(e.message ?: "Rename failed") }
        }
    }

    fun updateItemTags(item: LibraryItem, tags: List<String>) {
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) { runCatching { engine.editItem(item.kind, item.id, null, tags, null) } }
            res.onSuccess {
                showToast("Tags saved")
                refreshSingleItem(item.kind, item.id)
            }.onFailure { e -> showToast(e.message ?: "Could not save tags") }
        }
    }

    fun reportBrokenItem(item: LibraryItem, reason: String, comment: String) {
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                runCatching { engine.reportItem(item.kind, item.id, reason, comment.ifBlank { null }) }
            }
            res.onSuccess { showToast(it) }.onFailure { showToast(it.message ?: "Report failed") }
        }
    }

    fun exportTorrentFile(item: LibraryItem) {
        viewModelScope.launch {
            showToast("Generating .torrent file...")
            val res = withContext(Dispatchers.IO) {
                runCatching {
                    val magnet = runCatching { engine.exportTorrentMagnet(item.id) }.getOrNull()
                        ?.takeIf { it.startsWith("magnet:?") }
                        ?: "magnet:?xt=urn:btih:${item.hash}"
                    engine.magnetToTorrentFile(magnet)
                }
            }
            res.onSuccess { bytes ->
                val baseName = (if (item.cleanTitle.isNotBlank()) item.cleanTitle else item.name).take(60)
                openOrShareTempBytes(
                    context = getApplication(),
                    fileName = "$baseName.torrent",
                    mimeType = "application/x-bittorrent",
                    bytes = bytes,
                    chooserTitle = "Export .torrent"
                )
            }.onFailure { e -> showToast(e.message ?: "Could not export .torrent file") }
        }
    }

    fun playLibraryFile(item: LibraryItem, file: LibraryFile) {
        viewModelScope.launch {
            val url = fetchDownloadLink(item.kind, item.id, file.id, zip = false)
            if (url != null) {
                val poster = _ui.value.libraryPosters[item.id]?.posterUrl.orEmpty()
                recordContinueWatching(
                    ContinueWatchingEntry(
                        id = "${item.kind}-${item.id}-${file.id}",
                        title = item.cleanTitle.ifBlank { item.name },
                        subtitle = file.shortName,
                        posterUrl = poster,
                        progress = 0.2f,
                        mediaType = "movie",
                        imdbId = _ui.value.libraryPosters[item.id]?.imdbId.orEmpty(),
                        itemId = item.id,
                        fileId = file.id
                    )
                )
                launchExternalVideoPlayer(getApplication(), url, file.shortName)
            } else {
                showToast("Could not create stream link")
            }
        }
    }

    fun playSelectedFilesAsM3u(item: LibraryItem, files: List<LibraryFile>) {
        viewModelScope.launch {
            val ordered = files.sortedBy { it.shortName }
            val links = fetchBatchDownloadLinks(item.kind, item.id, ordered.map { it.id })
            val byId = links.associateBy { it.fileId }
            val entries = ordered.mapNotNull { f -> byId[f.id]?.url?.let { f.shortName to it } }
            if (entries.isNotEmpty()) {
                launchM3uPlaylist(getApplication(), entries)
            } else {
                showToast("Could not generate playlist")
            }
        }
    }

    suspend fun fetchDownloadLink(
        kind: ItemKind,
        itemId: Long,
        fileId: Long?,
        zip: Boolean,
        permalink: Boolean = false
    ): String? = withContext(Dispatchers.IO) {
        runCatching { engine.requestDownloadLink(kind, itemId, fileId, zip, permalink, true) }.getOrNull()
    }

    suspend fun fetchBatchDownloadLinks(
        kind: ItemKind,
        itemId: Long,
        fileIds: List<Long>
    ): List<BatchDownloadLink> = withContext(Dispatchers.IO) {
        runCatching { engine.requestBatchDownloadLinks(kind, itemId, fileIds) }.getOrDefault(emptyList())
    }

    suspend fun fetchBatchLinks(kind: ItemKind, itemId: Long, fileIds: List<Long>): List<String> =
        fetchBatchDownloadLinks(kind, itemId, fileIds).map { it.url }

    suspend fun fetchExportMagnet(torrentId: Long): String? =
        withContext(Dispatchers.IO) { runCatching { engine.exportTorrentMagnet(torrentId) }.getOrNull() }

    suspend fun fetchHlsStream(
        kind: ItemKind,
        itemId: Long,
        fileId: Long,
        audioIndex: Int = 0,
        subtitleIndex: Int? = null,
        resolutionIndex: Int? = null,
        scrobble: Boolean = true
    ): Result<HlsStreamResult> = withContext(Dispatchers.IO) {
        runCatching {
            engine.createHlsStream(kind, itemId, fileId, audioIndex, subtitleIndex, resolutionIndex, scrobble)
        }
    }

    // =========================================================================
    // RUST MULTIPART DEVICE DOWNLOADER & CLOUD INTEGRATIONS
    // =========================================================================

    fun startDeviceDownload(item: LibraryItem, file: LibraryFile?) {
        val ctx = getApplication<Application>()
        val destDir = getBoxviDownloadDir(ctx).absolutePath
        val name = file?.shortName ?: "${item.cleanTitle.ifBlank { item.name }}.zip"
        val size = file?.sizeBytes ?: item.sizeBytes
        val fid = file?.id ?: 0L
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                runCatching {
                    engine.enqueueDeviceDownload(item.kind, item.id, fid, name, size, destDir, file?.md5, null)
                }
            }
            res.onSuccess {
                DownloadForegroundService.start(ctx)
                _ui.update { it.copy(deviceDownloads = engine.listDeviceDownloads()) }
                showToast("Downloading $name")
            }.onFailure { e -> showToast(e.message ?: "Download failed to start") }
        }
    }

    fun pauseDeviceDownload(id: String) {
        engine.pauseDeviceDownload(id)
        _ui.update { it.copy(deviceDownloads = engine.listDeviceDownloads()) }
    }

    fun resumeDeviceDownload(id: String) {
        engine.resumeDeviceDownload(id)
        DownloadForegroundService.start(getApplication())
        _ui.update { it.copy(deviceDownloads = engine.listDeviceDownloads()) }
    }

    fun pauseAllDeviceDownloads() {
        engine.pauseAllDeviceDownloads()
        _ui.update { it.copy(deviceDownloads = engine.listDeviceDownloads()) }
    }

    fun resumeAllDeviceDownloads() {
        engine.resumeAllDeviceDownloads()
        DownloadForegroundService.start(getApplication())
        _ui.update { it.copy(deviceDownloads = engine.listDeviceDownloads()) }
    }

    fun removeDeviceDownloadFromList(id: String) {
        engine.removeDeviceDownloadFromList(id)
        _ui.update { it.copy(deviceDownloads = engine.listDeviceDownloads()) }
        showToast("Removed from list (file kept on device)")
    }

    fun clearCompletedDownloadsFromList() {
        engine.clearCompletedDeviceDownloads()
        _ui.update { it.copy(deviceDownloads = engine.listDeviceDownloads()) }
        showToast("Cleared completed entries")
    }

    fun verifyDownloadedFileMd5(task: DeviceDownloadTask) {
        viewModelScope.launch {
            showToast("Verifying file integrity...")
            val hash = withContext(Dispatchers.IO) { runCatching { engine.verifyLocalFileMd5(task.destPath) }.getOrNull() }
            if (hash == null) {
                showToast("Could not read local file")
                return@launch
            }
            val expected = task.expectedMd5
            val ok = expected.isNullOrBlank() || hash.equals(expected, ignoreCase = true)
            _ui.update { cur ->
                cur.copy(deviceDownloads = cur.deviceDownloads.map { if (it.id == task.id) it.copy(verifiedOk = ok) else it })
            }
            showToast(if (ok) "MD5 Verified ✓" else "MD5 mismatch — file may be corrupted")
        }
    }

    fun sendToCloud(provider: String, item: LibraryItem, fileId: Long? = null, zip: Boolean = false) {
        val tb = _ui.value.torboxSettings
        val tok = when (provider.lowercase()) {
            "gofile" -> tb.gofileApiKey.ifBlank { null }
            "pixeldrain" -> tb.pixeldrainApiKey.ifBlank { null }
            "1fichier", "onefichier" -> tb.onefichierApiKey.ifBlank { null }
            else -> null
        }
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                runCatching { engine.sendToCloud(provider, item.kind, item.id, fileId, zip, tok) }
            }
            res.onSuccess { msg ->
                showToast(msg)
                refreshCloudJobs()
            }.onFailure { e -> showToast(e.message ?: "Cloud transfer failed") }
        }
    }

    fun cancelCloudJob(jobId: Long) {
        val prev = _ui.value.cloudJobs
        _ui.update { it.copy(cloudJobs = it.cloudJobs.filterNot { j -> j.id == jobId }) }
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) { runCatching { engine.cancelCloudJob(jobId) } }
            res.onSuccess { showToast(it) }.onFailure { e ->
                _ui.update { it.copy(cloudJobs = prev) }
                showToast(e.message ?: "Could not cancel cloud job")
            }
        }
    }

    // =========================================================================
    // WATCH CATALOG, DETAILS & ADDONS (STRICT ZERO API-KEY ISOLATION)
    // =========================================================================

    private fun enrichLibraryPosters(items: List<LibraryItem>, force: Boolean = false) {
        val st = _ui.value
        val addonUrls = st.prefs.userWatchAddons.filter { it.enabled }.map { it.manifestUrl }
        val cinemeta = st.prefs.cinemetaEnabled
        if (!cinemeta && addonUrls.isEmpty()) return
        val existing = if (force) emptyMap() else st.libraryPosters
        val candidates = items.filter { it.downloadFinished && it.files.any { f -> f.isVideo } && !existing.containsKey(it.id) }.take(12)
        if (candidates.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            val updates = mutableMapOf<Long, WatchCatalogItem>()
            for (item in candidates) {
                val query = item.cleanTitle.ifBlank { item.name }.take(40)
                val hit = runCatching { engine.fetchWatchCatalog("movie", query, addonUrls, cinemeta).firstOrNull() }.getOrNull()
                    ?: runCatching { engine.fetchWatchCatalog("series", query, addonUrls, cinemeta).firstOrNull() }.getOrNull()
                if (hit != null) updates[item.id] = hit
            }
            if (updates.isNotEmpty()) {
                _ui.update { cur -> cur.copy(libraryPosters = cur.libraryPosters + updates) }
            }
        }
    }

    private fun reloadWatchSources(overrideAddonUrls: List<String>? = null, overrideCinemeta: Boolean? = null) {
        _ui.update { it.copy(libraryPosters = emptyMap(), watchSearchResults = null) }
        loadWatchCatalogIfNeeded(force = true, overrideAddonUrls = overrideAddonUrls, overrideCinemeta = overrideCinemeta)
        enrichLibraryPosters(_ui.value.library, force = true)
    }

    fun loadWatchCatalogIfNeeded(
        force: Boolean = false,
        overrideAddonUrls: List<String>? = null,
        overrideCinemeta: Boolean? = null
    ) {
        if (!_ui.value.prefs.watchEnabled) return
        val addonUrls = overrideAddonUrls ?: _ui.value.prefs.userWatchAddons.filter { it.enabled }.map { it.manifestUrl }
        val cinemeta = overrideCinemeta ?: _ui.value.prefs.cinemetaEnabled
        if (!cinemeta && addonUrls.isEmpty()) {
            _ui.update { it.copy(watchMovies = emptyList(), watchSeries = emptyList(), watchLoading = false) }
            return
        }
        if (!force && _ui.value.watchMovies.isNotEmpty() && _ui.value.watchSeries.isNotEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            _ui.update { it.copy(watchLoading = true) }
            val movies = runCatching { engine.fetchWatchCatalog("movie", null, addonUrls, cinemeta) }.getOrDefault(emptyList())
            val series = runCatching { engine.fetchWatchCatalog("series", null, addonUrls, cinemeta) }.getOrDefault(emptyList())
            _ui.update { it.copy(watchMovies = movies, watchSeries = series, watchLoading = false) }
        }
    }

    fun searchWatchCatalog(query: String) {
        val q = query.trim()
        if (q.isEmpty()) {
            _ui.update { it.copy(watchSearchResults = null) }
            return
        }
        val addonUrls = _ui.value.prefs.userWatchAddons.filter { it.enabled }.map { it.manifestUrl }
        val cinemeta = _ui.value.prefs.cinemetaEnabled
        viewModelScope.launch(Dispatchers.IO) {
            _ui.update { it.copy(watchLoading = true) }
            val m = runCatching { engine.fetchWatchCatalog("movie", q, addonUrls, cinemeta) }.getOrDefault(emptyList())
            val s = runCatching { engine.fetchWatchCatalog("series", q, addonUrls, cinemeta) }.getOrDefault(emptyList())
            _ui.update { it.copy(watchSearchResults = m + s, watchLoading = false) }
        }
    }

    fun loadWatchDetail(mediaType: String, contentId: String, season: Int = 1, episode: Int = 1) {
        viewModelScope.launch(Dispatchers.IO) {
            _ui.update { it.copy(watchLoading = true, watchDetail = null, watchStreams = emptyList()) }
            val enabledUrls = _ui.value.prefs.userWatchAddons.filter { it.enabled }.map { it.manifestUrl }
            val cinemeta = _ui.value.prefs.cinemetaEnabled
            val detail = runCatching { engine.fetchWatchDetail(mediaType, contentId, enabledUrls, cinemeta) }.getOrNull()
            _ui.update { it.copy(watchDetail = detail) }

            val canonicalImdbId = detail?.item?.externalImdbId?.takeIf { it.startsWith("tt") }
                ?: contentId.takeIf { it.startsWith("tt") }
            val titleNeedle = detail?.item?.title?.lowercase()?.trim() ?: ""
            val postersMap = _ui.value.libraryPosters

            val libStreams = _ui.value.library.filter { lib ->
                if (!lib.downloadFinished) return@filter false
                val meta = postersMap[lib.id]
                val idMatch = meta != null && (meta.imdbId == contentId || (canonicalImdbId != null && (meta.imdbId == canonicalImdbId || meta.externalImdbId == canonicalImdbId)))
                val titleMatch = titleNeedle.length >= 3 && (lib.cleanTitle.lowercase().contains(titleNeedle) || lib.name.lowercase().contains(titleNeedle))
                idMatch || titleMatch
            }.mapNotNull { lib ->
                val bestVid = lib.files.filter { it.isVideo }.maxByOrNull { it.sizeBytes } ?: return@mapNotNull null
                WatchStreamCandidate(
                    id = "lib-${lib.id}-${bestVid.id}",
                    sourceName = "Your Library",
                    title = bestVid.shortName,
                    quality = lib.badges.firstOrNull() ?: "Ready",
                    sizeLabel = lib.badges.joinToString(" · "),
                    infoHash = lib.hash,
                    fileIdx = null,
                    directUrl = null,
                    cachedInstant = true,
                    inLibraryItemId = lib.id,
                    inLibraryFileId = bestVid.id,
                    kind = lib.kind
                )
            }

            val addonStreams = if (enabledUrls.isNotEmpty()) {
                runCatching {
                    engine.queryUserWatchAddons(enabledUrls, mediaType, contentId, canonicalImdbId, season, episode)
                }.getOrDefault(emptyList())
            } else emptyList()

            _ui.update { it.copy(watchStreams = libStreams + addonStreams, watchLoading = false) }
        }
    }

    fun playWatchStream(stream: WatchStreamCandidate, metaTitle: String, posterUrl: String) {
        viewModelScope.launch {
            if (stream.inLibraryItemId != null && stream.inLibraryFileId != null) {
                val item = _ui.value.library.firstOrNull { it.id == stream.inLibraryItemId }
                val file = item?.files?.firstOrNull { it.id == stream.inLibraryFileId }
                if (item != null && file != null) {
                    playLibraryFile(item, file)
                    return@launch
                }
            }
            val direct = stream.directUrl
            if (!direct.isNullOrBlank()) {
                recordContinueWatching(
                    ContinueWatchingEntry(
                        id = stream.id,
                        title = metaTitle,
                        subtitle = stream.quality,
                        posterUrl = posterUrl,
                        progress = 0.35f,
                        mediaType = "movie",
                        imdbId = "",
                        itemId = 0L,
                        fileId = 0L
                    )
                )
                launchExternalVideoPlayer(getApplication(), direct, metaTitle)
                return@launch
            }
            val iHash = stream.infoHash
            if (!iHash.isNullOrBlank()) {
                showToast("Adding instant stream to TorBox...")
                val magnet = "magnet:?xt=urn:btih:$iHash"
                val added = withContext(Dispatchers.IO) {
                    runCatching { engine.createTorrentMagnet(magnet, metaTitle, 1, false, false, false) }
                }
                added.onSuccess {
                    refreshAll(bypassCache = true, showSpinner = false)
                    val matched = withContext(Dispatchers.IO) {
                        runCatching { engine.getUnifiedLibrary(true) }.getOrDefault(emptyList())
                            .firstOrNull { it.hash.equals(iHash, ignoreCase = true) }
                    }
                    val vid = matched?.files?.filter { it.isVideo }?.maxByOrNull { it.sizeBytes }
                    if (matched != null && vid != null) playLibraryFile(matched, vid)
                    else showToast("Added to your TorBox library")
                }.onFailure { e -> showToast(e.message ?: "Could not start stream") }
            }
        }
    }

    private fun recordContinueWatching(entry: ContinueWatchingEntry) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { engine.recordContinueWatching(entry) }.onSuccess { updated ->
                _ui.update { it.copy(prefs = updated) }
            }
        }
    }

    fun inspectWatchAddonUrl(rawUrl: String): AddonValidation =
        validateWatchAddonUrl(rawUrl, vault.loadApiKey())

    fun confirmAndAddWatchAddon(normalizedUrl: String, fallbackName: String) {
        viewModelScope.launch {
            val manifest = withContext(Dispatchers.IO) { runCatching { engine.fetchAddonManifest(normalizedUrl) }.getOrNull() }
            val name = manifest?.name?.ifBlank { fallbackName } ?: fallbackName
            val addon = UserWatchAddon(
                id = "addon-${System.currentTimeMillis()}",
                name = name,
                manifestUrl = normalizedUrl,
                enabled = true,
                description = manifest?.description.orEmpty(),
                supportsCatalog = manifest?.supportsCatalog ?: false,
                supportsMeta = manifest?.supportsMeta ?: false,
                supportsStream = manifest?.supportsStream ?: true
            )
            val updated = withContext(Dispatchers.IO) { runCatching { engine.addWatchAddon(addon) }.getOrNull() } ?: return@launch
            _ui.update { it.copy(prefs = updated) }
            val caps = listOfNotNull(
                "Catalog".takeIf { addon.supportsCatalog },
                "Meta".takeIf { addon.supportsMeta },
                "Stream".takeIf { addon.supportsStream }
            ).joinToString(" · ")
            showToast(if (caps.isNotEmpty()) "Added $name ($caps)" else "Added $name")
            if (addon.supportsCatalog || addon.supportsMeta || manifest == null) {
                reloadWatchSources(overrideAddonUrls = updated.userWatchAddons.filter { it.enabled }.map { it.manifestUrl })
            }
        }
    }

    fun toggleWatchAddon(id: String, enabled: Boolean) {
        viewModelScope.launch {
            val updated = withContext(Dispatchers.IO) { runCatching { engine.toggleWatchAddon(id, enabled) }.getOrNull() } ?: return@launch
            _ui.update { it.copy(prefs = updated) }
            reloadWatchSources(overrideAddonUrls = updated.userWatchAddons.filter { it.enabled }.map { it.manifestUrl })
        }
    }

    fun moveWatchAddonUp(id: String) {
        viewModelScope.launch {
            val updated = withContext(Dispatchers.IO) { runCatching { engine.moveWatchAddon(id, -1) }.getOrNull() } ?: return@launch
            _ui.update { it.copy(prefs = updated) }
            reloadWatchSources(overrideAddonUrls = updated.userWatchAddons.filter { it.enabled }.map { it.manifestUrl })
        }
    }

    fun removeWatchAddon(id: String) {
        viewModelScope.launch {
            val updated = withContext(Dispatchers.IO) { runCatching { engine.removeWatchAddon(id) }.getOrNull() } ?: return@launch
            _ui.update { it.copy(prefs = updated) }
            showToast("Addon removed")
            reloadWatchSources(overrideAddonUrls = updated.userWatchAddons.filter { it.enabled }.map { it.manifestUrl })
        }
    }

    // =========================================================================
    // SETTINGS, ACCOUNT, BILLING, RSS, TAGS, TRACKERS, TOOLS
    // =========================================================================

    private fun loadSettingsPageData(page: String) {
        viewModelScope.launch(Dispatchers.IO) {
            when (page) {
                "subscription" -> {
                    val subs = runCatching { engine.getSubscriptions() }.getOrNull()
                    val stats = runCatching { engine.getUserStats("day") }.getOrNull()
                    _ui.update { s -> s.copy(subscriptions = subs ?: s.subscriptions, userStats = stats ?: s.userStats) }
                }
                "account" -> {
                    val tx = runCatching { engine.getTransactions() }.getOrNull()
                    val ref = runCatching { engine.getReferralData() }.getOrNull()
                    _ui.update { s -> s.copy(transactions = tx ?: s.transactions, referralData = ref ?: s.referralData) }
                }
                "cdn" -> loadCdnNodes(forceRefresh = true)
                "rssTools", "rssTags", "advanced" -> {
                    val rss = runCatching { engine.getRssFeeds() }.getOrNull()
                    val tags = runCatching { engine.getTags() }.getOrNull()
                    val hosters = runCatching { engine.getHosters() }.getOrNull()
                    val usenet = runCatching { engine.getUsenetProviderInfo() }.getOrNull()
                    _ui.update { s ->
                        s.copy(
                            rssFeeds = rss ?: s.rssFeeds,
                            tags = tags ?: s.tags,
                            hosters = hosters ?: s.hosters,
                            usenetProvider = usenet ?: s.usenetProvider
                        )
                    }
                }
                "watchHub", "watchTracking" -> {
                    val tr = runCatching { engine.getOauthTrackers() }.getOrNull()
                    _ui.update { s -> s.copy(oauthTrackers = tr ?: s.oauthTrackers) }
                }
                "status" -> {
                    val st = runCatching { engine.getServiceStatus() }.getOrNull()
                    _ui.update { s -> s.copy(serviceStatus = st ?: s.serviceStatus) }
                }
            }
        }
    }

    fun updateTorBoxSetting(patchJson: String, successMsg: String = "Saved to TorBox") {
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) { runCatching { engine.updateUserSettingsJson(patchJson) } }
            res.onSuccess {
                showToast(successMsg)
                val prof = withContext(Dispatchers.IO) { runCatching { engine.verifyAndGetProfile(null) }.getOrNull() }
                if (prof != null) {
                    _ui.update { it.copy(profile = prof, torboxSettings = parseTorboxSettings(prof.settingsJson)) }
                    persistSnapshotAsync()
                }
            }.onFailure { e -> showToast(e.message ?: "Update failed") }
        }
    }

    fun downloadTransactionPdf(tx: TransactionRecord) {
        viewModelScope.launch {
            showToast("Fetching invoice PDF...")
            val res = withContext(Dispatchers.IO) { runCatching { engine.getTransactionPdf(tx.id) } }
            res.onSuccess { bytes ->
                openOrShareTempBytes(
                    context = getApplication(),
                    fileName = "TorBox-Invoice-${tx.id.takeLast(8)}.pdf",
                    mimeType = "application/pdf",
                    bytes = bytes,
                    chooserTitle = "Open Invoice PDF"
                )
            }.onFailure { e -> showToast(e.message ?: "Could not download invoice PDF") }
        }
    }

    fun applyReferralCode(code: String) {
        val clean = code.trim()
        if (clean.isEmpty()) return
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) { runCatching { engine.addReferralCode(clean) } }
            res.onSuccess { msg ->
                showToast(msg)
                loadSettingsPageData("account")
            }.onFailure { e -> showToast(e.message ?: "Could not apply referral code") }
        }
    }

    fun requestDeleteCode() {
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) { runCatching { engine.requestConfirmationCode() } }
            res.onSuccess { showToast(it) }.onFailure { showToast(it.message ?: "Could not send email") }
        }
    }

    fun confirmDeleteAccount(code: String) {
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) { runCatching { engine.deleteAccount(code) } }
            res.onSuccess {
                showToast("Account deleted")
                signOut()
            }.onFailure { showToast(it.message ?: "Account deletion failed") }
        }
    }

    fun sendTestNotification() {
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) { runCatching { engine.sendTestNotification() } }
            res.onSuccess { showToast(it) }.onFailure { showToast(it.message ?: "Test failed") }
        }
    }

    fun clearNotification(id: Long?) {
        val prev = _ui.value.notifications
        _ui.update { s ->
            s.copy(notifications = if (id == null) emptyList() else s.notifications.filterNot { it.id == id })
        }
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) { runCatching { engine.clearNotifications(id) } }
            res.onSuccess {
                showToast(if (id == null) "Notifications cleared" else "Notification dismissed")
                persistSnapshotAsync()
            }.onFailure { e ->
                _ui.update { it.copy(notifications = prev) }
                showToast(e.message ?: "Failed to clear")
            }
        }
    }

    fun addRssFeed(url: String, name: String, doRegex: String?, dontRegex: String?, kind: ItemKind) {
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                runCatching { engine.addRssFeed(url, name, doRegex, dontRegex, 60, kind) }
            }
            res.onSuccess { msg ->
                showToast(msg)
                loadSettingsPageData("rssTools")
            }.onFailure { showToast(it.message ?: "Could not add RSS feed") }
        }
    }

    fun modifyRssFeed(
        rssFeedId: Long,
        name: String?,
        doRegex: String?,
        dontRegex: String?,
        scanInterval: Int?,
        kind: ItemKind
    ) {
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                runCatching { engine.modifyRssFeed(rssFeedId, name, doRegex, dontRegex, scanInterval, kind) }
            }
            res.onSuccess { msg ->
                showToast(msg)
                loadSettingsPageData("rssTools")
            }.onFailure { showToast(it.message ?: "Could not update RSS feed") }
        }
    }

    fun loadRssFeedItems(rssFeedId: Long) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { engine.getRssFeedItems(rssFeedId) }.onSuccess { entries ->
                _ui.update { it.copy(rssItemsByFeed = it.rssItemsByFeed + (rssFeedId to entries)) }
            }
        }
    }

    fun controlRssFeed(id: Long, op: String) {
        val prev = _ui.value.rssFeeds
        if (op == "delete") {
            _ui.update { it.copy(rssFeeds = it.rssFeeds.filterNot { f -> f.id == id }) }
        }
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) { runCatching { engine.controlRssFeed(id, op) } }
            res.onSuccess { msg ->
                showToast(msg)
                loadSettingsPageData("rssTools")
            }.onFailure { e ->
                if (op == "delete") _ui.update { it.copy(rssFeeds = prev) }
                showToast(e.message ?: "RSS action failed")
            }
        }
    }

    fun renameTag(tagId: Long, newName: String) {
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) { runCatching { engine.editTag(tagId, newName) } }
            res.onSuccess { msg ->
                showToast(msg)
                loadSettingsPageData("rssTools")
            }.onFailure { showToast(it.message ?: "Could not rename tag") }
        }
    }

    fun deleteTag(tagId: Long) {
        val prev = _ui.value.tags
        _ui.update { it.copy(tags = it.tags.filterNot { t -> t.id == tagId }) }
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) { runCatching { engine.deleteTag(tagId) } }
            res.onSuccess { showToast(it) }.onFailure { e ->
                _ui.update { it.copy(tags = prev) }
                showToast(e.message ?: "Could not delete tag")
            }
        }
    }

    fun disconnectTracker(provider: String) {
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) { runCatching { engine.disconnectOauthTracker(provider) } }
            res.onSuccess {
                showToast(it)
                loadSettingsPageData("watchHub")
            }.onFailure { showToast(it.message ?: "Failed to disconnect") }
        }
    }

    fun resetUsenetPassword() {
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) { runCatching { engine.resetUsenetPassword() } }
            res.onSuccess {
                showToast("Usenet password rotated")
                loadSettingsPageData("rssTools")
            }.onFailure { showToast(it.message ?: "Reset failed") }
        }
    }

    // =========================================================================
    // TORBOX AI ASSISTANT (LIVE SSE STREAMING)
    // =========================================================================

    fun openAiAssistantWithPrompt(prompt: String) {
        openSubRoute(SubRoute.AiAssistant)
        startNewAiChat()
        sendAiPrompt(prompt)
    }

    fun startNewAiChat() {
        _aiState.update {
            it.copy(
                aiSessionId = null,
                aiSessionTitle = "",
                aiMessages = emptyList(),
                aiActiveTool = null,
                aiErrorBanner = null
            )
        }
    }

    fun clearAiErrorBanner() {
        _aiState.update { it.copy(aiErrorBanner = null) }
    }

    fun sendAiPrompt(prompt: String, files: List<AssistantAttachment> = emptyList()) {
        val text = prompt.trim()
        if ((text.isEmpty() && files.isEmpty()) || _aiState.value.aiBusy) return
        val userMsg = AiChatMessage(isUser = true, text = text, attachments = files.map { it.name })
        val assistantMsgId = java.util.UUID.randomUUID().toString()
        val placeholderMsg = AiChatMessage(id = assistantMsgId, isUser = false, text = "", isStreaming = true)
        val activeSid = _aiState.value.aiSessionId

        viewModelScope.launch {
            _aiState.update {
                it.copy(
                    aiBusy = true,
                    aiActiveTool = null,
                    aiErrorBanner = null,
                    aiSessionTitle = it.aiSessionTitle.ifBlank { text.take(44) },
                    aiMessages = it.aiMessages + userMsg + placeholderMsg
                )
            }
            val callback = object : AssistantStreamCallback {
                override fun onSession(sessionId: String) {
                    if (sessionId.isNotBlank()) _aiState.update { it.copy(aiSessionId = sessionId) }
                }
                override fun onTool(toolName: String) {
                    _aiState.update { s ->
                        s.copy(
                            aiActiveTool = toolName,
                            aiMessages = s.aiMessages.map { m ->
                                if (m.id == assistantMsgId && toolName !in m.toolsUsed) m.copy(toolsUsed = m.toolsUsed + toolName) else m
                            }
                        )
                    }
                }
                override fun onTextDelta(delta: String) {
                    if (delta.isEmpty()) return
                    _aiState.update { s ->
                        s.copy(aiMessages = s.aiMessages.map { m -> if (m.id == assistantMsgId) m.copy(text = m.text + delta) else m })
                    }
                }
                override fun onSupport(supportId: String) {
                    _aiState.update { s ->
                        s.copy(aiMessages = s.aiMessages.map { m -> if (m.id == assistantMsgId) m.copy(supportId = supportId) else m })
                    }
                }
                override fun onUsage(usedPercent: Double, resetsAt: String?) {
                    _aiState.update { s ->
                        s.copy(aiUsage = AssistantUsage(usedPercent, resetsAt ?: s.aiUsage?.resetAt, false))
                    }
                }
            }

            val res = withContext(Dispatchers.IO) { runCatching { engine.chatAssistantStream(text, activeSid, files, callback) } }
            res.onSuccess { reply ->
                _aiState.update { s ->
                    s.copy(
                        aiBusy = false,
                        aiActiveTool = null,
                        aiSessionId = reply.sessionId.ifBlank { s.aiSessionId },
                        aiUsage = reply.usagePercent?.let { pct ->
                            AssistantUsage(pct, reply.usageReset ?: s.aiUsage?.resetAt, false)
                        } ?: s.aiUsage,
                        aiMessages = s.aiMessages.map { m ->
                            if (m.id == assistantMsgId) {
                                m.copy(
                                    text = reply.text.ifBlank { m.text },
                                    toolsUsed = if (reply.toolsUsed.isNotEmpty()) reply.toolsUsed else m.toolsUsed,
                                    supportId = reply.supportId ?: m.supportId,
                                    isStreaming = false
                                )
                            } else m
                        }
                    )
                }
                loadAiConversations()
                loadAiUsage()
            }.onFailure { e ->
                val apiErr = e as? BoxviException.Api
                val friendly = when {
                    apiErr?.status?.toInt() == 429 -> apiErr.message.ifBlank {
                        "Rate limit reached (5 messages/min or daily limit). Please wait a moment."
                    }
                    else -> e.message ?: "Request failed"
                }
                _aiState.update { s ->
                    s.copy(
                        aiBusy = false,
                        aiActiveTool = null,
                        aiErrorBanner = if (apiErr?.status?.toInt() == 429) friendly else s.aiErrorBanner,
                        aiMessages = s.aiMessages.map { m ->
                            if (m.id == assistantMsgId) {
                                m.copy(text = m.text.ifBlank { friendly }, isStreaming = false, isError = m.text.isBlank())
                            } else m
                        }
                    )
                }
            }
        }
    }

    fun loadAiUsage() {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { engine.getAssistantUsage() }.onSuccess { u -> _aiState.update { it.copy(aiUsage = u) } }
        }
    }

    fun loadAiConversations() {
        viewModelScope.launch(Dispatchers.IO) {
            _aiState.update { it.copy(aiLoadingHistory = true) }
            runCatching { engine.listAssistantConversations() }.onSuccess { list ->
                _aiState.update { it.copy(aiConversations = list, aiLoadingHistory = false) }
            }.onFailure { _aiState.update { it.copy(aiLoadingHistory = false) } }
        }
    }

    fun openAiConversation(sessionId: String) {
        viewModelScope.launch {
            _aiState.update { it.copy(aiLoadingHistory = true, aiErrorBanner = null, aiActiveTool = null) }
            val res = withContext(Dispatchers.IO) { runCatching { engine.getAssistantConversation(sessionId, null) } }
            res.onSuccess { detail ->
                if (detail != null) {
                    val mapped = detail.messages.map { m ->
                        AiChatMessage(
                            id = m.id.ifBlank { java.util.UUID.randomUUID().toString() },
                            isUser = m.role.equals("user", ignoreCase = true),
                            text = m.text,
                            supportId = if (!m.role.equals("user", ignoreCase = true)) detail.supportId else null
                        )
                    }
                    _aiState.update {
                        it.copy(
                            aiLoadingHistory = false,
                            aiSessionId = detail.id,
                            aiSessionTitle = detail.title,
                            aiMessages = mapped
                        )
                    }
                } else {
                    _aiState.update { it.copy(aiLoadingHistory = false) }
                }
            }.onFailure { e ->
                _aiState.update { it.copy(aiLoadingHistory = false) }
                showToast(e.message ?: "Could not load conversation")
            }
        }
    }

    fun deleteAiConversation(sessionId: String) {
        viewModelScope.launch {
            val prev = _aiState.value.aiConversations
            _aiState.update { s ->
                val reset = s.aiSessionId == sessionId
                s.copy(
                    aiConversations = s.aiConversations.filterNot { it.id == sessionId },
                    aiSessionId = if (reset) null else s.aiSessionId,
                    aiSessionTitle = if (reset) "" else s.aiSessionTitle,
                    aiMessages = if (reset) emptyList() else s.aiMessages
                )
            }
            showToast("Conversation deleted")
            val res = withContext(Dispatchers.IO) { runCatching { engine.deleteAssistantConversation(sessionId) } }
            res.onFailure { e ->
                _aiState.update { it.copy(aiConversations = prev) }
                showToast(e.message ?: "Could not delete conversation")
            }
        }
    }

    fun deleteAllAiConversations() {
        viewModelScope.launch {
            val prev = _aiState.value.aiConversations
            _aiState.update {
                it.copy(aiConversations = emptyList(), aiSessionId = null, aiSessionTitle = "", aiMessages = emptyList())
            }
            showToast("All conversations deleted")
            val res = withContext(Dispatchers.IO) { runCatching { engine.deleteAllAssistantConversations() } }
            res.onFailure { e ->
                _aiState.update { it.copy(aiConversations = prev) }
                showToast(e.message ?: "Could not clear conversations")
            }
        }
    }

    // =========================================================================
    // RUST-PERSISTED LOCAL PREFERENCES
    // =========================================================================

    fun setPalette(id: String) = updatePrefs { it.copy(palette = id) }
    fun setWatchEnabled(v: Boolean) = updatePrefs { it.copy(watchEnabled = v) }
    fun setCleanTitles(v: Boolean) = updatePrefs { it.copy(cleanTitles = v) }
    fun setHaptics(v: Boolean) = updatePrefs { it.copy(hapticsEnabled = v) }
    fun setBiometricLock(v: Boolean) = updatePrefs { it.copy(biometricLock = v) }
    fun setHideInRecents(v: Boolean) = updatePrefs { it.copy(hideInRecents = v) }
    fun setSpeedLimit(mbps: Int) = updatePrefs { it.copy(speedLimitMbps = mbps.coerceAtLeast(0)) }
    fun setWifiOnly(v: Boolean) = updatePrefs { it.copy(wifiOnly = v) }
    fun setChargingOnly(v: Boolean) = updatePrefs { it.copy(chargingOnly = v) }
    fun setNightSchedule(v: Boolean) = updatePrefs { it.copy(nightSchedule = v) }
    fun setAutoVerifyMd5(v: Boolean) = updatePrefs { it.copy(autoVerifyMd5 = v) }
    fun setMaxConcurrent(v: Int) = updatePrefs { it.copy(maxConcurrent = v.coerceIn(1, 3)) }
    fun dismissBatteryBanner() = updatePrefs { it.copy(batteryBannerDismissed = true) }

    fun setPhoneCloudAlerts(v: Boolean) {
        updatePrefs { it.copy(phoneCloudAlerts = v) }
        val hasActive = _ui.value.library.any { it.isActive }
        CloudTransferCheckJobService.syncSchedule(getApplication(), _ui.value.isSignedIn && v && hasActive)
    }

    fun setPhoneDeviceAlerts(v: Boolean) = updatePrefs { it.copy(phoneDeviceAlerts = v) }

    fun setCinemetaEnabled(v: Boolean) {
        updatePrefs { it.copy(cinemetaEnabled = v) }
        reloadWatchSources(overrideCinemeta = v)
    }

    fun clearLocalCache() {
        engine.clearLinkCache()
        runCatching { getApplication<Application>().cacheDir.deleteRecursively() }
        showToast("Local cache cleared")
    }
}

private data class TenTuple<A, B, C, D, E, F, G, H, I, J>(
    val a: A,
    val b: B,
    val c: C,
    val d: D,
    val e: E,
    val f: F,
    val g: G,
    val h: H,
    val i: I,
    val j: J
)
