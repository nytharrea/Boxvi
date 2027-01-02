package dev.boxvi.android

import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.BackEventCompat
import androidx.activity.compose.PredictiveBackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.boxvi.android.ui.components.BoxviConnectedBottomDock
import dev.boxvi.android.ui.components.BoxviExpressiveLoader
import dev.boxvi.android.ui.components.BoxviSplashAnchorState
import dev.boxvi.android.ui.components.LocalBoxviHapticsEnabled
import dev.boxvi.android.ui.components.LocalBoxviSplashAnchor
import dev.boxvi.android.ui.components.MainTab
import dev.boxvi.android.ui.components.TicketFlightSplashOverlay
import dev.boxvi.android.ui.screens.*
import dev.boxvi.android.ui.theme.BoxviTheme
import dev.boxvi.android.ui.theme.LocalBoxviColors
import dev.boxvi.android.viewmodel.BoxviViewModel
import dev.boxvi.android.viewmodel.SubRoute
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

private sealed interface NavViewTarget {
    data class Tab(val tab: MainTab) : NavViewTarget
    data class Sub(val route: SubRoute, val depth: Int) : NavViewTarget
}

class MainActivity : FragmentActivity() {
    companion object {
        private var hasPlayedColdSplash = false
    }

    private val vm: BoxviViewModel by viewModels()
    private var unlocked by mutableStateOf(true)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            splashScreen.setOnExitAnimationListener { splashView ->
                // Hand off immediately to TicketFlightSplashOverlay without Android's default slide/fade
                splashView.remove()
            }
        }
        extractIncomingIntent(intent)

        setContent {
            val ui by vm.ui.collectAsStateWithLifecycle()
            val splashAnchor = remember { BoxviSplashAnchorState() }
            var showColdSplash by remember { mutableStateOf(!hasPlayedColdSplash) }
            var biometricSettled by remember { mutableStateOf(false) }

            // Apply FLAG_SECURE only when user explicitly enables "Hide in App Switcher"
            val hideInRecents = ui.prefs.hideInRecents

            LaunchedEffect(hideInRecents) {
                if (hideInRecents) {
                    window.setFlags(
                        WindowManager.LayoutParams.FLAG_SECURE,
                        WindowManager.LayoutParams.FLAG_SECURE
                    )
                } else {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                }
            }

            // Optional Biometric Lock on app launch
            LaunchedEffect(ui.prefs.biometricLock, ui.isBootstrapping) {
                if (ui.isBootstrapping) return@LaunchedEffect
                if (!ui.prefs.biometricLock) {
                    biometricSettled = true
                    return@LaunchedEffect
                }
                if (unlocked && !biometricSettled) {
                    val bm = BiometricManager.from(this@MainActivity)
                    val canAuth = bm.canAuthenticate(
                        BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL
                    )
                    if (canAuth == BiometricManager.BIOMETRIC_SUCCESS) {
                        unlocked = false
                        val prompt = BiometricPrompt(
                            this@MainActivity,
                            ContextCompat.getMainExecutor(this@MainActivity),
                            object : BiometricPrompt.AuthenticationCallback() {
                                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                                    unlocked = true
                                    biometricSettled = true
                                }
                                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                                    finish()
                                }
                            }
                        )
                        val info = BiometricPrompt.PromptInfo.Builder()
                            .setTitle("Unlock Boxvi")
                            .setSubtitle("Verify your identity to access TorBox")
                            .setAllowedAuthenticators(
                                BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL
                            )
                            .build()
                        prompt.authenticate(info)
                    } else {
                        biometricSettled = true
                    }
                }
            }

            // Auto-dismiss ephemeral toast banner
            LaunchedEffect(ui.toastMessage) {
                if (ui.toastMessage != null) {
                    delay(2600)
                    vm.clearToast()
                }
            }

            BoxviTheme(paletteId = ui.prefs.palette) {
                val c = LocalBoxviColors.current

                LaunchedEffect(c.isLight) {
                    val controller = WindowCompat.getInsetsController(window, window.decorView)
                    controller.isAppearanceLightStatusBars = c.isLight
                    controller.isAppearanceLightNavigationBars = c.isLight
                }

                // True Android 14-18 Predictive Back gesture handler across sub-routes & non-Home tabs
                var backProgress by remember { mutableFloatStateOf(0f) }
                var backEdge by remember { mutableIntStateOf(BackEventCompat.EDGE_LEFT) }
                val canHandleBack = ui.isSignedIn && !ui.isBootstrapping && unlocked &&
                    (ui.subRouteStack.isNotEmpty() || ui.activeTab != MainTab.HOME)

                PredictiveBackHandler(enabled = canHandleBack) { progressFlow ->
                    try {
                        progressFlow.collect { event ->
                            backProgress = event.progress
                            backEdge = event.swipeEdge
                        }
                        backProgress = 0f
                        vm.handleBackNavigation()
                    } catch (_: CancellationException) {
                        backProgress = 0f
                    }
                }

                val smoothBackProgress by animateFloatAsState(
                    targetValue = backProgress,
                    animationSpec = if (backProgress > 0f) {
                        snap()
                    } else {
                        spring(
                            dampingRatio = Spring.DampingRatioMediumBouncy,
                            stiffness = Spring.StiffnessMediumLow
                        )
                    },
                    label = "predictiveBackProgress"
                )

                CompositionLocalProvider(
                    LocalBoxviHapticsEnabled provides ui.prefs.hapticsEnabled,
                    LocalBoxviSplashAnchor provides splashAnchor
                ) {
                    Box(modifier = Modifier.fillMaxSize().background(c.bg)) {
                        when {
                            ui.isBootstrapping || !unlocked -> {
                                if (showColdSplash) {
                                    Box(Modifier.fillMaxSize().background(Color.Black))
                                } else {
                                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                        BoxviExpressiveLoader(size = 52.dp)
                                    }
                                }
                            }
                            !ui.isSignedIn -> {
                                LoginScreen(ui = ui, vm = vm)
                            }
                            else -> {
                                val navTarget: NavViewTarget = ui.subRoute?.let {
                                    NavViewTarget.Sub(it, ui.subRouteStack.size)
                                } ?: NavViewTarget.Tab(ui.activeTab)

                                // Directional M3E View Transitions + live Predictive Back finger tracking!
                                AnimatedContent(
                                    targetState = navTarget,
                                    transitionSpec = {
                                        val ease = FastOutSlowInEasing
                                        when {
                                            initialState is NavViewTarget.Tab && targetState is NavViewTarget.Tab -> {
                                                val fromIdx = (initialState as NavViewTarget.Tab).tab.ordinal
                                                val toIdx = (targetState as NavViewTarget.Tab).tab.ordinal
                                                val forward = toIdx >= fromIdx
                                                (slideInHorizontally(tween(260, easing = ease)) { if (forward) it / 7 else -it / 7 } +
                                                    fadeIn(tween(220))) togetherWith
                                                    (slideOutHorizontally(tween(180, easing = ease)) { if (forward) -it / 9 else it / 9 } +
                                                        fadeOut(tween(160)))
                                            }
                                            targetState is NavViewTarget.Sub &&
                                                (initialState !is NavViewTarget.Sub || (targetState as NavViewTarget.Sub).depth >= (initialState as NavViewTarget.Sub).depth) -> {
                                                (slideInVertically(tween(270, easing = ease)) { it / 14 } +
                                                    scaleIn(tween(270, easing = ease), initialScale = 0.975f) +
                                                    fadeIn(tween(220))) togetherWith
                                                    (scaleOut(tween(180, easing = ease), targetScale = 0.985f) +
                                                        fadeOut(tween(160)))
                                            }
                                            else -> {
                                                (scaleIn(tween(240, easing = ease), initialScale = 0.98f) +
                                                    fadeIn(tween(210))) togetherWith
                                                    (slideOutVertically(tween(190, easing = ease)) { it / 16 } +
                                                        fadeOut(tween(160)))
                                            }
                                        }
                                    },
                                    label = "boxviNavTransition",
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .graphicsLayer {
                                            val p = smoothBackProgress.coerceIn(0f, 1f)
                                            if (p > 0.001f) {
                                                val scale = 1f - p * 0.09f
                                                val dir = if (backEdge == BackEventCompat.EDGE_LEFT) 1f else -1f
                                                scaleX = scale
                                                scaleY = scale
                                                translationX = dir * p * 26.dp.toPx()
                                                clip = true
                                                shape = RoundedCornerShape((p * 28f).dp)
                                            }
                                        }
                                ) { target ->
                                    when (target) {
                                        is NavViewTarget.Sub -> when (val sub = target.route) {
                                            SubRoute.Stats -> StatisticsScreen(ui = ui, vm = vm)
                                            SubRoute.AiAssistant -> AiAssistantScreen(vm = vm)
                                            is SubRoute.Details -> DetailsScreen(kind = sub.kind, itemId = sub.id, ui = ui, vm = vm)
                                            is SubRoute.DeviceDownloadDetail -> DeviceDownloadDetailScreen(taskId = sub.taskId, ui = ui, vm = vm)
                                            is SubRoute.WatchDetail -> WatchDetailScreen(mediaType = sub.mediaType, imdbId = sub.imdbId, ui = ui, vm = vm)
                                            is SubRoute.SettingsPage -> SettingsSubScreen(page = sub.page, ui = ui, vm = vm)
                                        }
                                        is NavViewTarget.Tab -> when (target.tab) {
                                            MainTab.HOME -> HomeScreen(ui = ui, vm = vm)
                                            MainTab.DOWNLOADS -> DownloadsScreen(ui = ui, vm = vm)
                                            MainTab.WATCH -> WatchScreen(ui = ui, vm = vm)
                                            MainTab.SETTINGS -> SettingsMainScreen(ui = ui, vm = vm)
                                        }
                                    }
                                }

                                // Soft bottom gradient scrim so scrolling cards melt cleanly behind the floating dock
                                AnimatedVisibility(
                                    visible = ui.subRoute == null,
                                    enter = fadeIn(tween(200)),
                                    exit = fadeOut(tween(150)),
                                    modifier = Modifier
                                        .align(Alignment.BottomCenter)
                                        .fillMaxWidth()
                                        .height(108.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .background(
                                                Brush.verticalGradient(
                                                    colorStops = arrayOf(
                                                        0.0f to Color.Transparent,
                                                        0.45f to c.bg.copy(alpha = 0.72f),
                                                        1.0f to c.bg.copy(alpha = 0.96f)
                                                    )
                                                )
                                            )
                                    )
                                }

                                // Floating Connected-Pill Bottom Dock (hidden cleanly on sub-screens & Login)
                                val tabs = remember(ui.prefs.watchEnabled) {
                                    if (ui.prefs.watchEnabled) listOf(MainTab.HOME, MainTab.DOWNLOADS, MainTab.WATCH, MainTab.SETTINGS)
                                    else listOf(MainTab.HOME, MainTab.DOWNLOADS, MainTab.SETTINGS)
                                }
                                val hasActiveDl = remember(ui.deviceDownloads) {
                                    ui.deviceDownloads.any { it.status == "downloading" }
                                }

                                AnimatedVisibility(
                                    visible = ui.subRoute == null,
                                    enter = slideInVertically(tween(260)) { it } + fadeIn(tween(200)),
                                    exit = slideOutVertically(tween(200)) { it } + fadeOut(tween(150)),
                                    modifier = Modifier
                                        .align(Alignment.BottomCenter)
                                        .navigationBarsPadding()
                                ) {
                                    BoxviConnectedBottomDock(
                                        tabs = tabs,
                                        activeTab = ui.activeTab,
                                        hasActiveDownloads = hasActiveDl,
                                        onSelect = { vm.selectTab(it) }
                                    )
                                }
                            }
                        }

                        // Refined M3 Expressive Bottom-Floating Dynamic Toast Pill (above floating dock on main tabs)
                        var lastToastText by remember { mutableStateOf("") }
                        val rawToast = ui.toastMessage
                        if (!rawToast.isNullOrBlank()) lastToastText = rawToast
                        val isMono = c.id == "mono-dark" || c.id == "mono-light"
                        val dockShowing = ui.isSignedIn && !ui.isBootstrapping && unlocked && ui.subRoute == null

                        AnimatedVisibility(
                            visible = !rawToast.isNullOrBlank(),
                            enter = slideInVertically(
                                spring(
                                    dampingRatio = Spring.DampingRatioMediumBouncy,
                                    stiffness = Spring.StiffnessMediumLow
                                )
                            ) { it } + scaleIn(tween(180), initialScale = 0.92f) + fadeIn(tween(140)),
                            exit = slideOutVertically(tween(170)) { it } + scaleOut(tween(150), targetScale = 0.94f) + fadeOut(tween(140)),
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .navigationBarsPadding()
                                .imePadding()
                                .padding(
                                    bottom = if (dockShowing) 92.dp else 20.dp,
                                    start = 16.dp,
                                    end = 16.dp
                                )
                        ) {
                            val lower = lastToastText.lowercase()
                            val isError = lower.contains("fail") || lower.contains("error") ||
                                lower.contains("could not") || lower.contains("invalid") ||
                                lower.contains("expired") || lower.contains("mismatch") ||
                                lower.contains("unable") || lower.contains("blocked") ||
                                lower.contains("not found")
                            val isSuccess = !isError && (
                                lower.contains("copied") || lower.contains("added") ||
                                    lower.contains("saved") || lower.contains("cleared") ||
                                    lower.contains("removed") || lower.contains("verified") ||
                                    lower.contains("updated") || lower.contains("connected") ||
                                    lower.contains("welcome") || lower.contains("renamed") ||
                                    lower.contains("protected") || lower.contains("cancelled") ||
                                    lower.contains("deleted") || lower.contains("rotated") ||
                                    lower.contains("dismissed") || lower.contains("resumed") ||
                                    lower.contains("paused") || lower.contains("reannounced") ||
                                    lower.contains("ready")
                                )
                            val iconVec = when {
                                isError -> Icons.Rounded.ErrorOutline
                                isSuccess -> Icons.Rounded.CheckCircle
                                else -> Icons.Rounded.Info
                            }
                            val badgeTint = when {
                                isError -> c.danger
                                isMono -> c.text
                                isSuccess -> c.accentGreen
                                else -> c.primary
                            }
                            val badgeBg = when {
                                isError -> c.dangerBg
                                isMono -> c.surfaceHigh
                                isSuccess -> c.accentGreen.copy(alpha = 0.16f)
                                else -> c.primaryContainer
                            }
                            val borderCol = when {
                                isError -> c.danger.copy(alpha = 0.45f)
                                isMono -> c.borderStrong
                                isSuccess -> c.accentGreen.copy(alpha = 0.38f)
                                else -> c.borderStrong
                            }

                            Surface(
                                shape = RoundedCornerShape(24.dp),
                                color = c.surfaceHighest,
                                shadowElevation = 10.dp,
                                border = BorderStroke(1.dp, borderCol),
                                modifier = Modifier
                                    .widthIn(max = 360.dp)
                                    .clip(RoundedCornerShape(24.dp))
                                    .clickable { vm.clearToast() }
                            ) {
                                Row(
                                    modifier = Modifier.padding(start = 9.dp, end = 16.dp, top = 9.dp, bottom = 9.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(26.dp)
                                            .clip(CircleShape)
                                            .background(badgeBg),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = iconVec,
                                            contentDescription = null,
                                            tint = badgeTint,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                    Text(
                                        text = lastToastText,
                                        color = c.text,
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        lineHeight = 17.sp,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }

                        if (showColdSplash) {
                            TicketFlightSplashOverlay(
                                readyToFly = !ui.isBootstrapping && unlocked && biometricSettled,
                                anchor = splashAnchor,
                                onFinished = {
                                    hasPlayedColdSplash = true
                                    showColdSplash = false
                                },
                                modifier = Modifier.zIndex(50f)
                            )
                        }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        extractIncomingIntent(intent)
    }

    private fun extractIncomingIntent(intent: Intent?) {
        if (intent == null) return
        when (intent.action) {
            Intent.ACTION_VIEW -> intent.dataString?.let { vm.handleIncomingSharedText(it) }
            Intent.ACTION_SEND -> intent.getStringExtra(Intent.EXTRA_TEXT)?.let { vm.handleIncomingSharedText(it) }
        }
    }
}
