package dev.boxvi.android.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.boxvi.android.BoxviApp
import dev.boxvi.android.BuildConfig
import dev.boxvi.android.core.*
import dev.boxvi.android.data.BoxviPrefsState
import dev.boxvi.android.data.ContinueWatchingEntry
import dev.boxvi.android.data.UserWatchAddon
import dev.boxvi.android.service.DownloadForegroundService
import dev.boxvi.android.ui.components.MainTab
import dev.boxvi.android.util.getAvailableStorageBytes
import dev.boxvi.android.util.getBoxviDownloadDir
import dev.boxvi.android.util.isIgnoringBatteryOptimizations
import dev.boxvi.android.util.launchExternalVideoPlayer
import dev.boxvi.android.util.launchM3uPlaylist
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import java.io.File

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
    val devDownHist: List<Float> = List(16) { 0f }
) {
    val hasNonZero: Boolean
        get() = tbDownHist.any { it > 0.0001f } || tbUpHist.any { it > 0.0001f } || devDownHist.any { it > 0.0001f }
}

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
    val prefs: BoxviPrefsState = BoxviPrefsState(),
    val profile: UserProfile? = null,
    val apiKeyMasked: String = "",
    val library: List<LibraryItem> = emptyList(),
    val queued: List<QueuedItem> = emptyList(),
    val deviceDownloads: List<DeviceDownloadTask> = emptyList(),
    val cloudJobs: List<CloudJob> = emptyList(),
    val rssFeeds: List<RssFeedItem> = emptyList(),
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
    val speedtestServers: List<SpeedtestServer> = emptyList(),
    val lastSpeedtestMbps: Double? = null,
    val freeStorageBytes: Long = 0L,
    val batteryOptimizedIgnored: Boolean = true,
    // Watch state
    val watchMovies: List<WatchCatalogItem> = emptyList(),
    val watchSeries: List<WatchCatalogItem> = emptyList(),
    val watchSearchResults: List<WatchCatalogItem>? = null,
    val libraryPosters: Map<Long, WatchCatalogItem> = emptyMap(),
    val watchDetail: WatchDetailMeta? = null,
    val watchStreams: List<WatchStreamCandidate> = emptyList(),
    val watchLoading: Boolean = false,
    // Login state
    val loginBusy: Boolean = false,
    val loginError: String? = null,
    val deviceAuth: DeviceAuthStart? = null,
    val deviceAuthSecondsLeft: Int = 600,
    // Incoming shared link / magnet
    val pendingSharedInput: String? = null,
    // Ephemeral feedback
    val toastMessage: String? = null
) {
    val subRoute: SubRoute? get() = subRouteStack.lastOrNull()
}

class BoxviViewModel(application: Application) : AndroidViewModel(application) {
    private val engine = BoxviApp.engine
    private val vault = BoxviApp.vault
    private val prefs = BoxviApp.prefs
    private val cache = BoxviApp.cache
    private val json = Json { ignoreUnknownKeys = true }
    private val downloadLinkCache = java.util.concurrent.ConcurrentHashMap<String, Pair<Long, String>>()

    private val _ui = MutableStateFlow(BoxviUiState())
    val ui: StateFlow<BoxviUiState> = _ui.asStateFlow()

    private val _telemetry = MutableStateFlow(SpeedTelemetryState())
    val telemetry: StateFlow<SpeedTelemetryState> = _telemetry.asStateFlow()

    private val _aiState = MutableStateFlow(AiChatState())
    val aiState: StateFlow<AiChatState> = _aiState.asStateFlow()

    private val _updateState = MutableStateFlow(UpdateCheckState())
    val updateState: StateFlow<UpdateCheckState> = _updateState.asStateFlow()

    fun checkForUpdates() {
        if (!BuildConfig.UPDATE_CHECK_ENABLED) return
        if (_updateState.value.isChecking) return
        val installed = BuildConfig.VERSION_NAME.removeSuffix("-debug")
        _updateState.update {
            it.copy(
                isChecking = true,
                currentVersion = installed,
                errorMessage = null
            )
        }
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                runCatching { engine.checkReleaseStatus(installed) }
            }
            res.onSuccess { status ->
                _updateState.value = UpdateCheckState(
                    isChecking = false,
                    hasChecked = true,
                    isUpdateAvailable = status.isUpdateAvailable,
                    currentVersion = status.currentVersion.ifBlank { installed },
                    latestVersion = status.latestVersion,
                    tag = status.tag,
                    releaseUrl = status.releaseUrl,
                    publishedAt = status.publishedAt,
                    changelog = status.changelog,
                    errorMessage = null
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

    private var devicePollJob: Job? = null
    private var liveLoopJob: Job? = null

    init {
        viewModelScope.launch {
            prefs.stateFlow.collect { p ->
                engine.setDownloadSpeedLimitMbps(p.speedLimitMbps)
                _ui.update { st ->
                    val nextTab = if (!p.watchEnabled && st.activeTab == MainTab.WATCH) MainTab.HOME else st.activeTab
                    st.copy(prefs = p, activeTab = nextTab)
                }
            }
        }
        refreshDeviceSystemInfo()
        bootstrapSession()
    }

    private fun persistSnapshotAsync() {
        val s = _ui.value
        if (!s.isSignedIn) return
        viewModelScope.launch(Dispatchers.IO) {
            cache.save(
                profile = s.profile,
                library = s.library,
                notifications = s.notifications,
                serviceStatus = s.serviceStatus
            )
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
                _ui.update { it.copy(isSignedIn = false, isBootstrapping = false) }
                return@launch
            }
            engine.setApiKey(savedKey)

            // Load persisted DataStore prefs + local Home disk snapshot concurrently (typically <15 ms!)
            val (savedPrefs, cachedSnap) = withContext(Dispatchers.IO) {
                coroutineScope {
                    val pDef = async { runCatching { prefs.stateFlow.first() }.getOrNull() }
                    val cDef = async { cache.load() }
                    pDef.await() to cDef.await()
                }
            }

            if (savedPrefs != null) {
                _ui.update { it.copy(prefs = savedPrefs) }
            }

            // FAST PATH: Instant 0ms populated Home from local snapshot (stale-while-revalidate!)
            if (cachedSnap != null && (cachedSnap.profile != null || cachedSnap.library.isNotEmpty())) {
                _ui.update {
                    it.copy(
                        isSignedIn = true,
                        isBootstrapping = false,
                        profile = cachedSnap.profile ?: it.profile,
                        library = cachedSnap.library,
                        notifications = cachedSnap.notifications,
                        serviceStatus = cachedSnap.serviceStatus ?: it.serviceStatus,
                        apiKeyMasked = maskKey(savedKey),
                        deviceDownloads = engine.listDeviceDownloads()
                    )
                }
                startLiveLoops()
                refreshAll(bypassCache = false, showSpinner = false)
                loadWatchCatalogIfNeeded()
                return@launch
            }

            // FIRST-RUN PATH (no snapshot yet): fetch profile + library + notifications concurrently in 1 RTT!
            val firstLoad = withContext(Dispatchers.IO) {
                coroutineScope {
                    val profDef = async { runCatching { engine.verifyAndGetProfile(savedKey) } }
                    val libDef = async { runCatching { engine.getUnifiedLibrary(false) }.getOrNull() }
                    val notifDef = async { runCatching { engine.getNotifications() }.getOrNull() }
                    Triple(profDef.await(), libDef.await(), notifDef.await())
                }
            }
            val (profRes, firstLib, firstNotifs) = firstLoad
            profRes.onSuccess { prof ->
                _ui.update {
                    it.copy(
                        isSignedIn = true,
                        isBootstrapping = false,
                        profile = prof,
                        library = firstLib ?: it.library,
                        notifications = firstNotifs ?: it.notifications,
                        apiKeyMasked = maskKey(savedKey),
                        deviceDownloads = engine.listDeviceDownloads()
                    )
                }
                persistSnapshotAsync()
                startLiveLoops()
                refreshSecondaryData()
                if (firstLib != null && _ui.value.prefs.watchEnabled &&
                    (_ui.value.prefs.cinemetaEnabled || _ui.value.prefs.userWatchAddons.any { it.enabled })
                ) {
                    resolveLibraryPosters(firstLib)
                }
                loadWatchCatalogIfNeeded()
            }.onFailure {
                val err = it as? BoxviException.Api
                if (err != null && (err.status.toInt() == 401 || err.status.toInt() == 403)) {
                    vault.clearApiKey()
                    cache.clear()
                    engine.setApiKey(null)
                    _ui.update { s -> s.copy(isSignedIn = false, isBootstrapping = false, loginError = "Session expired. Please sign in again.") }
                } else {
                    _ui.update { s ->
                        s.copy(
                            isSignedIn = true,
                            isBootstrapping = false,
                            apiKeyMasked = maskKey(savedKey),
                            toastMessage = "Offline mode — pull to refresh when connected"
                        )
                    }
                    startLiveLoops()
                }
            }
        }
    }

    private fun startLiveLoops() {
        liveLoopJob?.cancel()
        liveLoopJob = viewModelScope.launch {
            var tick = 0
            while (isActive) {
                delay(1500)
                tick++
                val devTasks = engine.listDeviceDownloads()
                val devSpeedMb = devTasks.filter { it.status == "downloading" }.sumOf { it.speedBytesSec } / 1_000_000f
                val items = _ui.value.library
                val tbDownMb = items.filter { it.isActive }.sumOf { it.downloadSpeed } / 1_000_000f
                val tbUpMb = items.sumOf { it.uploadSpeed } / 1_000_000f

                // Emit speed graph ticks ONLY when active or decaying back to flat zero (zero idle recompositions!)
                val prevTel = _telemetry.value
                val hasTraffic = tbDownMb > 0.0001f || tbUpMb > 0.0001f || devSpeedMb > 0.0001f
                if (hasTraffic || prevTel.hasNonZero) {
                    _telemetry.value = SpeedTelemetryState(
                        tbDownHist = prevTel.tbDownHist.drop(1) + tbDownMb,
                        tbUpHist = prevTel.tbUpHist.drop(1) + tbUpMb,
                        devDownHist = prevTel.devDownHist.drop(1) + devSpeedMb
                    )
                }

                // Touch _ui ONLY when device downloads or storage actually changed
                val prevUi = _ui.value
                val devChanged = devTasks != prevUi.deviceDownloads
                val newFreeBytes = if (tick % 6 == 0) getAvailableStorageBytes(getApplication()) else prevUi.freeStorageBytes
                val storageChanged = newFreeBytes != prevUi.freeStorageBytes
                if (devChanged || storageChanged) {
                    _ui.update { s ->
                        s.copy(
                            deviceDownloads = if (devChanged) devTasks else s.deviceDownloads,
                            freeStorageBytes = newFreeBytes
                        )
                    }
                }

                // Auto-poll live TorBox transfers every ~6 seconds when active items or active cloud jobs exist
                val hasActiveCloud = items.any { it.isActive } || _ui.value.cloudJobs.any {
                    it.status == "uploading" || it.status == "preparing" || it.status == "pending"
                }
                if (tick % 4 == 0 && _ui.value.isSignedIn && hasActiveCloud) {
                    refreshLibraryQuiet()
                }
            }
        }
    }

    // =========================================================================
    // AUTHENTICATION (API Key default + Official TorBox 6-digit Quick Sign-In)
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
                _ui.update {
                    it.copy(
                        isSignedIn = true,
                        loginBusy = false,
                        loginError = null,
                        profile = prof,
                        apiKeyMasked = maskKey(clean),
                        activeTab = MainTab.HOME,
                        subRouteStack = emptyList()
                    )
                }
                startLiveLoops()
                refreshAll(bypassCache = true, showSpinner = true)
                loadWatchCatalogIfNeeded()
                showToast("Welcome to Boxvi")
            }.onFailure { e ->
                _ui.update { it.copy(loginBusy = false, loginError = e.message ?: "Invalid API key") }
            }
        }
    }

    fun startQuickSignIn() {
        stopDeviceAuth()
        viewModelScope.launch {
            _ui.update { it.copy(loginBusy = true, loginError = null) }
            val res = withContext(Dispatchers.IO) { runCatching { engine.startDeviceAuth() } }
            res.onSuccess { start ->
                _ui.update { it.copy(loginBusy = false, deviceAuth = start, deviceAuthSecondsLeft = 600) }
                devicePollJob = viewModelScope.launch {
                    var secs = 600
                    var pollTick = 0
                    val interval = start.intervalSecs.toInt().coerceAtLeast(5)
                    while (isActive && secs > 0) {
                        delay(1000)
                        secs--
                        pollTick++
                        _ui.update { it.copy(deviceAuthSecondsLeft = secs) }
                        if (pollTick % interval == 0) {
                            val poll = withContext(Dispatchers.IO) { runCatching { engine.pollDeviceAuth(start.deviceCode) }.getOrNull() }
                            val approvedTok = poll?.accessToken
                            if (poll?.status == "approved" && !approvedTok.isNullOrBlank()) {
                                signInWithApiKey(approvedTok)
                                break
                            } else if (poll?.status == "expired") {
                                _ui.update { it.copy(loginError = poll.message ?: "Code expired. Tap refresh for a new code.") }
                                break
                            }
                        }
                    }
                }
            }.onFailure { e ->
                _ui.update { it.copy(loginBusy = false, loginError = e.message ?: "Could not start Quick Sign-In") }
            }
        }
    }

    fun stopDeviceAuth() {
        devicePollJob?.cancel()
        devicePollJob = null
    }

    fun signOut() {
        stopDeviceAuth()
        liveLoopJob?.cancel()
        vault.clearApiKey()
        cache.clear()
        downloadLinkCache.clear()
        engine.setApiKey(null)
        _telemetry.value = SpeedTelemetryState()
        _aiState.value = AiChatState()
        _ui.update {
            BoxviUiState(
                isSignedIn = false,
                isBootstrapping = false,
                prefs = it.prefs,
                freeStorageBytes = it.freeStorageBytes,
                batteryOptimizedIgnored = it.batteryOptimizedIgnored,
                toastMessage = "Signed out (files on your phone were not touched)"
            )
        }
    }

    fun getRawApiKeyForSensitiveView(): String = vault.loadApiKey() ?: ""

    // =========================================================================
    // NAVIGATION & SHARED INTENTS (Full Multi-Step Stack + Tab Back Support)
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
        _ui.update { s ->
            val nextStack = if (s.subRouteStack.lastOrNull() == route) s.subRouteStack else s.subRouteStack + route
            s.copy(subRouteStack = nextStack)
        }
        when (route) {
            is SubRoute.Stats -> loadStatistics("day")
            is SubRoute.Details -> refreshSingleItem(route.kind, route.id)
            is SubRoute.WatchDetail -> loadWatchDetail(route.mediaType, route.imdbId)
            is SubRoute.SettingsPage -> loadSettingsPageData(route.page)
            else -> {}
        }
    }

    fun popSubRoute(): Boolean {
        return if (_ui.value.subRouteStack.isNotEmpty()) {
            _ui.update { it.copy(subRouteStack = it.subRouteStack.dropLast(1)) }
            true
        } else false
    }

    fun handleBackNavigation(): Boolean {
        val st = _ui.value
        return when {
            st.subRouteStack.isNotEmpty() -> {
                _ui.update { it.copy(subRouteStack = it.subRouteStack.dropLast(1)) }
                true
            }
            st.activeTab != MainTab.HOME -> {
                _ui.update { it.copy(activeTab = MainTab.HOME) }
                true
            }
            else -> false
        }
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

    /**
     * On Android 13+ (API 33+), Android/Samsung automatically displays a system clipboard popup
     * whenever ClipData is written. Suppressing Boxvi's in-app toast on copy prevents double toasts,
     * while preserving crisp in-app confirmation on Android 10–12 (API 29–32).
     */
    fun showCopyToast(msg: String) {
        if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.TIRAMISU) {
            showToast(msg)
        }
    }

    fun clearToast() {
        _ui.update { it.copy(toastMessage = null) }
    }

    // =========================================================================
    // APP-WIDE UNIFIED REFRESH (Any Pull-to-Refresh Syncs Every Tab Together!)
    // =========================================================================

    fun refreshEverything() {
        if (_ui.value.isRefreshing) return
        viewModelScope.launch {
            val startedAt = System.currentTimeMillis()
            val prevLibKeys = _ui.value.library.map { it.kind to it.id }.toSet()
            _ui.update { it.copy(isRefreshing = true, refreshProgress = 0.08f, lastRefreshError = false) }
            refreshDeviceSystemInfo()

            val prefsSnap = _ui.value.prefs
            val watchAddonUrls = prefsSnap.userWatchAddons.filter { it.enabled }.map { it.manifestUrl }
            val shouldRefreshWatch = prefsSnap.watchEnabled && (prefsSnap.cinemetaEnabled || watchAddonUrls.isNotEmpty())
            val totalTasks = if (shouldRefreshWatch) 11 else 9
            val doneTasks = java.util.concurrent.atomic.AtomicInteger(0)
            fun markStep() {
                val frac = (doneTasks.incrementAndGet().toFloat() / totalTasks.toFloat()).coerceIn(0.12f, 0.98f)
                _ui.update { if (it.isRefreshing) it.copy(refreshProgress = frac) else it }
            }

            val result = withContext(Dispatchers.IO) {
                coroutineScope {
                    val profDef = async { runCatching { engine.verifyAndGetProfile(null) }.also { markStep() } }
                    val libDef = async { runCatching { engine.getUnifiedLibrary(true) }.getOrNull().also { markStep() } }
                    val notifsDef = async { runCatching { engine.getNotifications() }.getOrNull().also { markStep() } }
                    val qDef = async { runCatching { engine.getQueuedDownloads() }.getOrNull().also { markStep() } }
                    val cjDef = async { runCatching { engine.getCloudJobs() }.getOrNull().also { markStep() } }
                    val statusDef = async { runCatching { engine.getServiceStatus() }.getOrNull().also { markStep() } }
                    val statsDef = async { runCatching { engine.getUserStats("day") }.getOrNull().also { markStep() } }
                    val rssDef = async { runCatching { engine.getRssFeeds() }.getOrNull().also { markStep() } }
                    val tagsDef = async { runCatching { engine.getTags() }.getOrNull().also { markStep() } }
                    val watchMovDef = if (shouldRefreshWatch) {
                        async { runCatching { engine.fetchWatchCatalog("movie", null, watchAddonUrls, prefsSnap.cinemetaEnabled) }.getOrNull().also { markStep() } }
                    } else null
                    val watchSerDef = if (shouldRefreshWatch) {
                        async { runCatching { engine.fetchWatchCatalog("series", null, watchAddonUrls, prefsSnap.cinemetaEnabled) }.getOrNull().also { markStep() } }
                    } else null

                    listOf(
                        profDef.await(),
                        libDef.await(),
                        notifsDef.await(),
                        qDef.await(),
                        cjDef.await(),
                        statusDef.await(),
                        statsDef.await(),
                        rssDef.await(),
                        tagsDef.await(),
                        watchMovDef?.await(),
                        watchSerDef?.await()
                    )
                }
            }

            @Suppress("UNCHECKED_CAST")
            val profRes = result[0] as Result<UserProfile>
            @Suppress("UNCHECKED_CAST")
            val lib = result[1] as List<LibraryItem>?
            @Suppress("UNCHECKED_CAST")
            val notifs = result[2] as List<TorboxNotificationItem>?
            @Suppress("UNCHECKED_CAST")
            val queued = result[3] as List<QueuedItem>?
            @Suppress("UNCHECKED_CAST")
            val cloudJobs = result[4] as List<CloudJob>?
            val status = result[5] as ServiceStatus?
            val stats = result[6] as UserStats?
            @Suppress("UNCHECKED_CAST")
            val rss = result[7] as List<RssFeedItem>?
            @Suppress("UNCHECKED_CAST")
            val tags = result[8] as List<TagRecord>?
            @Suppress("UNCHECKED_CAST")
            val watchMov = result[9] as List<WatchCatalogItem>?
            @Suppress("UNCHECKED_CAST")
            val watchSer = result[10] as List<WatchCatalogItem>?

            val authErr = profRes.exceptionOrNull() as? BoxviException.Api
            if (authErr != null && (authErr.status.toInt() == 401 || authErr.status.toInt() == 403)) {
                vault.clearApiKey()
                cache.clear()
                engine.setApiKey(null)
                _ui.update {
                    it.copy(
                        isRefreshing = false,
                        refreshProgress = 0f,
                        isSignedIn = false,
                        loginError = "Session expired. Please sign in again."
                    )
                }
                return@launch
            }

            val elapsedMs = System.currentTimeMillis() - startedAt
            if (elapsedMs < 520L) {
                delay(520L - elapsedMs)
            }

            val hadError = profRes.isFailure && lib == null
            val deltaCount = if (lib != null && prevLibKeys.isNotEmpty()) {
                lib.count { (it.kind to it.id) !in prevLibKeys }
            } else 0

            val prof = profRes.getOrNull()
            _ui.update { s ->
                s.copy(
                    isRefreshing = false,
                    refreshProgress = 1f,
                    refreshCycleId = s.refreshCycleId + 1,
                    lastRefreshDelta = deltaCount,
                    lastRefreshError = hadError,
                    profile = prof ?: s.profile,
                    library = lib ?: s.library,
                    notifications = notifs ?: s.notifications,
                    queued = queued ?: s.queued,
                    cloudJobs = cloudJobs ?: s.cloudJobs,
                    serviceStatus = status ?: s.serviceStatus,
                    userStats = stats ?: s.userStats,
                    rssFeeds = rss ?: s.rssFeeds,
                    tags = tags ?: s.tags,
                    watchMovies = watchMov?.takeIf { it.isNotEmpty() } ?: s.watchMovies,
                    watchSeries = watchSer?.takeIf { it.isNotEmpty() } ?: s.watchSeries,
                    deviceDownloads = engine.listDeviceDownloads()
                )
            }
            persistSnapshotAsync()

            if (lib != null && shouldRefreshWatch) {
                resolveLibraryPosters(lib)
            }

            when (val sub = _ui.value.subRoute) {
                is SubRoute.SettingsPage -> loadSettingsPageData(sub.page)
                is SubRoute.Details -> refreshSingleItem(sub.kind, sub.id)
                is SubRoute.Stats -> loadStatistics("day")
                else -> {}
            }
        }
    }

    // =========================================================================
    // LIVE TORBOX DATA REFRESH (Phased Parallel: Home updates in 1 RTT!)
    // =========================================================================

    fun refreshAll(bypassCache: Boolean = true, showSpinner: Boolean = true) {
        viewModelScope.launch {
            if (showSpinner) _ui.update { it.copy(isRefreshing = true) }

            // Phase 1 (Parallel core Home data — never blocked by stats/status/rss/tags!)
            val phase1 = withContext(Dispatchers.IO) {
                coroutineScope {
                    val profDef = async { runCatching { engine.verifyAndGetProfile(null) } }
                    val libDef = async { runCatching { engine.getUnifiedLibrary(bypassCache) }.getOrNull() }
                    val notifsDef = async { runCatching { engine.getNotifications() }.getOrNull() }
                    Triple(profDef.await(), libDef.await(), notifsDef.await())
                }
            }
            val (profRes, lib, notifs) = phase1

            // Detect revoked/expired API key even during silent background sync
            val authErr = profRes.exceptionOrNull() as? BoxviException.Api
            if (authErr != null && (authErr.status.toInt() == 401 || authErr.status.toInt() == 403)) {
                vault.clearApiKey()
                cache.clear()
                engine.setApiKey(null)
                _ui.update {
                    it.copy(
                        isRefreshing = false,
                        isSignedIn = false,
                        loginError = "Session expired. Please sign in again."
                    )
                }
                return@launch
            }

            val prof = profRes.getOrNull()
            _ui.update { s ->
                s.copy(
                    isRefreshing = false,
                    profile = prof ?: s.profile,
                    library = lib ?: s.library,
                    notifications = notifs ?: s.notifications,
                    deviceDownloads = engine.listDeviceDownloads()
                )
            }
            persistSnapshotAsync()

            if (lib != null && _ui.value.prefs.watchEnabled &&
                (_ui.value.prefs.cinemetaEnabled || _ui.value.prefs.userWatchAddons.any { it.enabled })
            ) {
                resolveLibraryPosters(lib)
            }

            // Phase 2 (Parallel low-priority background data)
            refreshSecondaryData()
        }
    }

    private fun refreshSecondaryData() {
        viewModelScope.launch(Dispatchers.IO) {
            coroutineScope {
                val qDef = async { runCatching { engine.getQueuedDownloads() }.getOrNull() }
                val cjDef = async { runCatching { engine.getCloudJobs() }.getOrNull() }
                val statusDef = async { runCatching { engine.getServiceStatus() }.getOrNull() }
                val statsDef = async { runCatching { engine.getUserStats("day") }.getOrNull() }
                val rssDef = async { runCatching { engine.getRssFeeds() }.getOrNull() }
                val tagsDef = async { runCatching { engine.getTags() }.getOrNull() }

                val q = qDef.await()
                val cj = cjDef.await()
                val status = statusDef.await()
                val stats = statsDef.await()
                val rss = rssDef.await()
                val tags = tagsDef.await()

                _ui.update { s ->
                    s.copy(
                        queued = q ?: s.queued,
                        cloudJobs = cj ?: s.cloudJobs,
                        serviceStatus = status ?: s.serviceStatus,
                        userStats = stats ?: s.userStats,
                        rssFeeds = rss ?: s.rssFeeds,
                        tags = tags ?: s.tags
                    )
                }
                if (status != null) persistSnapshotAsync()
            }
        }
    }

    private fun resolveLibraryPosters(
        items: List<LibraryItem>,
        forceRefresh: Boolean = false,
        overrideAddonUrls: List<String>? = null,
        overrideCinemeta: Boolean? = null
    ) {
        val readyVideos = items.filter { it.downloadFinished && it.files.any { f -> f.isVideo } }.take(12)
        if (readyVideos.isEmpty()) return
        val addonUrls = overrideAddonUrls ?: _ui.value.prefs.userWatchAddons.filter { it.enabled }.map { it.manifestUrl }
        val cinemeta = overrideCinemeta ?: _ui.value.prefs.cinemetaEnabled
        if (!cinemeta && addonUrls.isEmpty()) return

        viewModelScope.launch(Dispatchers.IO) {
            if (forceRefresh) {
                _ui.update { it.copy(libraryPosters = emptyMap()) }
            }
            val current = if (forceRefresh) mutableMapOf() else _ui.value.libraryPosters.toMutableMap()
            for (item in readyVideos) {
                if (current.containsKey(item.id)) continue
                val rawClean = item.cleanTitle
                    .replace(Regex("\\s*\\(\\d{4}\\)"), "")
                    .replace(Regex("\\s*·\\s*S\\d+E\\d+.*$"), "")
                    .replace(Regex("(?i)\\bS\\d{1,2}\\b.*$"), "")
                    .trim()
                if (rawClean.length < 2) continue
                val isLikelySeries = item.files.count { it.isVideo } >= 3 ||
                    Regex("(?i)\\bS\\d{1,2}").containsMatchIn(item.name)
                val primaryType = if (isLikelySeries) "series" else "movie"
                val fallbackType = if (isLikelySeries) "movie" else "series"
                val hit = runCatching { engine.fetchWatchCatalog(primaryType, rawClean, addonUrls, cinemeta) }
                    .getOrDefault(emptyList()).firstOrNull()
                    ?: runCatching { engine.fetchWatchCatalog(fallbackType, rawClean, addonUrls, cinemeta) }
                        .getOrDefault(emptyList()).firstOrNull()
                if (hit != null) {
                    current[item.id] = hit
                    _ui.update { it.copy(libraryPosters = current.toMap()) }
                }
            }
        }
    }

    private fun refreshLibraryQuiet() {
        viewModelScope.launch(Dispatchers.IO) {
            val lib = runCatching { engine.getUnifiedLibrary(true) }.getOrNull()
            val cj = runCatching { engine.getCloudJobs() }.getOrNull()
            _ui.update { s ->
                s.copy(
                    library = lib ?: s.library,
                    cloudJobs = cj ?: s.cloudJobs
                )
            }
        }
    }

    fun refreshSingleItem(kind: ItemKind, id: Long) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { engine.getItemDetail(kind, id) }.onSuccess { fresh ->
                _ui.update { s ->
                    val updated = s.library.map { if (it.id == fresh.id && it.kind == fresh.kind) fresh else it }
                    s.copy(library = if (updated.any { it.id == fresh.id && it.kind == fresh.kind }) updated else listOf(fresh) + updated)
                }
            }
            refreshCloudJobs()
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
            coroutineScope {
                val uDef = async { runCatching { engine.getUserStats(grouping) }.getOrNull() }
                val stDef = async { runCatching { engine.getSpeedtestServers() }.getOrNull() }
                val u = uDef.await()
                val st = stDef.await()
                _ui.update { s ->
                    s.copy(
                        userStats = u ?: s.userStats,
                        speedtestServers = st ?: s.speedtestServers
                    )
                }
            }
        }
    }

    fun runSpeedTest() {
        viewModelScope.launch {
            showToast("Testing TorBox edge speed...")
            val mbps = withContext(Dispatchers.IO) {
                val srvs = _ui.value.speedtestServers.ifEmpty {
                    runCatching { engine.getSpeedtestServers() }.getOrDefault(emptyList())
                }
                val url = srvs.firstOrNull()?.testUrl ?: return@withContext null
                runCatching { engine.runCdnSpeedtest(url) }.getOrNull()
            }
            if (mbps != null) {
                _ui.update { it.copy(lastSpeedtestMbps = mbps) }
                showToast(String.format(java.util.Locale.US, "Edge speed: %.1f MB/s", mbps))
            } else {
                showToast("Speed test unavailable right now")
            }
        }
    }

    // =========================================================================
    // SMART ADD, ITEM ACTIONS, STREAMING, DEVICE DOWNLOADS, CLOUD TRANSFERS
    // =========================================================================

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
                refreshAll(bypassCache = true)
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
            }.onFailure { e ->
                showToast(e.message ?: "Failed to add item")
            }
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
                refreshAll(bypassCache = true)
            }.onFailure { e ->
                showToast(e.message ?: "Upload failed")
            }
        }
    }

    suspend fun checkHashesCached(kind: ItemKind, hashes: List<String>): Set<String> =
        withContext(Dispatchers.IO) {
            runCatching { engine.checkCached(kind, hashes).toSet() }.getOrDefault(emptySet())
        }

    fun controlItem(kind: ItemKind, id: Long, operation: String) {
        viewModelScope.launch {
            val prevLib = _ui.value.library
            if (operation == "delete") {
                if ((_ui.value.subRoute as? SubRoute.Details)?.id == id) {
                    popSubRoute()
                }
                _ui.update { s -> s.copy(library = s.library.filterNot { it.id == id && it.kind == kind }) }
                persistSnapshotAsync()
                showToast("Removed from TorBox")
            } else if (operation == "pause" || operation == "resume") {
                val activeNext = operation == "resume"
                _ui.update { s ->
                    s.copy(
                        library = s.library.map {
                            if (it.id == id && it.kind == kind) it.copy(isActive = activeNext) else it
                        }
                    )
                }
            }
            val res = withContext(Dispatchers.IO) { runCatching { engine.controlItem(kind, id, operation) } }
            res.onSuccess { msg ->
                if (operation != "delete") {
                    showToast(msg)
                    refreshSingleItem(kind, id)
                }
            }.onFailure { e ->
                _ui.update { it.copy(library = prevLib) }
                persistSnapshotAsync()
                showToast(e.message ?: "Action failed")
            }
        }
    }

    fun controlQueued(queuedId: Long, operation: String) {
        viewModelScope.launch {
            val prevQueued = _ui.value.queued
            if (operation == "delete") {
                _ui.update { s -> s.copy(queued = s.queued.filterNot { it.id == queuedId }) }
                showToast("Removed from queue")
            }
            val res = withContext(Dispatchers.IO) { runCatching { engine.controlQueued(queuedId, operation) } }
            res.onSuccess { msg ->
                if (operation != "delete") {
                    showToast(msg)
                    refreshAll(bypassCache = true, showSpinner = false)
                }
            }.onFailure { e ->
                _ui.update { it.copy(queued = prevQueued) }
                showToast(e.message ?: "Queue action failed")
            }
        }
    }

    fun toggleAirlock(item: LibraryItem) {
        viewModelScope.launch {
            val next = !item.airlocked
            val prevLib = _ui.value.library
            _ui.update { s ->
                s.copy(
                    library = s.library.map {
                        if (it.id == item.id && it.kind == item.kind) it.copy(airlocked = next) else it
                    }
                )
            }
            persistSnapshotAsync()
            showToast(if (next) "Protected with Airlock" else "Airlock removed")
            val res = withContext(Dispatchers.IO) {
                runCatching { engine.editItem(item.kind, item.id, null, null, next) }
            }
            res.onFailure { e ->
                _ui.update { it.copy(library = prevLib) }
                persistSnapshotAsync()
                showToast(e.message ?: "Failed to update Airlock")
            }
        }
    }

    fun renameItem(item: LibraryItem, newName: String) {
        if (newName.isBlank()) return
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                runCatching { engine.editItem(item.kind, item.id, newName.trim(), null, null) }
            }
            res.onSuccess {
                showToast("Renamed")
                refreshSingleItem(item.kind, item.id)
            }.onFailure { e -> showToast(e.message ?: "Rename failed") }
        }
    }

    fun updateItemTags(item: LibraryItem, tags: List<String>) {
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                runCatching { engine.editItem(item.kind, item.id, null, tags, null) }
            }
            res.onSuccess {
                showToast("Tags updated")
                refreshSingleItem(item.kind, item.id)
            }.onFailure { e -> showToast(e.message ?: "Tag update failed") }
        }
    }

    fun reportBrokenItem(item: LibraryItem, reason: String, comment: String) {
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                runCatching { engine.reportItem(item.kind, item.id, reason, comment.ifBlank { null }) }
            }
            res.onSuccess { showToast(it) }.onFailure { e -> showToast(e.message ?: "Report failed") }
        }
    }

    fun playLibraryFile(item: LibraryItem, file: LibraryFile) {
        viewModelScope.launch {
            showToast("Preparing stream...")
            val link = withContext(Dispatchers.IO) {
                runCatching { engine.requestDownloadLink(item.kind, item.id, file.id, false, false, true) }.getOrNull()
            }
            if (link != null) {
                val posterMeta = _ui.value.libraryPosters[item.id]
                recordContinueWatching(
                    ContinueWatchingEntry(
                        id = "lib-${item.id}-${file.id}",
                        title = posterMeta?.title?.takeIf { it.isNotBlank() }
                            ?: if (_ui.value.prefs.cleanTitles) item.cleanTitle else file.shortName,
                        subtitle = item.badges.take(2).joinToString(" · ").ifEmpty { "Ready in Library" },
                        posterUrl = posterMeta?.posterUrl.orEmpty(),
                        mediaType = posterMeta?.mediaType ?: "movie",
                        imdbId = posterMeta?.imdbId.orEmpty(),
                        itemId = item.id,
                        fileId = file.id
                    )
                )
                launchExternalVideoPlayer(getApplication(), link, file.shortName)
            } else {
                showToast("Could not get stream link")
            }
        }
    }

    fun playSelectedFilesAsM3u(item: LibraryItem, files: List<LibraryFile>) {
        viewModelScope.launch {
            showToast("Building playlist...")
            val links = withContext(Dispatchers.IO) {
                runCatching { engine.requestBatchDownloadLinks(item.kind, item.id, files.map { it.id }) }
                    .getOrDefault(emptyList())
            }
            if (links.isNotEmpty()) {
                val pairs = files.zip(links).map { (f, url) -> f.shortName to url }
                launchM3uPlaylist(getApplication(), pairs)
            } else {
                showToast("Could not generate playlist links")
            }
        }
    }

    suspend fun fetchDownloadLink(
        kind: ItemKind,
        itemId: Long,
        fileId: Long?,
        zip: Boolean = false,
        permalink: Boolean = false
    ): String? {
        val cacheKey = "${kind.name}:$itemId:${fileId ?: -1}:$zip:$permalink"
        val now = System.currentTimeMillis()
        downloadLinkCache[cacheKey]?.let { (ts, cachedUrl) ->
            if (now - ts < 240_000L) return cachedUrl
        }
        return withContext(Dispatchers.IO) {
            runCatching { engine.requestDownloadLink(kind, itemId, fileId, zip, permalink, true) }
                .getOrNull()
                ?.also { fresh -> downloadLinkCache[cacheKey] = now to fresh }
        }
    }

    suspend fun fetchBatchLinks(kind: ItemKind, itemId: Long, fileIds: List<Long>): List<String> =
        withContext(Dispatchers.IO) {
            runCatching { engine.requestBatchDownloadLinks(kind, itemId, fileIds) }.getOrDefault(emptyList())
        }

    suspend fun fetchExportMagnet(torrentId: Long): String? {
        val local = _ui.value.library.firstOrNull { it.kind == ItemKind.TORRENT && it.id == torrentId }
        if (local != null && local.hash.isNotBlank()) {
            val dn = android.net.Uri.encode(local.name)
            val tr = local.tracker
                ?.takeIf { it.startsWith("http://") || it.startsWith("https://") || it.startsWith("udp://") }
                ?.let { "&tr=${android.net.Uri.encode(it)}" }
                .orEmpty()
            return "magnet:?xt=urn:btih:${local.hash}&dn=$dn$tr"
        }
        return withContext(Dispatchers.IO) {
            runCatching { engine.exportTorrentMagnet(torrentId) }.getOrNull()
        }
    }

    suspend fun fetchHlsStream(
        kind: ItemKind,
        itemId: Long,
        fileId: Long,
        audioIdx: Int = 0,
        subIdx: Int? = null,
        resIdx: Int? = null,
        scrobble: Boolean = true
    ): Result<HlsStreamResult> = withContext(Dispatchers.IO) {
        runCatching { engine.createHlsStream(kind, itemId, fileId, audioIdx, subIdx, resIdx, scrobble) }
    }

    fun startDeviceDownload(item: LibraryItem, file: LibraryFile?) {
        val ctx = getApplication<Application>()
        val dir = getBoxviDownloadDir(ctx).absolutePath
        val name = file?.shortName ?: "${item.name}.zip"
        val size = file?.sizeBytes ?: item.sizeBytes
        val fid = file?.id ?: 0L
        runCatching {
            engine.enqueueDeviceDownload(
                item.kind,
                item.id,
                fid,
                name,
                size,
                dir,
                file?.md5,
                null
            )
        }.onSuccess {
            DownloadForegroundService.start(ctx)
            _ui.update { it.copy(deviceDownloads = engine.listDeviceDownloads()) }
            showToast("Downloading to device")
        }.onFailure { e ->
            showToast(e.message ?: "Download failed to start")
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
        showToast("Paused all device downloads")
    }

    fun resumeAllDeviceDownloads() {
        engine.resumeAllDeviceDownloads()
        DownloadForegroundService.start(getApplication())
        _ui.update { it.copy(deviceDownloads = engine.listDeviceDownloads()) }
        showToast("Resumed device downloads")
    }

    fun removeDeviceDownloadFromList(id: String) {
        engine.removeDeviceDownloadFromList(id)
        _ui.update { it.copy(deviceDownloads = engine.listDeviceDownloads()) }
        showToast("Removed from list (file kept on device)")
    }

    fun clearCompletedDownloadsFromList() {
        engine.clearCompletedDeviceDownloads()
        _ui.update { it.copy(deviceDownloads = engine.listDeviceDownloads()) }
        showToast("Cleared list (files kept on device)")
    }

    fun verifyDownloadedFileMd5(task: DeviceDownloadTask) {
        viewModelScope.launch {
            showToast("Verifying file integrity...")
            val hash = withContext(Dispatchers.IO) {
                runCatching { engine.verifyLocalFileMd5(task.destPath) }.getOrNull()
            }
            if (hash == null) {
                showToast("File not found on storage")
            } else if (!task.expectedMd5.isNullOrBlank()) {
                val match = hash.equals(task.expectedMd5, ignoreCase = true)
                showToast(if (match) "Verified intact (MD5 matches)" else "Checksum mismatch — file may be incomplete")
            } else {
                showToast("MD5: ${hash.take(12)}...")
            }
        }
    }

    fun sendToCloud(provider: String, item: LibraryItem, fileId: Long? = null, zip: Boolean = false) {
        val tok = when (provider.lowercase()) {
            "gofile" -> _ui.value.prefs.gofileToken.ifBlank { null }
            "pixeldrain" -> _ui.value.prefs.pixeldrainToken.ifBlank { null }
            "1fichier" -> _ui.value.prefs.oneFichierToken.ifBlank { null }
            else -> null
        }
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                runCatching { engine.sendToCloud(provider, item.kind, item.id, fileId, zip, tok) }
            }
            res.onSuccess { msg ->
                showToast(msg)
                refreshCloudJobs()
            }.onFailure { e -> showToast(e.message ?: "Cloud upload failed") }
        }
    }

    fun cancelCloudJob(jobId: Long) {
        viewModelScope.launch {
            val prevJobs = _ui.value.cloudJobs
            _ui.update { s -> s.copy(cloudJobs = s.cloudJobs.filterNot { it.id == jobId }) }
            showToast("Cloud job cancelled")
            val res = withContext(Dispatchers.IO) { runCatching { engine.cancelCloudJob(jobId) } }
            res.onFailure { e ->
                _ui.update { it.copy(cloudJobs = prevJobs) }
                showToast(e.message ?: "Could not cancel job")
            }
        }
    }

    // =========================================================================
    // WATCH (FULL STREMIO & NUVIO ADDON PROTOCOL: CATALOG + META + STREAM)
    // =========================================================================

    private fun reloadWatchSources(
        overrideAddonUrls: List<String>? = null,
        overrideCinemeta: Boolean? = null
    ) {
        val urls = overrideAddonUrls ?: _ui.value.prefs.userWatchAddons.filter { it.enabled }.map { it.manifestUrl }
        val cinemeta = overrideCinemeta ?: _ui.value.prefs.cinemetaEnabled
        _ui.update { it.copy(watchMovies = emptyList(), watchSeries = emptyList(), watchSearchResults = null) }
        loadWatchCatalogIfNeeded(force = true, overrideAddonUrls = urls, overrideCinemeta = cinemeta)
        if (_ui.value.library.isNotEmpty()) {
            resolveLibraryPosters(
                items = _ui.value.library,
                forceRefresh = true,
                overrideAddonUrls = urls,
                overrideCinemeta = cinemeta
            )
        }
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
            _ui.update { it.copy(watchSearchResults = (m + s), watchLoading = false) }
        }
    }

    fun loadWatchDetail(mediaType: String, contentId: String, season: Int = 1, episode: Int = 1) {
        viewModelScope.launch(Dispatchers.IO) {
            _ui.update { it.copy(watchLoading = true, watchDetail = null, watchStreams = emptyList()) }
            val enabledUrls = _ui.value.prefs.userWatchAddons.filter { it.enabled }.map { it.manifestUrl }
            val cinemeta = _ui.value.prefs.cinemetaEnabled
            val detail = runCatching {
                engine.fetchWatchDetail(mediaType, contentId, enabledUrls, cinemeta)
            }.getOrNull()
            _ui.update { it.copy(watchDetail = detail) }

            val canonicalImdbId = detail?.item?.externalImdbId?.takeIf { it.startsWith("tt") }
                ?: contentId.takeIf { it.startsWith("tt") }
            val titleNeedle = detail?.item?.title?.lowercase()?.trim() ?: ""
            val postersMap = _ui.value.libraryPosters

            // 1. Instant streams already in user's own TorBox Library (matches by ID OR title — works even when localized!)
            val matchedLibItems = _ui.value.library.filter { lib ->
                if (!lib.downloadFinished) return@filter false
                val meta = postersMap[lib.id]
                val idMatch = meta != null && (
                    meta.imdbId == contentId ||
                        (canonicalImdbId != null && (meta.imdbId == canonicalImdbId || meta.externalImdbId == canonicalImdbId))
                    )
                val titleMatch = titleNeedle.length >= 3 && (
                    lib.cleanTitle.lowercase().contains(titleNeedle) ||
                        lib.name.lowercase().contains(titleNeedle)
                    )
                idMatch || titleMatch
            }
            val libStreams = matchedLibItems.flatMap { lib ->
                val bestVid = lib.files.filter { f -> f.isVideo }.maxByOrNull { f -> f.sizeBytes }
                if (bestVid != null) {
                    listOf(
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
                    )
                } else emptyList()
            }

            // 2. Query user-added anonymous Stremio/Nuvio HTTPS stream addons (strictly zero API key!)
            val addonStreams = if (enabledUrls.isNotEmpty()) {
                runCatching {
                    engine.queryUserWatchAddons(
                        addonUrls = enabledUrls,
                        mediaType = mediaType,
                        contentId = contentId,
                        externalImdbId = canonicalImdbId,
                        season = season,
                        episode = episode
                    )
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
                    ContinueWatchingEntry(id = stream.id, title = metaTitle, subtitle = stream.quality, posterUrl = posterUrl)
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
                    refreshAll(bypassCache = true)
                    val matched = withContext(Dispatchers.IO) {
                        runCatching { engine.getUnifiedLibrary(true) }.getOrDefault(emptyList())
                            .firstOrNull { it.hash.equals(stream.infoHash, ignoreCase = true) }
                    }
                    val vid = matched?.files?.filter { it.isVideo }?.maxByOrNull { it.sizeBytes }
                    if (matched != null && vid != null) {
                        playLibraryFile(matched, vid)
                    } else {
                        showToast("Added to your TorBox library")
                    }
                }.onFailure { e ->
                    showToast(e.message ?: "Could not start stream")
                }
            }
        }
    }

    private fun recordContinueWatching(entry: ContinueWatchingEntry) {
        viewModelScope.launch {
            val next = listOf(entry) + _ui.value.prefs.continueWatching.filterNot { it.title == entry.title }
            prefs.saveContinueWatching(next)
        }
    }

    // =========================================================================
    // WATCH ADDONS (ANTI-LEAK VALIDATED, ZERO PRE-INSTALLED 3RD-PARTY ADDONS)
    // =========================================================================

    fun inspectWatchAddonUrl(rawUrl: String): AddonValidation {
        val activeKey = vault.loadApiKey()
        return validateWatchAddonUrl(rawUrl, activeKey)
    }

    fun confirmAndAddWatchAddon(normalizedUrl: String, fallbackName: String) {
        viewModelScope.launch {
            val manifest = withContext(Dispatchers.IO) {
                runCatching { engine.fetchAddonManifest(normalizedUrl) }.getOrNull()
            }
            val name = manifest?.name?.ifBlank { fallbackName } ?: fallbackName
            val desc = manifest?.description.orEmpty()
            val hasCat = manifest?.supportsCatalog ?: false
            val hasMeta = manifest?.supportsMeta ?: false
            val hasStream = manifest?.supportsStream ?: true
            val newAddon = UserWatchAddon(
                id = "addon-${System.currentTimeMillis()}",
                name = name,
                manifestUrl = normalizedUrl,
                enabled = true,
                description = desc,
                supportsCatalog = hasCat,
                supportsMeta = hasMeta,
                supportsStream = hasStream
            )
            // Place newly added metadata/catalog addons cleanly in the user's list
            val list = _ui.value.prefs.userWatchAddons.filterNot { it.manifestUrl == normalizedUrl } + newAddon
            prefs.saveWatchAddons(list)
            val caps = listOfNotNull(
                "Catalog".takeIf { hasCat },
                "Meta".takeIf { hasMeta },
                "Stream".takeIf { hasStream }
            ).joinToString(" · ")
            showToast(if (caps.isNotEmpty()) "Added $name ($caps)" else "Added $name")
            if (hasCat || hasMeta || manifest == null) {
                reloadWatchSources(overrideAddonUrls = list.filter { it.enabled }.map { it.manifestUrl })
            }
        }
    }

    fun toggleWatchAddon(id: String, enabled: Boolean) {
        viewModelScope.launch {
            val next = _ui.value.prefs.userWatchAddons.map { if (it.id == id) it.copy(enabled = enabled) else it }
            prefs.saveWatchAddons(next)
            reloadWatchSources(overrideAddonUrls = next.filter { it.enabled }.map { it.manifestUrl })
        }
    }

    fun moveWatchAddonUp(id: String) {
        viewModelScope.launch {
            val cur = _ui.value.prefs.userWatchAddons.toMutableList()
            val idx = cur.indexOfFirst { it.id == id }
            if (idx > 0) {
                val moved = cur.removeAt(idx)
                cur.add(idx - 1, moved)
                prefs.saveWatchAddons(cur)
                showToast("${moved.name} moved up in priority")
                reloadWatchSources(overrideAddonUrls = cur.filter { it.enabled }.map { it.manifestUrl })
            }
        }
    }

    fun removeWatchAddon(id: String) {
        viewModelScope.launch {
            val next = _ui.value.prefs.userWatchAddons.filterNot { it.id == id }
            prefs.saveWatchAddons(next)
            showToast("Addon removed")
            reloadWatchSources(overrideAddonUrls = next.filter { it.enabled }.map { it.manifestUrl })
        }
    }

    // =========================================================================
    // SETTINGS, NOTIFICATIONS, AI, RSS, TAGS, ACCOUNT, TOOLS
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
                "rssTags" -> {
                    val feeds = runCatching { engine.getRssFeeds() }.getOrNull()
                    val tags = runCatching { engine.getTags() }.getOrNull()
                    _ui.update { s -> s.copy(rssFeeds = feeds ?: s.rssFeeds, tags = tags ?: s.tags) }
                }
                "watchTracking" -> {
                    val tr = runCatching { engine.getOauthTrackers() }.getOrNull()
                    _ui.update { s -> s.copy(oauthTrackers = tr ?: s.oauthTrackers) }
                }
                "advanced" -> {
                    val h = runCatching { engine.getHosters() }.getOrNull()
                    val u = runCatching { engine.getUsenetProviderInfo() }.getOrNull()
                    _ui.update { s -> s.copy(hosters = h ?: s.hosters, usenetProvider = u ?: s.usenetProvider) }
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
                refreshAll(bypassCache = true)
            }.onFailure { e -> showToast(e.message ?: "Failed to update setting") }
        }
    }

    fun getTorBoxSettingBool(key: String, default: Boolean): Boolean {
        val raw = _ui.value.profile?.settingsJson ?: return default
        return runCatching {
            (json.parseToJsonElement(raw) as? JsonObject)?.get(key)?.jsonPrimitive?.booleanOrNull
        }.getOrNull() ?: default
    }

    fun getTorBoxSettingString(key: String): String {
        val raw = _ui.value.profile?.settingsJson ?: return ""
        return runCatching {
            (json.parseToJsonElement(raw) as? JsonObject)?.get(key)?.jsonPrimitive?.contentOrNull
        }.getOrNull() ?: ""
    }

    fun getTorBoxSettingInt(key: String, default: Int): Int {
        val raw = _ui.value.profile?.settingsJson ?: return default
        return runCatching {
            (json.parseToJsonElement(raw) as? JsonObject)?.get(key)?.jsonPrimitive?.intOrNull
        }.getOrNull() ?: default
    }

    fun rotateApiKey() {
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) { runCatching { engine.refreshApiToken() } }
            res.onSuccess { newKey ->
                vault.saveApiKey(newKey)
                _ui.update { it.copy(apiKeyMasked = maskKey(newKey)) }
                showToast("API key rotated and updated in vault")
            }.onFailure { e -> showToast(e.message ?: "Could not rotate API key") }
        }
    }

    fun requestDeleteCode() {
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) { runCatching { engine.requestConfirmationCode() } }
            res.onSuccess { showToast(it) }.onFailure { e -> showToast(e.message ?: "Could not send code") }
        }
    }

    fun confirmDeleteAccount(code: String) {
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) { runCatching { engine.deleteAccount(code) } }
            res.onSuccess {
                signOut()
                showToast("TorBox account deleted")
            }.onFailure { e -> showToast(e.message ?: "Account deletion failed") }
        }
    }

    fun sendTestNotification() {
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) { runCatching { engine.sendTestNotification() } }
            res.onSuccess { showToast(it) }.onFailure { e -> showToast(e.message ?: "Test failed") }
        }
    }

    fun clearNotification(id: Long?) {
        viewModelScope.launch {
            val prevNotifs = _ui.value.notifications
            _ui.update { s ->
                s.copy(
                    notifications = if (id == null) emptyList() else s.notifications.filterNot { it.id == id }
                )
            }
            persistSnapshotAsync()
            showToast(if (id == null) "All notifications cleared" else "Notification dismissed")
            val res = withContext(Dispatchers.IO) { runCatching { engine.clearNotifications(id) } }
            res.onFailure { e ->
                _ui.update { it.copy(notifications = prevNotifs) }
                persistSnapshotAsync()
                showToast(e.message ?: "Could not clear notification")
            }
        }
    }

    fun addRssFeed(url: String, name: String, doRegex: String?, dontRegex: String?, kind: ItemKind) {
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                runCatching { engine.addRssFeed(url, name, doRegex, dontRegex, 15, kind) }
            }
            res.onSuccess {
                showToast(it)
                loadSettingsPageData("rssTags")
            }.onFailure { e -> showToast(e.message ?: "Failed to add RSS feed") }
        }
    }

    fun controlRssFeed(id: Long, op: String) {
        viewModelScope.launch {
            val prevFeeds = _ui.value.rssFeeds
            if (op == "delete") {
                _ui.update { s -> s.copy(rssFeeds = s.rssFeeds.filterNot { it.id == id }) }
                showToast("RSS feed removed")
            }
            val res = withContext(Dispatchers.IO) { runCatching { engine.controlRssFeed(id, op) } }
            res.onSuccess { msg ->
                if (op != "delete") {
                    showToast(msg)
                    loadSettingsPageData("rssTags")
                }
            }.onFailure { e ->
                _ui.update { it.copy(rssFeeds = prevFeeds) }
                showToast(e.message ?: "RSS action failed")
            }
        }
    }

    fun deleteTag(tag: String) {
        viewModelScope.launch {
            val prevTags = _ui.value.tags
            _ui.update { s -> s.copy(tags = s.tags.filterNot { it.name == tag }) }
            showToast("Tag removed")
            val res = withContext(Dispatchers.IO) { runCatching { engine.deleteTag(tag) } }
            res.onFailure { e ->
                _ui.update { it.copy(tags = prevTags) }
                showToast(e.message ?: "Could not remove tag")
            }
        }
    }

    fun disconnectTracker(provider: String) {
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) { runCatching { engine.disconnectOauthTracker(provider) } }
            res.onSuccess {
                showToast("Disconnected $provider")
                loadSettingsPageData("watchTracking")
            }.onFailure { e -> showToast(e.message ?: "Failed") }
        }
    }

    fun resetUsenetPassword() {
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) { runCatching { engine.resetUsenetPassword() } }
            res.onSuccess { newPw ->
                _ui.update { s -> s.copy(usenetProvider = s.usenetProvider?.copy(password = newPw)) }
                showToast("New Usenet password generated")
            }.onFailure { e -> showToast(e.message ?: "Reset failed") }
        }
    }

    // =========================================================================
    // TORBOX AI ASSISTANT (ALL 6 OFFICIAL ENDPOINTS + LIVE SSE STREAMING)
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
        val userMsg = AiChatMessage(
            isUser = true,
            text = text,
            attachments = files.map { it.name }
        )
        val assistantMsgId = java.util.UUID.randomUUID().toString()
        val placeholderMsg = AiChatMessage(
            id = assistantMsgId,
            isUser = false,
            text = "",
            isStreaming = true
        )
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
                    if (sessionId.isNotBlank()) {
                        _aiState.update { it.copy(aiSessionId = sessionId) }
                    }
                }

                override fun onTool(toolName: String) {
                    _aiState.update { s ->
                        s.copy(
                            aiActiveTool = toolName,
                            aiMessages = s.aiMessages.map { m ->
                                if (m.id == assistantMsgId && toolName !in m.toolsUsed) {
                                    m.copy(toolsUsed = m.toolsUsed + toolName)
                                } else m
                            }
                        )
                    }
                }

                override fun onTextDelta(delta: String) {
                    if (delta.isEmpty()) return
                    _aiState.update { s ->
                        s.copy(
                            aiMessages = s.aiMessages.map { m ->
                                if (m.id == assistantMsgId) m.copy(text = m.text + delta) else m
                            }
                        )
                    }
                }

                override fun onSupport(supportId: String) {
                    _aiState.update { s ->
                        s.copy(
                            aiMessages = s.aiMessages.map { m ->
                                if (m.id == assistantMsgId) m.copy(supportId = supportId) else m
                            }
                        )
                    }
                }

                override fun onUsage(usedPercent: Double, resetsAt: String?) {
                    _aiState.update { s ->
                        s.copy(
                            aiUsage = AssistantUsage(
                                usedPercent = usedPercent,
                                resetAt = resetsAt ?: s.aiUsage?.resetAt,
                                disabled = false
                            )
                        )
                    }
                }
            }

            val res = withContext(Dispatchers.IO) {
                runCatching {
                    engine.chatAssistantStream(text, activeSid, files, callback)
                }
            }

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
                                m.copy(
                                    text = m.text.ifBlank { friendly },
                                    isStreaming = false,
                                    isError = m.text.isBlank()
                                )
                            } else m
                        }
                    )
                }
            }
        }
    }

    fun loadAiUsage() {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { engine.getAssistantUsage() }.onSuccess { u ->
                _aiState.update { it.copy(aiUsage = u) }
            }
        }
    }

    fun loadAiConversations() {
        viewModelScope.launch(Dispatchers.IO) {
            _aiState.update { it.copy(aiLoadingHistory = true) }
            runCatching { engine.listAssistantConversations() }.onSuccess { list ->
                _aiState.update { it.copy(aiConversations = list, aiLoadingHistory = false) }
            }.onFailure {
                _aiState.update { it.copy(aiLoadingHistory = false) }
            }
        }
    }

    fun openAiConversation(sessionId: String) {
        viewModelScope.launch {
            _aiState.update { it.copy(aiLoadingHistory = true, aiErrorBanner = null, aiActiveTool = null) }
            val res = withContext(Dispatchers.IO) {
                runCatching { engine.getAssistantConversation(sessionId, null) }
            }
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
                val resetCurrent = s.aiSessionId == sessionId
                s.copy(
                    aiConversations = s.aiConversations.filterNot { it.id == sessionId },
                    aiSessionId = if (resetCurrent) null else s.aiSessionId,
                    aiSessionTitle = if (resetCurrent) "" else s.aiSessionTitle,
                    aiMessages = if (resetCurrent) emptyList() else s.aiMessages
                )
            }
            showToast("Conversation deleted")
            val res = withContext(Dispatchers.IO) {
                runCatching { engine.deleteAssistantConversation(sessionId) }
            }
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
                it.copy(
                    aiConversations = emptyList(),
                    aiSessionId = null,
                    aiSessionTitle = "",
                    aiMessages = emptyList()
                )
            }
            showToast("All conversations deleted")
            val res = withContext(Dispatchers.IO) {
                runCatching { engine.deleteAllAssistantConversations() }
            }
            res.onFailure { e ->
                _aiState.update { it.copy(aiConversations = prev) }
                showToast(e.message ?: "Could not clear conversations")
            }
        }
    }

    // ---- Local App Prefs Setters ----
    fun setPalette(id: String) = viewModelScope.launch { prefs.setPalette(id) }
    fun setWatchEnabled(v: Boolean) = viewModelScope.launch { prefs.setWatchEnabled(v) }
    fun setCleanTitles(v: Boolean) = viewModelScope.launch { prefs.setCleanTitles(v) }
    fun setHaptics(v: Boolean) = viewModelScope.launch { prefs.setHaptics(v) }
    fun setBiometricLock(v: Boolean) = viewModelScope.launch { prefs.setBiometricLock(v) }
    fun setHideInRecents(v: Boolean) = viewModelScope.launch { prefs.setHideInRecents(v) }
    fun setSpeedLimit(mbps: Int) = viewModelScope.launch { prefs.setSpeedLimit(mbps) }
    fun setWifiOnly(v: Boolean) = viewModelScope.launch { prefs.setWifiOnly(v) }
    fun setChargingOnly(v: Boolean) = viewModelScope.launch { prefs.setChargingOnly(v) }
    fun setNightSchedule(v: Boolean) = viewModelScope.launch { prefs.setNightSchedule(v) }
    fun setAutoVerifyMd5(v: Boolean) = viewModelScope.launch { prefs.setAutoVerifyMd5(v) }
    fun setMaxConcurrent(v: Int) = viewModelScope.launch { prefs.setMaxConcurrent(v) }
    fun setPreferredCdn(v: String) = viewModelScope.launch { prefs.setPreferredCdn(v) }
    fun dismissBatteryBanner() = viewModelScope.launch { prefs.setBatteryBannerDismissed(true) }
    fun setCinemetaEnabled(v: Boolean) = viewModelScope.launch {
        prefs.setCinemetaEnabled(v)
        reloadWatchSources(overrideCinemeta = v)
    }
    fun saveCloudToken(provider: String, token: String) = viewModelScope.launch {
        prefs.setCloudToken(provider, token)
        showToast("Saved $provider token locally")
    }

    fun clearLocalCache() {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                getApplication<Application>().cacheDir.listFiles()?.forEach { it.deleteRecursively() }
            }
            showToast("App cache cleared")
        }
    }

    private fun maskKey(key: String): String =
        if (key.length <= 10) "••••••••••••••••" else "${key.take(6)}••••••••••••••••••••${key.takeLast(4)}"
}
