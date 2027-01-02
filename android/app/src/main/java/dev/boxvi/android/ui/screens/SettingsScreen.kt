package dev.boxvi.android.ui.screens

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.automirrored.rounded.ViewList
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.boxvi.android.BuildConfig
import dev.boxvi.android.core.*
import dev.boxvi.android.service.BoxviNotifications
import dev.boxvi.android.ui.components.*
import dev.boxvi.android.ui.theme.BOXVI_PALETTES
import dev.boxvi.android.ui.theme.LocalBoxviColors
import dev.boxvi.android.ui.theme.boxviPaletteById
import dev.boxvi.android.util.*
import dev.boxvi.android.viewmodel.BoxviUiState
import dev.boxvi.android.viewmodel.BoxviViewModel
import dev.boxvi.android.viewmodel.SubRoute

@Composable
fun SettingsMainScreen(
    ui: BoxviUiState,
    vm: BoxviViewModel,
    listState: LazyListState = rememberLazyListState()
) {
    val c = LocalBoxviColors.current
    val isMono = c.id == "mono-dark" || c.id == "mono-light"
    val curPal = boxviPaletteById(ui.prefs.palette)
    var showSignOutConfirm by remember { mutableStateOf(false) }
    var showAboutSheet by remember { mutableStateOf(false) }
    var showUpdateSheet by remember { mutableStateOf(false) }
    val installedVer = BuildConfig.VERSION_NAME.removeSuffix("-debug")

    val settingsJson = ui.profile?.settingsJson ?: "{}"
    val tb = ui.torboxSettings
    val activeSlots = remember(ui.library) { ui.library.count { it.isActive } }
    val slotLimit = ui.profile?.activeSlotsLimit ?: 10
    val planName = ui.profile?.planName?.ifBlank { "Account" } ?: "Account"
    val isSub = ui.profile?.isSubscribed == true
    val hasActivePlan = (ui.profile?.plan ?: 0) > 0 || isSub
    val expiresLabel = daysUntilIso(ui.profile?.premiumExpiresAt)
    val renewDate = ui.profile?.premiumExpiresAt?.take(10)
    val statusText = ui.serviceStatus?.overallLabel ?: "All Online"
    val apiOk = ui.serviceStatus?.apiOnline != false && statusText.equals("All Online", ignoreCase = true)
    val totalDownloaded = maxOf(
        ui.profile?.totalBytesDownloaded ?: 0L,
        ui.userStats?.totalDownloadedBytes ?: 0L,
        ui.userStats?.monthDownloadedBytes ?: 0L
    )

    val activeNotifs = remember(settingsJson, ui.prefs.phoneCloudAlerts, ui.prefs.phoneDeviceAlerts) {
        countActiveNotificationChannels(settingsJson, ui.prefs.phoneCloudAlerts, ui.prefs.phoneDeviceAlerts)
    }
    val linkedCloud = remember(settingsJson) { countLinkedCloudProviders(settingsJson) }
    val linkedTrackers = remember(ui.oauthTrackers) { ui.oauthTrackers.count { it.connected } }
    val seedLabel = remember(tb.seedTorrents) { seedModeLabel(tb.seedTorrents) }
    val cdnLabel = remember(tb.cdnSelection) { cdnDisplayLabel(tb.cdnSelection) }
    val cdnShort = remember(tb.cdnSelection) { cdnShortLabel(tb.cdnSelection) }
    val cdnSub = remember(cdnLabel, ui.lastCdnBenchmark) {
        val bench = ui.lastCdnBenchmark
        if (bench != null) "$cdnLabel · ${bench.pingMs} ms · ${formatDecimal(bench.speedMbps, 1)} MB/s"
        else cdnLabel
    }

    Column(modifier = Modifier.fillMaxSize().background(c.bg)) {
        Text(
            text = "Settings",
            color = c.text,
            fontSize = 21.sp,
            fontWeight = FontWeight.ExtraBold,
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 8.dp)
        )

        BoxviPullToRefreshBox(
            isRefreshing = ui.isRefreshing,
            onRefresh = { vm.refreshEverything() },
            refreshProgress = ui.refreshProgress,
            refreshCycleId = ui.refreshCycleId,
            lastRefreshDelta = ui.lastRefreshDelta,
            lastRefreshError = ui.lastRefreshError,
            modifier = Modifier.weight(1f).fillMaxWidth()
        ) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(top = 6.dp, bottom = 112.dp, start = 16.dp, end = 16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Clean Plan & Usage Hero (No medal icon, no Auto/All Online button bar)
                item(key = "set-hero") {
                    RadialHeroCard(borderColor = c.accentCyan.copy(alpha = 0.36f)) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(24.dp))
                                .boxviPressClickable(pressedScale = 0.985f) { vm.openSubRoute(SubRoute.SettingsPage("subscription")) }
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(
                                    modifier = Modifier.weight(1f).padding(end = 10.dp),
                                    verticalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(7.dp)
                                    ) {
                                        Text(
                                            text = "TorBox $planName",
                                            color = c.text,
                                            fontSize = 16.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            maxLines = 1
                                        )
                                        BoxviBadge(
                                            text = if (hasActivePlan) "Active" else "Free",
                                            color = if (hasActivePlan) c.accentGreen else c.textMuted
                                        )
                                    }
                                    val dateWord = if (isSub) "Renews" else "Expires"
                                    Text(
                                        text = when {
                                            expiresLabel != null && renewDate != null -> "$expiresLabel · $dateWord $renewDate"
                                            expiresLabel != null -> expiresLabel
                                            else -> "Tap for subscription & usage"
                                        },
                                        color = c.textMuted,
                                        fontSize = 12.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .size(32.dp)
                                        .clip(CircleShape)
                                        .background(c.surfaceHigh),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                        contentDescription = "Subscription & Usage",
                                        tint = c.text,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }

                            val glassBg = if (c.isLight) Color(0x0D0F172A) else Color(0x3D000000)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                HeroMiniKpi("Slots", "$activeSlots / $slotLimit", glassBg, Modifier.weight(0.9f))
                                HeroMiniKpi("Downloaded", formatBytes(totalDownloaded), glassBg, Modifier.weight(1.15f))
                                HeroMiniKpi("Library", "${ui.library.size} items", glassBg, Modifier.weight(0.95f))
                            }
                        }
                    }
                }

                // GROUP 1: TORBOX
                item(key = "grp-torbox") {
                    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                        SectionLabel("TorBox", accentColor = c.primary)
                        BoxviCard(radius = 22.dp) {
                            Column {
                                BoxviSettingsRow(
                                    icon = Icons.Rounded.Person,
                                    iconTint = Color(0xFF60A5FA),
                                    title = "Account",
                                    subtitle = "Email, API key, referrals & invoices",
                                    onClick = { vm.openSubRoute(SubRoute.SettingsPage("account")) }
                                )
                                BoxviHairline()
                                BoxviSettingsRow(
                                    icon = Icons.Rounded.Public,
                                    iconTint = c.accentCyan,
                                    title = "Download Server (CDN)",
                                    subtitle = cdnSub,
                                    trailing = {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            TrailingPill(cdnShort, positive = !tb.cdnSelection.equals("auto", true))
                                            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = c.textMuted, modifier = Modifier.size(19.dp))
                                        }
                                    },
                                    onClick = { vm.openSubRoute(SubRoute.SettingsPage("cdn")) }
                                )
                                BoxviHairline()
                                BoxviSettingsRow(
                                    icon = Icons.Rounded.CloudSync,
                                    iconTint = c.accentGreen,
                                    title = "Cloud & Storage",
                                    subtitle = "Seeding: $seedLabel · ZIP · AI · Integrations",
                                    trailing = {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            if (linkedCloud > 0) TrailingPill("$linkedCloud linked", positive = true)
                                            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = c.textMuted, modifier = Modifier.size(19.dp))
                                        }
                                    },
                                    onClick = { vm.openSubRoute(SubRoute.SettingsPage("cloudHub")) }
                                )
                                BoxviHairline()
                                BoxviSettingsRow(
                                    icon = Icons.Rounded.RssFeed,
                                    iconTint = c.accentAmber,
                                    title = "RSS, Tags & Tools",
                                    subtitle = "${ui.rssFeeds.size} feeds · ${ui.tags.size} tags · WebDAV & NNTP",
                                    onClick = { vm.openSubRoute(SubRoute.SettingsPage("rssTools")) }
                                )
                            }
                        }
                    }
                }

                // GROUP 2: APP
                item(key = "grp-app") {
                    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                        SectionLabel("App", accentColor = c.primary)
                        BoxviCard(radius = 22.dp) {
                            Column {
                                BoxviSettingsRow(
                                    icon = Icons.Rounded.Palette,
                                    iconTint = Color(0xFF60A5FA),
                                    title = "Appearance",
                                    subtitle = "${curPal.name} · ${if (ui.prefs.cleanTitles) "Clean titles" else "Original names"}",
                                    trailing = {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            Box(
                                                modifier = Modifier
                                                    .size(20.dp)
                                                    .clip(CircleShape)
                                                    .background(c.surfaceHigh)
                                                    .border(1.5.dp, c.borderStrong, CircleShape),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Box(
                                                    modifier = Modifier
                                                        .size(12.dp)
                                                        .clip(CircleShape)
                                                        .background(curPal.swatch)
                                                )
                                            }
                                            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = c.textMuted, modifier = Modifier.size(19.dp))
                                        }
                                    },
                                    onClick = { vm.openSubRoute(SubRoute.SettingsPage("appearance")) }
                                )
                                BoxviHairline()
                                BoxviSettingsRow(
                                    icon = Icons.Rounded.Notifications,
                                    iconTint = c.accentCyan,
                                    title = "Notifications",
                                    subtitle = "Phone alerts, Email, Telegram, Discord & Webhook",
                                    trailing = {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            TrailingPill("$activeNotifs on", positive = activeNotifs > 0)
                                            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = c.textMuted, modifier = Modifier.size(19.dp))
                                        }
                                    },
                                    onClick = { vm.openSubRoute(SubRoute.SettingsPage("notifications")) }
                                )
                                BoxviHairline()
                                BoxviSettingsRow(
                                    icon = Icons.Rounded.Download,
                                    iconTint = Color(0xFF60A5FA),
                                    title = "Device Downloads",
                                    subtitle = "Downloads/Boxvi · Max ${ui.prefs.maxConcurrent}",
                                    onClick = { vm.openSubRoute(SubRoute.SettingsPage("downloads")) }
                                )
                                BoxviHairline()
                                BoxviSettingsRow(
                                    icon = Icons.Rounded.VerifiedUser,
                                    iconTint = c.accentGreen,
                                    title = "Security & Privacy",
                                    subtitle = if (ui.prefs.biometricLock) "Biometric lock on" else "App lock, screen privacy & cache",
                                    onClick = { vm.openSubRoute(SubRoute.SettingsPage("security")) }
                                )
                            }
                        }
                    }
                }

                // GROUP 3: WATCH
                item(key = "grp-watch") {
                    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                        SectionLabel("Watch", accentColor = c.primary)
                        BoxviCard(radius = 22.dp) {
                            Column {
                                BoxviSettingsRow(
                                    icon = Icons.Rounded.PlayArrow,
                                    iconTint = Color(0xFF60A5FA),
                                    title = "Show Watch Tab",
                                    subtitle = if (ui.prefs.watchEnabled) "Visible in bottom bar" else "Hidden from navigation",
                                    trailing = {
                                        Switch(checked = ui.prefs.watchEnabled, onCheckedChange = { vm.setWatchEnabled(it) })
                                    }
                                )
                                if (ui.prefs.watchEnabled) {
                                    BoxviHairline()
                                    BoxviSettingsRow(
                                        icon = Icons.Rounded.Extension,
                                        iconTint = c.accentGreen,
                                        title = "Addons & Tracking",
                                        subtitle = "${ui.prefs.userWatchAddons.size} addons · Trakt, AniList, MAL & Simkl",
                                        trailing = {
                                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                if (linkedTrackers > 0) TrailingPill("$linkedTrackers linked", positive = true)
                                                Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = c.textMuted, modifier = Modifier.size(19.dp))
                                            }
                                        },
                                        onClick = { vm.openSubRoute(SubRoute.SettingsPage("watchHub")) }
                                    )
                                }
                            }
                        }
                    }
                }

                // GROUP 4: SYSTEM
                item(key = "grp-system") {
                    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                        SectionLabel("System", accentColor = c.primary)
                        BoxviCard(radius = 22.dp) {
                            Column {
                                BoxviSettingsRow(
                                    icon = Icons.Rounded.MonitorHeart,
                                    iconTint = if (apiOk) c.accentGreen else c.accentAmber,
                                    title = "TorBox Service Status",
                                    subtitle = if (apiOk) "All servers operational" else statusText,
                                    trailing = {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            GlowingStatusDot(color = if (apiOk) c.accentGreen else c.accentAmber, size = 8.dp, pulse = false)
                                            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = c.textMuted, modifier = Modifier.size(19.dp))
                                        }
                                    },
                                    onClick = { vm.openSubRoute(SubRoute.SettingsPage("status")) }
                                )
                                if (BuildConfig.UPDATE_CHECK_ENABLED) {
                                    BoxviHairline()
                                    BoxviSettingsRow(
                                        icon = Icons.Rounded.SystemUpdate,
                                        iconTint = if (isMono) c.text else c.accentCyan,
                                        title = "Check for Updates",
                                        subtitle = "Installed v$installedVer",
                                        onClick = {
                                            showUpdateSheet = true
                                            vm.checkForUpdates()
                                        }
                                    )
                                }
                                BoxviHairline()
                                BoxviSettingsRow(
                                    icon = Icons.Rounded.Info,
                                    iconTint = c.textMuted,
                                    title = "About Boxvi",
                                    subtitle = "v$installedVer · Open Source (GPLv3)",
                                    onClick = { showAboutSheet = true }
                                )
                            }
                        }
                    }
                }

                // SIGN OUT AT VERY BOTTOM
                item(key = "sign-out") {
                    BoxviCard(radius = 22.dp, borderColor = c.danger.copy(alpha = 0.36f)) {
                        BoxviSettingsRow(
                            icon = Icons.AutoMirrored.Rounded.Logout,
                            iconTint = c.danger,
                            danger = true,
                            title = "Sign Out",
                            subtitle = "Disconnect this device from TorBox",
                            onClick = { showSignOutConfirm = true }
                        )
                    }
                }
            }
        }
    }

    if (BuildConfig.UPDATE_CHECK_ENABLED && showUpdateSheet) {
        UpdateCheckBottomSheet(vm = vm, onDismiss = { showUpdateSheet = false })
    }

    if (showAboutSheet) {
        AboutBoxviSheet(vm = vm, onDismiss = { showAboutSheet = false })
    }

    if (showSignOutConfirm) {
        AlertDialog(
            onDismissRequest = { showSignOutConfirm = false },
            containerColor = c.surface,
            title = { Text("Sign out of Boxvi?", color = c.danger, fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    text = "Your TorBox API key will be erased from this device's secure vault. Any files already saved on your phone will NOT be deleted.",
                    color = c.text,
                    fontSize = 13.sp,
                    lineHeight = 19.sp
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showSignOutConfirm = false
                    vm.signOut()
                }) { Text("Sign Out", color = c.danger, fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = { showSignOutConfirm = false }) { Text("Cancel", color = c.text) }
            }
        )
    }
}

@Composable
private fun HeroMiniKpi(label: String, value: String, bg: Color, modifier: Modifier = Modifier) {
    val c = LocalBoxviColors.current
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(bg)
            .border(1.dp, c.border, RoundedCornerShape(16.dp))
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(label, color = c.textMuted, fontSize = 11.sp, maxLines = 1)
        Text(value, color = c.text, fontSize = 12.5.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun TrailingPill(text: String, positive: Boolean = false, danger: Boolean = false) {
    val c = LocalBoxviColors.current
    val bg = when {
        danger -> c.dangerBg
        positive -> c.accentGreen.copy(alpha = 0.16f)
        else -> c.surfaceHigh
    }
    val fg = when {
        danger -> c.danger
        positive -> c.accentGreen
        else -> c.textMuted
    }
    Box(
        modifier = Modifier
            .clip(CircleShape)
            .background(bg)
            .padding(horizontal = 8.dp, vertical = 3.dp)
    ) {
        Text(text, color = fg, fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

@Composable
private fun SlimInputBox(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    password: Boolean = false,
    mono: Boolean = false,
    modifier: Modifier = Modifier
) {
    val c = LocalBoxviColors.current
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(44.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(c.surfaceHigh)
            .border(1.dp, c.borderStrong, RoundedCornerShape(14.dp))
            .padding(horizontal = 13.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        if (value.isEmpty()) {
            Text(placeholder, color = c.textMuted.copy(alpha = 0.78f), fontSize = 12.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            visualTransformation = if (password) PasswordVisualTransformation() else VisualTransformation.None,
            textStyle = TextStyle(
                color = c.text,
                fontSize = 13.sp,
                fontFamily = if (mono) FontFamily.Monospace else FontFamily.Default,
                fontWeight = FontWeight.Medium
            ),
            cursorBrush = SolidColor(c.primary),
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
fun SettingsSubScreen(
    page: String,
    ui: BoxviUiState,
    vm: BoxviViewModel
) {
    val c = LocalBoxviColors.current
    val title = when (page) {
        "subscription" -> "Subscription & Usage"
        "account" -> "Account"
        "cdn" -> "Download Server (CDN)"
        "cloudHub", "cloudRules", "cloudStorage" -> "Cloud & Storage"
        "rssTools", "rssTags", "advanced" -> "RSS, Tags & Tools"
        "appearance" -> "Appearance"
        "notifications" -> "Notifications"
        "downloads" -> "Device Downloads"
        "security" -> "Security & Privacy"
        "watchHub", "watchSources", "watchTracking" -> "Addons & Tracking"
        "status" -> "TorBox Service Status"
        "about" -> "About Boxvi"
        else -> "Settings"
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(c.bg)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        // Zero header subtitles on all Settings sub-pages
        BoxviSubTopBar(title = title, subtitle = null, onBack = { vm.popSubRoute() })
        when (page) {
            "subscription" -> SubscriptionSubPage(ui, vm)
            "account" -> AccountSubPage(ui, vm)
            "cdn" -> CdnSelectorSubPage(ui, vm)
            "cloudHub" -> CloudHubSubPage(ui, vm, initialTab = 0)
            "cloudRules" -> CloudHubSubPage(ui, vm, initialTab = 0)
            "cloudStorage" -> CloudHubSubPage(ui, vm, initialTab = 1)
            "rssTools" -> RssToolsSubPage(ui, vm, initialTab = 0)
            "rssTags" -> RssToolsSubPage(ui, vm, initialTab = 0)
            "advanced" -> RssToolsSubPage(ui, vm, initialTab = 2)
            "appearance" -> AppearanceSubPage(ui, vm)
            "notifications" -> NotificationsSubPage(ui, vm)
            "downloads" -> DeviceDownloadsSubPage(ui, vm)
            "security" -> SecuritySubPage(ui, vm)
            "watchHub", "watchSources" -> WatchHubSubPage(ui, vm, initialTab = 0)
            "watchTracking" -> WatchHubSubPage(ui, vm, initialTab = 1)
            "status" -> ServiceStatusSubPage(ui, vm)
            "about" -> AboutSubPage(vm)
        }
    }
}

// =============================================================================
// 1. SUBSCRIPTION & USAGE
// =============================================================================
@Composable
private fun SubscriptionSubPage(ui: BoxviUiState, vm: BoxviViewModel) {
    val c = LocalBoxviColors.current
    val ctx = LocalContext.current
    val p = ui.profile
    val totalDl = maxOf(
        p?.totalBytesDownloaded ?: 0L,
        ui.userStats?.totalDownloadedBytes ?: 0L,
        ui.userStats?.monthDownloadedBytes ?: 0L
    )
    val totalUl = maxOf(p?.totalBytesUploaded ?: 0L, ui.userStats?.totalUploadedBytes ?: 0L)

    LazyColumn(
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 36.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            BoxviCard(radius = 22.dp, ambientGlow = c.accentCyan) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        val hasActive = (p?.plan ?: 0) > 0 || p?.isSubscribed == true
                        Text("TorBox ${p?.planName ?: "Account"}", color = c.text, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold)
                        BoxviBadge(if (hasActive) "Active" else "Free", if (hasActive) c.accentGreen else c.textMuted)
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SubStatCell("Expires", p?.premiumExpiresAt?.take(10) ?: "—", Modifier.weight(1f))
                        SubStatCell("Time Left", daysUntilIso(p?.premiumExpiresAt) ?: "—", Modifier.weight(1f))
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SubStatCell("Active Slots", "${ui.library.count { it.isActive }} / ${p?.activeSlotsLimit ?: 10}", Modifier.weight(1f))
                        SubStatCell("Long-Term Seed", if (p?.longTermSeeding == true) "Included" else "Standard", Modifier.weight(1f))
                    }
                }
            }
        }
        item {
            BoxviCard(radius = 22.dp) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                    Text("Lifetime Usage", color = c.text, fontSize = 13.5.sp, fontWeight = FontWeight.ExtraBold)
                    KeyValRow("Total Downloaded", formatBytes(totalDl), c.accentCyan)
                    KeyValRow("Total Uploaded", formatBytes(totalUl), c.accentGreen)
                    KeyValRow("Extra Addon Slots", "${p?.additionalConcurrentSlots ?: 0}", c.text)
                    KeyValRow("Long-Term Storage", if (p?.longTermStorage == true) "Included" else "Standard", c.text)
                    Spacer(Modifier.height(4.dp))
                    Button(
                        onClick = { openCustomTab(ctx, "https://torbox.app/subscription") },
                        modifier = Modifier.fillMaxWidth().height(44.dp),
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(containerColor = c.pillActive, contentColor = c.onPillActive)
                    ) { Text("Manage Plan on torbox.app", fontSize = 13.sp, fontWeight = FontWeight.ExtraBold) }
                }
            }
        }
        if (ui.subscriptions.isNotEmpty()) {
            item { SectionLabel("Active Subscriptions", accentColor = c.primary) }
            items(ui.subscriptions) { sub ->
                BoxviCard(radius = 20.dp) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text("${sub.planName} · ${sub.priceLabel}", color = c.text, fontSize = 13.5.sp, fontWeight = FontWeight.Bold)
                        Text("${sub.status} · ${sub.provider}${sub.renewsAt?.let { " · ${it.take(10)}" } ?: ""}", color = c.textMuted, fontSize = 12.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun SubStatCell(label: String, value: String, modifier: Modifier = Modifier) {
    val c = LocalBoxviColors.current
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(c.surfaceHigh)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(label, color = c.textMuted, fontSize = 11.5.sp)
        Text(value, color = c.text, fontSize = 13.5.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
    }
}

// =============================================================================
// 2. ACCOUNT (Email, API Key with Manage on TorBox ↗, Referrals + Apply Code,
//    Invoices w/ PDF download, Delete TorBox Account)
// =============================================================================
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AccountSubPage(ui: BoxviUiState, vm: BoxviViewModel) {
    val c = LocalBoxviColors.current
    val ctx = LocalContext.current
    var showRawKey by remember { mutableStateOf(false) }
    var showDeleteSheet by remember { mutableStateOf(false) }
    var applyRefInput by remember { mutableStateOf("") }
    val rawKey = remember(showRawKey, ui.apiKeyMasked) {
        if (showRawKey) vm.getRawApiKeyForSensitiveView() else ui.apiKeyMasked
    }

    val refCode = ui.referralData?.code?.trim()?.takeIf { it.isNotEmpty() && !it.equals("null", true) }
        ?: ui.profile?.referralCode?.trim()?.takeIf { it.isNotEmpty() && !it.equals("null", true) }
        ?: "—"
    val refLink = if (refCode != "—") "https://torbox.app/subscription?referral=$refCode" else "https://torbox.app/subscription"

    LazyColumn(
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 36.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Card 1: Email + TorBox API Key (Manage on TorBox ↗ instead of Reset Key)
        item(key = "acc-email-key") {
            BoxviCard(radius = 22.dp) {
                Column {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text("Email", color = c.textMuted, fontSize = 11.5.sp)
                            Text(
                                text = ui.profile?.email?.ifBlank { "Signed in" } ?: "Signed in",
                                color = c.text,
                                fontSize = 14.5.sp,
                                fontWeight = FontWeight.ExtraBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        BoxviCopyPill(label = "Copy") {
                            ui.profile?.email?.takeIf { it.isNotBlank() }?.let {
                                copyToClipboard(ctx, "Email", it)
                                vm.showCopyToast("Email copied")
                            }
                        }
                    }

                    BoxviHairline()

                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("TorBox API Key", color = c.textMuted, fontSize = 12.sp)
                            Row(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(c.surfaceHigh)
                                    .border(0.75.dp, c.borderStrong, CircleShape)
                                    .boxviPressClickable { openCustomTab(ctx, "https://torbox.app/settings") }
                                    .padding(horizontal = 10.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text("Manage on TorBox", color = c.primary, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                                Icon(Icons.Rounded.NorthEast, null, tint = c.primary, modifier = Modifier.size(13.dp))
                            }
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(c.surfaceHigh)
                                .border(0.75.dp, c.border, RoundedCornerShape(14.dp))
                                .padding(horizontal = 13.dp, vertical = 10.dp)
                        ) {
                            Text(
                                text = rawKey,
                                color = c.text,
                                fontSize = 12.5.sp,
                                fontFamily = FontFamily.Monospace,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        ConnectedButtonBar(
                            items = listOf(
                                ConnectedActionItem(
                                    label = if (showRawKey) "Hide" else "Reveal",
                                    icon = if (showRawKey) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                    onClick = { showRawKey = !showRawKey }
                                ),
                                ConnectedActionItem(
                                    label = "Copy Key",
                                    icon = Icons.Rounded.ContentCopy,
                                    onClick = {
                                        copyToClipboard(ctx, "TorBox API Key", vm.getRawApiKeyForSensitiveView(), sensitive = true)
                                        vm.showCopyToast("API key copied")
                                    }
                                )
                            )
                        )
                    }
                }
            }
        }

        // Card 2: Referral Code, Referral Link & Apply Referral Code
        item(key = "acc-referral") {
            BoxviCard(radius = 22.dp) {
                Column {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Text("Referral Code", color = c.textMuted, fontSize = 11.5.sp)
                            Text(
                                text = refCode,
                                color = c.text,
                                fontSize = 14.5.sp,
                                fontWeight = FontWeight.ExtraBold,
                                fontFamily = FontFamily.Monospace,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        BoxviCopyPill(label = "Copy") {
                            if (refCode != "—") {
                                copyToClipboard(ctx, "Referral Code", refCode)
                                vm.showCopyToast("Referral code copied")
                            }
                        }
                    }

                    BoxviHairline()

                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text("Referral Link", color = c.textMuted, fontSize = 11.5.sp)
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(c.surfaceHigh)
                                .border(0.75.dp, c.border, RoundedCornerShape(14.dp))
                                .padding(horizontal = 13.dp, vertical = 10.dp)
                        ) {
                            Text(
                                text = refLink,
                                color = c.text,
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        BoxviCopyPill(
                            label = "Copy Referral Link",
                            copiedLabel = "Link Copied",
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            copyToClipboard(ctx, "Referral Link", refLink)
                            vm.showCopyToast("Referral link copied")
                        }
                    }

                    BoxviHairline()

                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(9.dp)
                    ) {
                        Text("Apply a Referral Code", color = c.textMuted, fontSize = 11.5.sp)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            SlimInputBox(
                                value = applyRefInput,
                                onValueChange = { applyRefInput = it },
                                placeholder = "Enter referral code",
                                mono = true,
                                modifier = Modifier.weight(1f)
                            )
                            Button(
                                onClick = {
                                    vm.applyReferralCode(applyRefInput)
                                    applyRefInput = ""
                                },
                                enabled = applyRefInput.trim().length >= 4,
                                modifier = Modifier.height(44.dp),
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = c.pillActive, contentColor = c.onPillActive),
                                contentPadding = PaddingValues(horizontal = 16.dp)
                            ) {
                                Text("Apply", fontSize = 12.5.sp, fontWeight = FontWeight.ExtraBold)
                            }
                        }
                    }
                }
            }
        }

        // Section 3: Invoices (Formatted in Rust + tap to download/open official PDF!)
        item(key = "acc-inv-hdr") {
            SectionLabel("Invoices", accentColor = c.primary)
        }
        if (ui.transactions.isEmpty()) {
            item(key = "acc-inv-empty") {
                BoxviCard(radius = 22.dp) {
                    Text(
                        text = "No invoices recorded on this account yet.",
                        color = c.textMuted,
                        fontSize = 12.5.sp,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            }
        } else {
            item(key = "acc-inv-list") {
                BoxviCard(radius = 22.dp) {
                    Column {
                        ui.transactions.forEachIndexed { idx, tx ->
                            if (idx > 0) BoxviHairline()
                            val formatted = remember(tx) { formatTransaction(tx) }
                            val statusColor = when (formatted.statusTone) {
                                1 -> c.accentGreen
                                0 -> c.accentAmber
                                else -> c.danger
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .boxviPressClickable(pressedScale = 0.985f) { vm.downloadTransactionPdf(tx) }
                                    .padding(horizontal = 16.dp, vertical = 13.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = formatted.providerLabel,
                                        color = c.text,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = formatted.subtitle,
                                        color = c.textMuted,
                                        fontSize = 11.5.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = tx.amountLabel,
                                        color = c.text,
                                        fontSize = 13.5.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        maxLines = 1
                                    )
                                    Text(
                                        text = formatted.statusLabel,
                                        color = statusColor,
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1
                                    )
                                }
                                Icon(
                                    imageVector = Icons.Rounded.PictureAsPdf,
                                    contentDescription = "Download Invoice PDF",
                                    tint = c.textMuted,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        // Section 4: Danger Zone — Delete TorBox Account
        item(key = "acc-delete") {
            BoxviCard(radius = 22.dp, borderColor = c.danger.copy(alpha = 0.38f)) {
                BoxviSettingsRow(
                    icon = Icons.Rounded.DeleteOutline,
                    iconTint = c.danger,
                    danger = true,
                    title = "Delete TorBox Account",
                    subtitle = "Permanently erase account & cloud data",
                    onClick = { showDeleteSheet = true }
                )
            }
        }
    }

    // Delete TorBox Account Bottom Sheet
    if (showDeleteSheet) {
        var code by remember { mutableStateOf("") }
        ModalBottomSheet(onDismissRequest = { showDeleteSheet = false }, containerColor = c.surface) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp)
                    .padding(bottom = 30.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("Delete TorBox Account?", color = c.text, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold)
                BoxviCard(
                    radius = 18.dp,
                    bgColor = c.dangerBg,
                    borderColor = c.danger.copy(alpha = 0.44f)
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Permanent & Irreversible", color = c.danger, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold)
                        Text(
                            text = "Deletes your TorBox account, cancels your active plan immediately, and erases all cloud files. Files saved on your phone are not affected.",
                            color = c.text,
                            fontSize = 12.sp,
                            lineHeight = 17.sp
                        )
                    }
                }
                OutlinedButton(
                    onClick = { vm.requestDeleteCode() },
                    modifier = Modifier.fillMaxWidth().height(42.dp),
                    shape = CircleShape,
                    border = BorderStroke(1.dp, c.borderStrong)
                ) {
                    Text("1. Email me confirmation code", color = c.primary, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                }
                SlimInputBox(
                    value = code,
                    onValueChange = { code = it },
                    placeholder = "2. Enter 6-digit email code",
                    mono = true
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = { showDeleteSheet = false },
                        modifier = Modifier.weight(1f).height(44.dp),
                        shape = CircleShape,
                        border = BorderStroke(1.dp, c.borderStrong)
                    ) {
                        Text("Cancel", color = c.text, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    }
                    Button(
                        onClick = {
                            showDeleteSheet = false
                            vm.confirmDeleteAccount(code)
                        },
                        enabled = code.trim().length >= 4,
                        modifier = Modifier.weight(1f).height(44.dp),
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(containerColor = c.danger, contentColor = Color.White)
                    ) {
                        Text("Delete Forever", fontSize = 13.sp, fontWeight = FontWeight.ExtraBold)
                    }
                }
            }
        }
    }
}

// =============================================================================
// 3. DOWNLOAD SERVER (CDN) — All 20 Official TorBox Hyperdrive Nodes + Live Speedtest
// =============================================================================
@Composable
private fun CdnSelectorSubPage(ui: BoxviUiState, vm: BoxviViewModel) {
    val c = LocalBoxviColors.current
    val activeCode = remember(ui.torboxSettings.cdnSelection) {
        normalizeCdnCode(ui.torboxSettings.cdnSelection)
    }
    val nodes = ui.cdnNodes
    val grouped = remember(nodes) {
        val order = listOf("Global", "Americas", "Europe", "Asia-Pacific & Africa", "Other Regions")
        val byGroup = nodes.groupBy { it.group }
        val orderedKeys = order.filter { byGroup.containsKey(it) } + byGroup.keys.filter { it !in order }
        orderedKeys.map { g -> g to (byGroup[g] ?: emptyList()) }
    }

    LaunchedEffect(Unit) {
        if (nodes.isEmpty()) vm.loadCdnNodes(forceRefresh = true)
    }

    LazyColumn(
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 36.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item(key = "cdn-hero") {
            BoxviCard(radius = 22.dp, ambientGlow = c.accentCyan) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text("Active Server", color = c.textMuted, fontSize = 11.5.sp)
                            Text(
                                text = cdnDisplayLabel(activeCode),
                                color = c.text,
                                fontSize = 15.5.sp,
                                fontWeight = FontWeight.ExtraBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        BoxviBadge(activeCode.uppercase(), c.accentCyan)
                    }
                    ui.lastCdnBenchmark?.let { bench ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(c.surfaceHigh)
                                .padding(horizontal = 12.dp, vertical = 9.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Last test · ${bench.name}",
                                color = c.textMuted,
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f).padding(end = 8.dp)
                            )
                            Text(
                                text = "${bench.pingMs} ms · ${formatDecimal(bench.speedMbps, 1)} MB/s",
                                color = c.accentGreen,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.ExtraBold,
                                fontFamily = FontFamily.Monospace
                            )
                        }
                    }
                    val busyActive = ui.benchmarkingCdnCode == activeCode
                    Button(
                        onClick = { vm.benchmarkCdn(activeCode) },
                        enabled = ui.benchmarkingCdnCode == null,
                        modifier = Modifier.fillMaxWidth().height(44.dp),
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(containerColor = c.pillActive, contentColor = c.onPillActive)
                    ) {
                        if (busyActive) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = c.onPillActive
                            )
                            Spacer(Modifier.width(8.dp))
                            Text("Testing active server…", fontSize = 13.sp, fontWeight = FontWeight.ExtraBold)
                        } else {
                            Icon(Icons.Rounded.Speed, null, modifier = Modifier.size(17.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Test Active Server", fontSize = 13.sp, fontWeight = FontWeight.ExtraBold)
                        }
                    }
                }
            }
        }

        grouped.forEach { (groupName, groupNodes) ->
            item(key = "cdn-grp-$groupName") {
                Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    SectionLabel(groupName, accentColor = c.primary)
                    BoxviCard(radius = 22.dp) {
                        Column {
                            groupNodes.forEachIndexed { idx, node ->
                                if (idx > 0) BoxviHairline()
                                val selected = normalizeCdnCode(node.code) == activeCode
                                val testingThis = ui.benchmarkingCdnCode == normalizeCdnCode(node.code)
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(if (selected) c.primary.copy(alpha = 0.08f) else Color.Transparent)
                                        .boxviPressClickable(pressedScale = 0.985f) {
                                            if (!selected) vm.selectCdn(node.code)
                                        }
                                        .padding(horizontal = 14.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Text(node.flag, fontSize = 18.sp)
                                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Text(
                                                text = node.name,
                                                color = c.text,
                                                fontSize = 13.5.sp,
                                                fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.Bold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f, fill = false)
                                            )
                                            if (node.closest) {
                                                BoxviBadge("Nearest", c.accentGreen)
                                            }
                                        }
                                        val nodePing = node.pingMs
                                        val nodeSpeed = node.speedMbps
                                        val detail = when {
                                            nodePing != null && nodeSpeed != null ->
                                                "${node.code.uppercase()} · $nodePing ms · ${formatDecimal(nodeSpeed, 1)} MB/s"
                                            node.code.equals("auto", true) ->
                                                "AUTO · Automatic nearest Hyperdrive edge"
                                            else -> node.code.uppercase()
                                        }
                                        Text(
                                            text = detail,
                                            color = if (nodePing != null) c.accentCyan else c.textMuted,
                                            fontSize = 11.5.sp,
                                            fontFamily = if (nodePing != null) FontFamily.Monospace else FontFamily.Default,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Row(
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .background(c.surfaceHigh)
                                            .border(0.75.dp, c.borderStrong, CircleShape)
                                            .boxviPressClickable(enabled = ui.benchmarkingCdnCode == null) {
                                                vm.benchmarkCdn(node.code)
                                            }
                                            .padding(horizontal = 10.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        if (testingThis) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(12.dp),
                                                strokeWidth = 1.6.dp,
                                                color = c.primary
                                            )
                                        } else {
                                            Icon(Icons.Rounded.Speed, null, tint = c.textMuted, modifier = Modifier.size(13.dp))
                                        }
                                        Text(
                                            text = if (testingThis) "…" else "Test",
                                            color = c.text,
                                            fontSize = 11.5.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                    if (selected) {
                                        Box(
                                            modifier = Modifier
                                                .size(24.dp)
                                                .clip(CircleShape)
                                                .background(c.primary),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(Icons.Rounded.Check, "Selected", tint = c.onPrimary, modifier = Modifier.size(15.dp))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

// =============================================================================
// 4. APPEARANCE
// =============================================================================
@Composable
private fun AppearanceSubPage(ui: BoxviUiState, vm: BoxviViewModel) {
    val c = LocalBoxviColors.current
    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            BoxviCard(radius = 22.dp) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Color Theme", color = c.text, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold)
                    BOXVI_PALETTES.chunked(4).forEach { row ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            row.forEach { pal ->
                                val sel = ui.prefs.palette == pal.id
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(16.dp))
                                        .background(if (sel) c.surfaceHighest else c.surfaceHigh)
                                        .border(
                                            if (sel) 1.5.dp else 1.dp,
                                            if (sel) pal.swatch.copy(alpha = 0.85f) else Color.Transparent,
                                            RoundedCornerShape(16.dp)
                                        )
                                        .boxviPressClickable(pressedScale = 0.94f) { vm.setPalette(pal.id) }
                                        .padding(vertical = 10.dp, horizontal = 4.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(24.dp)
                                            .clip(CircleShape)
                                            .background(pal.swatch)
                                            .border(1.dp, Color(0x55808080), CircleShape),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (sel) {
                                            Icon(
                                                imageVector = Icons.Rounded.Check,
                                                contentDescription = null,
                                                tint = if (pal.id == "mono-light" || pal.id == "oled") Color.White else Color(0xFF090B10),
                                                modifier = Modifier.size(14.dp)
                                            )
                                        }
                                    }
                                    Text(
                                        text = pal.name,
                                        color = if (sel) c.text else c.textMuted,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        textAlign = TextAlign.Center
                                    )
                                }
                            }
                            repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
            }
        }
        item {
            BoxviCard(radius = 22.dp) {
                Column {
                    BoxviSettingsRow(
                        icon = Icons.Rounded.Title,
                        iconTint = c.accentCyan,
                        title = "Clean Release Titles",
                        subtitle = if (ui.prefs.cleanTitles) "Hiding dots & release tags" else "Off — showing original filenames",
                        trailing = { Switch(checked = ui.prefs.cleanTitles, onCheckedChange = { vm.setCleanTitles(it) }) }
                    )
                    BoxviHairline()
                    BoxviSettingsRow(
                        icon = Icons.Rounded.Vibration,
                        iconTint = c.accentGreen,
                        title = "Haptic Feedback",
                        subtitle = "Subtle vibration on controls",
                        trailing = { Switch(checked = ui.prefs.hapticsEnabled, onCheckedChange = { vm.setHaptics(it) }) }
                    )
                }
            }
        }
    }
}

// =============================================================================
// 5. NOTIFICATIONS (Local Phone Completion Alerts + TorBox Remote Channels)
// =============================================================================
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun NotificationsSubPage(ui: BoxviUiState, vm: BoxviViewModel) {
    val c = LocalBoxviColors.current
    val ctx = LocalContext.current
    var setupChannel by remember { mutableStateOf<String?>(null) }
    var hasNotifPermission by remember { mutableStateOf(BoxviNotifications.hasPostPermission(ctx)) }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasNotifPermission = granted || BoxviNotifications.hasPostPermission(ctx)
        if (!granted) {
            vm.showToast("Notification permission denied in Android settings")
        }
    }

    val tb = ui.torboxSettings

    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        // Section 1: Phone Alerts (100% local Android notifications, zero FCM)
        item { SectionLabel("Phone Alerts", accentColor = c.primary) }
        item {
            BoxviCard(radius = 22.dp) {
                Column {
                    if (!hasNotifPermission && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(c.accentAmber.copy(alpha = 0.12f))
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(Icons.Rounded.NotificationsActive, null, tint = c.accentAmber, modifier = Modifier.size(19.dp))
                            Text(
                                text = "Allow Android notification permission so Boxvi can alert you when downloads finish.",
                                color = c.text,
                                fontSize = 12.sp,
                                lineHeight = 16.sp,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = "Allow",
                                color = c.accentAmber,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.ExtraBold,
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(c.accentAmber.copy(alpha = 0.20f))
                                    .boxviPressClickable { permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) }
                                    .padding(horizontal = 12.dp, vertical = 6.dp)
                            )
                        }
                        BoxviHairline()
                    }
                    BoxviSettingsRow(
                        icon = Icons.Rounded.CloudDone,
                        iconTint = c.accentGreen,
                        title = "Cloud Transfer Completed",
                        subtitle = "Alert when TorBox finishes or fails a torrent, NZB, or link",
                        trailing = {
                            Switch(
                                checked = ui.prefs.phoneCloudAlerts,
                                onCheckedChange = { enabled ->
                                    vm.setPhoneCloudAlerts(enabled)
                                    if (enabled && !hasNotifPermission && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                        permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                    }
                                }
                            )
                        }
                    )
                    BoxviHairline()
                    BoxviSettingsRow(
                        icon = Icons.Rounded.DownloadDone,
                        iconTint = c.accentCyan,
                        title = "Device Download Finished",
                        subtitle = "Alert when a file finishes saving to Downloads/Boxvi",
                        trailing = {
                            Switch(
                                checked = ui.prefs.phoneDeviceAlerts,
                                onCheckedChange = { enabled ->
                                    vm.setPhoneDeviceAlerts(enabled)
                                    if (enabled && !hasNotifPermission && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                        permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                    }
                                }
                            )
                        }
                    )
                }
            }
        }

        // Section 2: TorBox Account Channels
        item { SectionLabel("TorBox Channels", accentColor = c.primary) }
        item {
            BoxviCard(radius = 22.dp) {
                Column {
                    BoxviSettingsRow(
                        icon = Icons.Rounded.Email,
                        iconTint = c.accentCyan,
                        title = "Email Alerts",
                        subtitle = "Sent to your registered TorBox email",
                        trailing = {
                            Switch(checked = tb.emailNotifications, onCheckedChange = {
                                vm.updateTorBoxSetting(buildBoolSettingPatch("email_notifications", it))
                            })
                        }
                    )
                    BoxviHairline()
                    BoxviSettingsRow(
                        icon = Icons.Rounded.RssFeed,
                        iconTint = c.accentAmber,
                        title = "Notification RSS Feed",
                        subtitle = if (tb.rssNotifications) "Active — tap to copy private URL" else "Publish alerts to your RSS reader",
                        trailing = {
                            Switch(checked = tb.rssNotifications, onCheckedChange = {
                                vm.updateTorBoxSetting(buildBoolSettingPatch("rss_notifications", it))
                            })
                        },
                        onClick = {
                            val key = vm.getRawApiKeyForSensitiveView()
                            if (key.isNotBlank()) {
                                copyToClipboard(ctx, "TorBox Notifications RSS", "https://api.torbox.app/v1/api/notifications/rss?token=$key", sensitive = true)
                                vm.showCopyToast("Private RSS URL copied")
                            }
                        }
                    )
                }
            }
        }

        item { SectionLabel("External Channels", accentColor = c.primary) }
        item {
            BoxviCard(radius = 22.dp) {
                Column {
                    BoxviSettingsRow(
                        icon = Icons.AutoMirrored.Rounded.Send,
                        iconTint = c.accentCyan,
                        title = "Telegram Bot",
                        subtitle = if (tb.telegramId.isNotBlank()) "Connected · •••${tb.telegramId.takeLast(4)}" else "Start TorBox bot & enter Chat ID",
                        trailing = {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                TrailingPill(if (tb.telegramId.isNotBlank()) "Connected" else "Set up", positive = tb.telegramId.isNotBlank())
                                Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = c.textMuted, modifier = Modifier.size(19.dp))
                            }
                        },
                        onClick = { setupChannel = "telegram" }
                    )
                    BoxviHairline()
                    BoxviSettingsRow(
                        icon = Icons.Rounded.Forum,
                        iconTint = Color(0xFF60A5FA),
                        title = "Discord Direct Messages",
                        subtitle = if (tb.discordId.isNotBlank()) "Connected · •••${tb.discordId.takeLast(4)}" else "Join TorBox Discord & paste User ID",
                        trailing = {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                TrailingPill(if (tb.discordId.isNotBlank()) "Connected" else "Set up", positive = tb.discordId.isNotBlank())
                                Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = c.textMuted, modifier = Modifier.size(19.dp))
                            }
                        },
                        onClick = { setupChannel = "discord" }
                    )
                    BoxviHairline()
                    BoxviSettingsRow(
                        icon = Icons.Rounded.Webhook,
                        iconTint = c.accentGreen,
                        title = "Custom Webhook",
                        subtitle = if (tb.webhookUrl.isNotBlank()) "Webhook saved" else "Discord channel, ntfy.sh or Home Assistant",
                        trailing = {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                TrailingPill(if (tb.webhookUrl.isNotBlank()) "Connected" else "Set up", positive = tb.webhookUrl.isNotBlank())
                                Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = c.textMuted, modifier = Modifier.size(19.dp))
                            }
                        },
                        onClick = { setupChannel = "webhook" }
                    )
                }
            }
        }

        item {
            Button(
                onClick = { vm.sendTestNotification() },
                modifier = Modifier.fillMaxWidth().height(46.dp),
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(containerColor = c.pillActive, contentColor = c.onPillActive)
            ) {
                Text("Send Test Notification", fontSize = 13.sp, fontWeight = FontWeight.ExtraBold)
            }
        }
    }

    setupChannel?.let { ch ->
        var value by remember(ch) {
            mutableStateOf(
                when (ch) {
                    "telegram" -> tb.telegramId
                    "discord" -> tb.discordId
                    else -> tb.webhookUrl
                }
            )
        }
        ModalBottomSheet(onDismissRequest = { setupChannel = null }, containerColor = c.surface) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp).padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = when (ch) {
                        "telegram" -> "Set Up Telegram Notifications"
                        "discord" -> "Set Up Discord Notifications"
                        else -> "Set Up Custom Webhook"
                    },
                    color = c.text,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.ExtraBold
                )
                when (ch) {
                    "telegram" -> {
                        GuideStepRow(1, "Open Telegram and send /start to @TorBoxAppBot so the bot can message you.")
                        GuideStepRow(2, "Find your numeric Telegram User ID (e.g. via @userinfobot).")
                        GuideStepRow(3, "Paste your numeric Telegram ID below and tap Save & Enable.")
                    }
                    "discord" -> {
                        GuideStepRow(1, "Join the official TorBox Discord server so the TorBox bot shares a server with you.")
                        GuideStepRow(2, "Enable Developer Mode in Discord, tap your profile, and copy your numeric User ID.")
                        GuideStepRow(3, "Allow Direct Messages from server members, then paste your Discord ID below.")
                    }
                    else -> {
                        GuideStepRow(1, "Create an HTTPS webhook endpoint (Discord webhook, ntfy, Home Assistant, or custom server).")
                        GuideStepRow(2, "Paste the full https:// URL below and tap Save & Enable.")
                    }
                }
                SlimInputBox(
                    value = value,
                    onValueChange = { value = it },
                    placeholder = when (ch) {
                        "telegram" -> "Numeric Telegram ID (e.g. 123456789)"
                        "discord" -> "Numeric Discord User ID"
                        else -> "https://..."
                    }
                )
                Button(
                    onClick = {
                        vm.updateTorBoxSetting(buildNotificationChannelPatch(ch, value), "Channel saved")
                        setupChannel = null
                    },
                    modifier = Modifier.fillMaxWidth().height(46.dp),
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(containerColor = c.pillActive, contentColor = c.onPillActive)
                ) { Text("Save & Enable", fontWeight = FontWeight.ExtraBold) }
            }
        }
    }
}

// =============================================================================
// 6. SECURITY & PRIVACY
// =============================================================================
@Composable
private fun SecuritySubPage(ui: BoxviUiState, vm: BoxviViewModel) {
    val c = LocalBoxviColors.current
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item {
            BoxviCard(radius = 22.dp) {
                Column {
                    BoxviSettingsRow(
                        icon = Icons.Rounded.Fingerprint,
                        iconTint = c.accentGreen,
                        title = "Biometric App Lock",
                        subtitle = "Require fingerprint or face unlock",
                        trailing = { Switch(checked = ui.prefs.biometricLock, onCheckedChange = { vm.setBiometricLock(it) }) }
                    )
                    BoxviHairline()
                    BoxviSettingsRow(
                        icon = Icons.Rounded.VisibilityOff,
                        iconTint = Color(0xFF60A5FA),
                        title = "Hide in App Switcher",
                        subtitle = "Hide preview in Android Recents",
                        trailing = { Switch(checked = ui.prefs.hideInRecents, onCheckedChange = { vm.setHideInRecents(it) }) }
                    )
                    BoxviHairline()
                    BoxviSettingsRow(
                        icon = Icons.Rounded.CleaningServices,
                        iconTint = c.accentAmber,
                        title = "Clear Temporary Cache",
                        subtitle = "Removes cached posters & playlists only",
                        onClick = { vm.clearLocalCache() }
                    )
                }
            }
        }
    }
}

// =============================================================================
// 7. DEVICE DOWNLOADS SETTINGS
// =============================================================================
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DeviceDownloadsSubPage(ui: BoxviUiState, vm: BoxviViewModel) {
    val c = LocalBoxviColors.current
    val ctx = LocalContext.current
    var showLimitSheet by remember { mutableStateOf(false) }

    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item {
            BoxviCard(radius = 22.dp) {
                Column {
                    BoxviSettingsRow(
                        icon = Icons.Rounded.Folder,
                        iconTint = Color(0xFF60A5FA),
                        title = "Download Folder",
                        subtitle = getBoxviDownloadDir(ctx).absolutePath
                    )
                    BoxviHairline()
                    BoxviSettingsRow(
                        icon = Icons.Rounded.Bolt,
                        iconTint = c.accentAmber,
                        title = "Speed Limit",
                        subtitle = if (ui.prefs.speedLimitMbps <= 0) "Unlimited" else "${ui.prefs.speedLimitMbps} MB/s",
                        onClick = { showLimitSheet = true }
                    )
                    BoxviHairline()
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Concurrent Downloads", color = c.text, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        ConnectedButtonBar(
                            items = listOf(1, 2, 3).map { n ->
                                ConnectedActionItem("$n at once", active = ui.prefs.maxConcurrent == n, onClick = { vm.setMaxConcurrent(n) })
                            }
                        )
                    }
                    BoxviHairline()
                    BoxviSettingsRow(
                        icon = Icons.Rounded.Wifi,
                        iconTint = c.accentCyan,
                        title = "Wi-Fi Only",
                        subtitle = "Pause automatically on mobile data",
                        trailing = { Switch(checked = ui.prefs.wifiOnly, onCheckedChange = { vm.setWifiOnly(it) }) }
                    )
                    BoxviHairline()
                    BoxviSettingsRow(
                        icon = Icons.Rounded.BatteryChargingFull,
                        iconTint = c.accentAmber,
                        title = "Only While Charging",
                        subtitle = "Pause large transfers on battery",
                        trailing = { Switch(checked = ui.prefs.chargingOnly, onCheckedChange = { vm.setChargingOnly(it) }) }
                    )
                    BoxviHairline()
                    BoxviSettingsRow(
                        icon = Icons.Rounded.VerifiedUser,
                        iconTint = c.accentGreen,
                        title = "Verify File Integrity",
                        subtitle = "Verify MD5 after finishing",
                        trailing = { Switch(checked = ui.prefs.autoVerifyMd5, onCheckedChange = { vm.setAutoVerifyMd5(it) }) }
                    )
                    BoxviHairline()
                    BoxviSettingsRow(
                        icon = Icons.Rounded.PowerSettingsNew,
                        iconTint = c.accentAmber,
                        title = "Background Battery Permission",
                        subtitle = if (ui.batteryOptimizedIgnored) "Unrestricted — safe for large files" else "Tap to allow background downloads",
                        trailing = {
                            TrailingPill(
                                text = if (ui.batteryOptimizedIgnored) "Allowed" else "Allow",
                                positive = ui.batteryOptimizedIgnored
                            )
                        },
                        onClick = { openBatteryOptimizationDialog(ctx) }
                    )
                }
            }
        }
    }

    if (showLimitSheet) {
        ModalBottomSheet(onDismissRequest = { showLimitSheet = false }, containerColor = c.surface) {
            Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp).padding(bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Download Speed Limit", color = c.text, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                listOf(0 to "Unlimited", 5 to "5 MB/s", 10 to "10 MB/s", 25 to "25 MB/s", 50 to "50 MB/s").forEach { (limit, label) ->
                    BoxviCard(
                        radius = 18.dp,
                        borderColor = if (ui.prefs.speedLimitMbps == limit) c.primary else c.border,
                        onClick = { vm.setSpeedLimit(limit); showLimitSheet = false }
                    ) {
                        Row(Modifier.fillMaxWidth().padding(14.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(label, color = c.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                            if (ui.prefs.speedLimitMbps == limit) Icon(Icons.Rounded.Check, null, tint = c.primary)
                        }
                    }
                }
            }
        }
    }
}

// =============================================================================
// 8. CLOUD & STORAGE HUB (Merged TorBox Rules + 5 Official Cloud Providers, NO Dropbox)
// =============================================================================
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CloudHubSubPage(ui: BoxviUiState, vm: BoxviViewModel, initialTab: Int = 0) {
    val c = LocalBoxviColors.current
    val ctx = LocalContext.current
    val tb = ui.torboxSettings
    var tabIdx by remember(initialTab) { mutableIntStateOf(initialTab) }
    var activeGuide by remember { mutableStateOf<String?>(null) }

    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item {
            MorphingSegmentedBar(
                options = listOf("TorBox Rules", "Cloud Storage"),
                selectedIndex = tabIdx,
                onSelect = { tabIdx = it }
            )
        }

        if (tabIdx == 0) {
            item {
                BoxviCard(radius = 22.dp) {
                    Column {
                        Column(modifier = Modifier.padding(15.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                            Text("Default Seeding", color = c.text, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold)
                            ConnectedButtonBar(
                                items = listOf("Auto", "Always", "Never").mapIndexed { idx, label ->
                                    ConnectedActionItem(
                                        label = label,
                                        active = (tb.seedTorrents - 1).coerceIn(0, 2) == idx,
                                        onClick = { vm.updateTorBoxSetting(buildIntSettingPatch("seed_torrents", idx + 1)) }
                                    )
                                }
                            )
                        }
                        BoxviHairline()
                        BoxviSettingsRow(
                            icon = Icons.Rounded.FolderZip,
                            iconTint = Color(0xFF60A5FA),
                            title = "Allow ZIP Links",
                            subtitle = "Bundle multi-file folders as one ZIP",
                            trailing = {
                                Switch(checked = tb.allowZipped, onCheckedChange = {
                                    vm.updateTorBoxSetting(buildBoolSettingPatch("allow_zipped", it))
                                })
                            }
                        )
                        BoxviHairline()
                        BoxviSettingsRow(
                            icon = Icons.Rounded.Link,
                            iconTint = c.accentCyan,
                            title = "Clean Filenames in Links",
                            subtitle = "Shows exact filename in video players",
                            trailing = {
                                Switch(checked = tb.appendFilenameToLinks, onCheckedChange = {
                                    vm.updateTorBoxSetting(buildBoolSettingPatch("append_filename_to_links", it))
                                })
                            }
                        )
                        BoxviHairline()
                        BoxviSettingsRow(
                            icon = Icons.Rounded.Dns,
                            iconTint = c.accentGreen,
                            title = "Show Tracker on Cards",
                            subtitle = "Display active tracker info on Home",
                            trailing = {
                                Switch(checked = tb.showTrackerInfo, onCheckedChange = {
                                    vm.updateTorBoxSetting(buildBoolSettingPatch("show_tracker_info", it))
                                })
                            }
                        )
                        BoxviHairline()
                        BoxviSettingsRow(
                            icon = Icons.Rounded.AutoAwesome,
                            iconTint = c.accentAmber,
                            title = "TorBox AI Assistant",
                            subtitle = "Show AI helper button on Home",
                            trailing = {
                                Switch(checked = !tb.disableAi, onCheckedChange = {
                                    vm.updateTorBoxSetting(buildBoolSettingPatch("disable_ai", !it))
                                })
                            }
                        )
                    }
                }
            }
        } else {
            item {
                BoxviCard(
                    radius = 20.dp,
                    bgColor = c.accentAmber.copy(alpha = 0.14f),
                    borderColor = c.accentAmber.copy(alpha = 0.34f)
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                            Icon(Icons.Rounded.GppMaybe, null, tint = c.accentAmber, modifier = Modifier.size(18.dp))
                            Text("Third-Party Services · Not Affiliated with Boxvi", color = c.accentAmber, fontSize = 12.5.sp, fontWeight = FontWeight.ExtraBold)
                        }
                        Text(
                            text = "Boxvi has no servers of its own. Transfers run directly between TorBox and the service you connect. Keys sync straight to your TorBox account.",
                            color = c.text,
                            fontSize = 12.sp,
                            lineHeight = 17.sp
                        )
                    }
                }
            }

            item { SectionLabel("Cloud Upload Destinations", accentColor = c.primary) }
            item {
                BoxviCard(radius = 22.dp) {
                    Column {
                        CloudRow(
                            name = "Google Drive",
                            sub = if (tb.googleDriveFolderId.isNotBlank()) "Folder ID saved · OAuth via torbox.app" else "OAuth via torbox.app · Optional Folder ID",
                            tint = Color(0xFF60A5FA),
                            linked = tb.googleDriveFolderId.isNotBlank()
                        ) { activeGuide = "gdrive" }
                        BoxviHairline()
                        CloudRow(
                            name = "Microsoft OneDrive",
                            sub = if (tb.onedriveSavePath.isNotBlank()) "Path: ${tb.onedriveSavePath}" else "OAuth via torbox.app · Optional Save Path",
                            tint = c.accentCyan,
                            linked = tb.onedriveSavePath.isNotBlank()
                        ) { activeGuide = "onedrive" }
                        BoxviHairline()
                        CloudRow(
                            name = "Gofile",
                            sub = if (tb.gofileApiKey.isNotBlank()) "API key synced on TorBox" else "Guest or account API key",
                            tint = c.accentGreen,
                            linked = tb.gofileApiKey.isNotBlank()
                        ) { activeGuide = "gofile" }
                        BoxviHairline()
                        CloudRow(
                            name = "Pixeldrain",
                            sub = if (tb.pixeldrainApiKey.isNotBlank()) "API key synced on TorBox" else "Requires API key · Max 100 GB",
                            tint = c.accentPurple,
                            linked = tb.pixeldrainApiKey.isNotBlank()
                        ) { activeGuide = "pixeldrain" }
                        BoxviHairline()
                        CloudRow(
                            name = "1Fichier",
                            sub = if (tb.onefichierApiKey.isNotBlank()) "API key synced on TorBox" else "Guest or API key · Max 2 GB",
                            tint = c.accentAmber,
                            linked = tb.onefichierApiKey.isNotBlank()
                        ) { activeGuide = "1fichier" }
                    }
                }
            }

            item { SectionLabel("Download Speed Booster", accentColor = c.primary) }
            item {
                BoxviCard(radius = 22.dp, borderColor = c.danger.copy(alpha = 0.40f)) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        BoxviSettingsRow(
                            icon = Icons.Rounded.Bolt,
                            iconTint = c.danger,
                            title = "MEGA Account",
                            subtitle = "Speeds up downloading MEGA links into TorBox",
                            trailing = { TrailingPill("Set up", danger = true) },
                            onClick = { activeGuide = "mega" }
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(c.dangerBg)
                                .padding(11.dp)
                        ) {
                            Text(
                                text = "Important: MEGA requires saving your MEGA email and password on TorBox servers. Never reuse your main password.",
                                color = c.danger,
                                fontSize = 11.5.sp,
                                lineHeight = 16.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }
        }
    }

    activeGuide?.let { prov ->
        var valueInput by remember(prov) {
            mutableStateOf(
                when (prov) {
                    "gdrive" -> tb.googleDriveFolderId
                    "onedrive" -> tb.onedriveSavePath
                    "gofile" -> tb.gofileApiKey
                    "pixeldrain" -> tb.pixeldrainApiKey
                    "1fichier" -> tb.onefichierApiKey
                    else -> ""
                }
            )
        }
        var megaEmail by remember { mutableStateOf("") }
        var megaPass by remember { mutableStateOf("") }

        ModalBottomSheet(onDismissRequest = { activeGuide = null }, containerColor = c.surface) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp).padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                when (prov) {
                    "gdrive", "onedrive" -> {
                        val isDrive = prov == "gdrive"
                        val label = if (isDrive) "Google Drive" else "OneDrive"
                        val settingKey = if (isDrive) "google_drive_folder_id" else "onedrive_save_path"
                        Text("Connect $label", color = c.text, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold)
                        GuideStepRow(1, "Tap Open TorBox Integrations below to authorize $label directly on torbox.app.")
                        GuideStepRow(2, if (isDrive) "Optional: paste a target Google Drive Folder ID below and save to TorBox." else "Optional: set a target OneDrive Save Path below (e.g. /TorBox).")
                        SlimInputBox(
                            value = valueInput,
                            onValueChange = { valueInput = it },
                            placeholder = if (isDrive) "Google Drive Folder ID (optional)" else "OneDrive Save Path (optional)",
                            mono = true
                        )
                        ConnectedButtonBar(
                            items = listOf(
                                ConnectedActionItem("Open Integrations", icon = Icons.Rounded.NorthEast) {
                                    openCustomTab(ctx, "https://torbox.app/settings?section=integrations")
                                },
                                ConnectedActionItem("Save Setting", active = true) {
                                    vm.updateTorBoxSetting(buildStringSettingPatch(settingKey, valueInput), "$label setting saved")
                                    activeGuide = null
                                }
                            )
                        )
                    }
                    "mega" -> {
                        Text("MEGA Download Speed Booster", color = c.danger, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold)
                        Text("Your MEGA credentials are sent directly to TorBox so TorBox can bypass MEGA guest caps.", color = c.textMuted, fontSize = 12.sp)
                        SlimInputBox(value = megaEmail, onValueChange = { megaEmail = it }, placeholder = "MEGA email")
                        SlimInputBox(value = megaPass, onValueChange = { megaPass = it }, placeholder = "MEGA password (use a unique password)", password = true)
                        Button(
                            onClick = {
                                vm.updateTorBoxSetting(buildMegaCredentialsPatch(megaEmail, megaPass), "MEGA booster updated")
                                activeGuide = null
                            },
                            enabled = megaEmail.isNotBlank() && megaPass.isNotBlank(),
                            modifier = Modifier.fillMaxWidth().height(46.dp),
                            shape = CircleShape,
                            colors = ButtonDefaults.buttonColors(containerColor = c.danger, contentColor = Color.White)
                        ) { Text("Save to TorBox", fontWeight = FontWeight.ExtraBold) }
                    }
                    else -> {
                        val (title, keyName) = when (prov) {
                            "pixeldrain" -> "Pixeldrain API Key" to "pixeldrain_api_key"
                            "1fichier" -> "1Fichier API Key" to "onefichier_api_key"
                            else -> "Gofile API Key" to "gofile_api_key"
                        }
                        Text(title, color = c.text, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold)
                        if (prov == "pixeldrain") {
                            GuideStepRow(1, "Sign in to pixeldrain.com and open User → API Keys.")
                            GuideStepRow(2, "Create an API key and paste it below (max 100 GB per transfer).")
                        } else if (prov == "1fichier") {
                            GuideStepRow(1, "1Fichier works without a key as guest (max 2 GB), or paste your API key from 1fichier.com.")
                        } else {
                            GuideStepRow(1, "Gofile works as guest out of the box, or paste your account token from gofile.io/myProfile.")
                        }
                        SlimInputBox(value = valueInput, onValueChange = { valueInput = it }, placeholder = "Paste API key (empty to clear)", mono = true)
                        Button(
                            onClick = {
                                vm.updateTorBoxSetting(buildStringSettingPatch(keyName, valueInput), "$title saved to TorBox")
                                activeGuide = null
                            },
                            modifier = Modifier.fillMaxWidth().height(46.dp),
                            shape = CircleShape,
                            colors = ButtonDefaults.buttonColors(containerColor = c.pillActive, contentColor = c.onPillActive)
                        ) { Text("Save to TorBox", fontWeight = FontWeight.ExtraBold) }
                    }
                }
            }
        }
    }
}

@Composable
private fun CloudRow(name: String, sub: String, tint: Color, linked: Boolean, onClick: () -> Unit) {
    val c = LocalBoxviColors.current
    BoxviSettingsRow(
        icon = Icons.Rounded.CloudUpload,
        iconTint = tint,
        title = name,
        subtitle = sub,
        trailing = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                TrailingPill(if (linked) "Linked" else "Set up", positive = linked)
                Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = c.textMuted, modifier = Modifier.size(19.dp))
            }
        },
        onClick = onClick
    )
}

// =============================================================================
// 9. RSS, TAGS & TOOLS HUB (RSS Edit/Items + Tag Rename/Delete + WebDAV/Sites/NNTP/Inspector)
// =============================================================================
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RssToolsSubPage(ui: BoxviUiState, vm: BoxviViewModel, initialTab: Int = 0) {
    val c = LocalBoxviColors.current
    val ctx = LocalContext.current
    val tb = ui.torboxSettings
    var mainTab by remember(initialTab) { mutableIntStateOf(initialTab) }
    var toolsSubTab by remember { mutableIntStateOf(0) }
    var showAddRss by remember { mutableStateOf(false) }
    var editingFeed by remember { mutableStateOf<RssFeedItem?>(null) }
    var expandedFeedIds by remember { mutableStateOf<Set<Long>>(emptySet()) }
    var renamingTag by remember { mutableStateOf<TagRecord?>(null) }
    var hosterQuery by remember { mutableStateOf("") }
    var inspectorInput by remember { mutableStateOf("") }
    val parsedItems = remember(inspectorInput) {
        if (inspectorInput.isBlank()) emptyList()
        else runCatching { parseLinksInput(inspectorInput) }.getOrDefault(emptyList())
    }

    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item {
            MorphingSegmentedBar(
                options = listOf("RSS (${ui.rssFeeds.size})", "Tags (${ui.tags.size})", "Tools"),
                selectedIndex = mainTab,
                onSelect = { mainTab = it }
            )
        }

        when (mainTab) {
            0 -> {
                item {
                    Button(
                        onClick = { showAddRss = true },
                        modifier = Modifier.fillMaxWidth().height(44.dp),
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(containerColor = c.pillActive, contentColor = c.onPillActive)
                    ) {
                        Icon(Icons.Rounded.Add, null, modifier = Modifier.size(17.dp))
                        Spacer(Modifier.width(5.dp))
                        Text("Test & Add RSS Feed", fontSize = 13.sp, fontWeight = FontWeight.ExtraBold)
                    }
                }
                if (ui.rssFeeds.isEmpty()) {
                    item {
                        BoxviCard(radius = 22.dp) {
                            Text("No RSS feeds configured yet.", color = c.textMuted, fontSize = 12.5.sp, modifier = Modifier.padding(16.dp))
                        }
                    }
                } else {
                    items(ui.rssFeeds, key = { it.id }) { feed ->
                        val isExpanded = expandedFeedIds.contains(feed.id)
                        val feedEntries = ui.rssItemsByFeed[feed.id]
                        BoxviCard(
                            radius = 22.dp,
                            ambientGlow = if (feed.status == "active") c.accentAmber else null
                        ) {
                            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Text(feed.name, color = c.text, fontSize = 13.5.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.weight(1f).padding(end = 8.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    BoxviBadge(feed.status, if (feed.status == "active") c.accentGreen else c.accentAmber)
                                }
                                Text(feed.url, color = c.textMuted, fontSize = 11.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                ConnectedButtonBar(
                                    items = listOf(
                                        ConnectedActionItem("Scan", onClick = { vm.controlRssFeed(feed.id, "update") }),
                                        ConnectedActionItem("Edit", onClick = { editingFeed = feed }),
                                        ConnectedActionItem(if (isExpanded) "Hide" else "Items", active = isExpanded) {
                                            if (isExpanded) {
                                                expandedFeedIds = expandedFeedIds - feed.id
                                            } else {
                                                expandedFeedIds = expandedFeedIds + feed.id
                                                vm.loadRssFeedItems(feed.id)
                                            }
                                        }
                                    )
                                )
                                ConnectedButtonBar(
                                    items = listOf(
                                        ConnectedActionItem(
                                            label = if (feed.status == "paused") "Resume" else "Pause",
                                            onClick = { vm.controlRssFeed(feed.id, if (feed.status == "paused") "resume" else "pause") }
                                        ),
                                        ConnectedActionItem("Delete", iconTint = c.danger, onClick = { vm.controlRssFeed(feed.id, "delete") })
                                    )
                                )
                                if (isExpanded) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(14.dp))
                                            .background(c.surfaceHigh)
                                            .padding(10.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        when {
                                            feedEntries == null -> Text("Loading feed items…", color = c.textMuted, fontSize = 11.5.sp)
                                            feedEntries.isEmpty() -> Text("No scraped items recorded for this feed yet.", color = c.textMuted, fontSize = 11.5.sp)
                                            else -> feedEntries.take(8).forEachIndexed { i, entry ->
                                                if (i > 0) BoxviHairline()
                                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                                    Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                                        Text(entry.title, color = c.text, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                        if (entry.createdAt.isNotBlank()) {
                                                            Text(entry.createdAt.take(10), color = c.textMuted, fontSize = 10.5.sp)
                                                        }
                                                    }
                                                    if (entry.status.isNotBlank()) {
                                                        TrailingPill(entry.status, positive = entry.status.equals("added", true) || entry.status.equals("downloaded", true))
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            1 -> {
                if (ui.tags.isEmpty()) {
                    item {
                        BoxviCard(radius = 22.dp) {
                            Text("No tags created yet. Add tags from any item's Details → Info tab.", color = c.textMuted, fontSize = 12.5.sp, modifier = Modifier.padding(16.dp))
                        }
                    }
                } else {
                    item {
                        BoxviCard(radius = 22.dp) {
                            Column {
                                ui.tags.forEachIndexed { idx, tag ->
                                    if (idx > 0) BoxviHairline()
                                    Row(
                                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                            Text(tag.name, color = c.text, fontSize = 13.5.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            Text("${tag.count} items · ${formatBytes(tag.totalBytes)}", color = c.textMuted, fontSize = 11.5.sp)
                                        }
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Box(
                                                modifier = Modifier
                                                    .size(34.dp)
                                                    .clip(CircleShape)
                                                    .background(c.surfaceHigh)
                                                    .border(0.75.dp, c.borderStrong, CircleShape)
                                                    .boxviPressClickable { renamingTag = tag },
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Icon(Icons.Rounded.Edit, "Rename tag", tint = c.text, modifier = Modifier.size(16.dp))
                                            }
                                            Box(
                                                modifier = Modifier
                                                    .size(34.dp)
                                                    .clip(CircleShape)
                                                    .background(c.dangerBg)
                                                    .boxviPressClickable { vm.deleteTag(tag.id) },
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Icon(Icons.Rounded.DeleteOutline, "Delete tag", tint = c.danger, modifier = Modifier.size(17.dp))
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            else -> {
                item {
                    ConnectedButtonBar(
                        items = listOf(
                            ConnectedActionItem("WebDAV", active = toolsSubTab == 0, onClick = { toolsSubTab = 0 }),
                            ConnectedActionItem("Sites", active = toolsSubTab == 1, onClick = { toolsSubTab = 1 }),
                            ConnectedActionItem("Usenet", active = toolsSubTab == 2, onClick = { toolsSubTab = 2 }),
                            ConnectedActionItem("Inspect", active = toolsSubTab == 3, onClick = { toolsSubTab = 3 })
                        )
                    )
                }

                when (toolsSubTab) {
                    0 -> {
                        item {
                            BoxviCard(radius = 22.dp) {
                                Column {
                                    BoxviSettingsRow(
                                        icon = Icons.Rounded.FolderCopy,
                                        iconTint = c.accentCyan,
                                        title = "WebDAV Endpoint",
                                        subtitle = "https://webdav.torbox.app",
                                        trailing = {
                                            BoxviCopyPill(label = "Copy") {
                                                copyToClipboard(ctx, "TorBox WebDAV", "https://webdav.torbox.app")
                                                vm.showCopyToast("WebDAV URL copied")
                                            }
                                        }
                                    )
                                    BoxviHairline()
                                    BoxviSettingsRow(
                                        icon = Icons.Rounded.FolderOpen,
                                        iconTint = c.primary,
                                        title = "WebDAV Explorer Folder View",
                                        subtitle = "Group items into clean folders",
                                        trailing = {
                                            Switch(checked = tb.webdavUseFolderView, onCheckedChange = {
                                                vm.updateTorBoxSetting(buildBoolSettingPatch("webdav_use_folder_view", it))
                                            })
                                        }
                                    )
                                    BoxviHairline()
                                    BoxviSettingsRow(
                                        icon = Icons.AutoMirrored.Rounded.ViewList,
                                        iconTint = c.accentAmber,
                                        title = "WebDAV Flatten Files",
                                        subtitle = "Show all files at top level",
                                        trailing = {
                                            Switch(checked = tb.webdavFlatten, onCheckedChange = {
                                                vm.updateTorBoxSetting(buildBoolSettingPatch("webdav_flatten", it))
                                            })
                                        }
                                    )
                                    BoxviHairline()
                                    BoxviSettingsRow(
                                        icon = Icons.Rounded.Storage,
                                        iconTint = c.accentGreen,
                                        title = "WebDAV Local Files",
                                        subtitle = "Include local cached mounts",
                                        trailing = {
                                            Switch(checked = tb.webdavUseLocalFiles, onCheckedChange = {
                                                vm.updateTorBoxSetting(buildBoolSettingPatch("webdav_use_local_files", it))
                                            })
                                        }
                                    )
                                }
                            }
                        }
                    }

                    1 -> {
                        item {
                            BoxviSearchBar(
                                value = hosterQuery,
                                onValueChange = { hosterQuery = it },
                                placeholder = "Search supported sites (1Fichier, Gofile…)"
                            )
                        }
                        val filtered = ui.hosters.filter {
                            hosterQuery.isBlank() || it.name.contains(hosterQuery, true) || it.domains.any { d -> d.contains(hosterQuery, true) }
                        }
                        item {
                            BoxviCard(radius = 22.dp) {
                                Column {
                                    if (filtered.isEmpty()) {
                                        Text("No matching hosters found.", color = c.textMuted, fontSize = 12.5.sp, modifier = Modifier.padding(16.dp))
                                    } else {
                                        filtered.take(60).forEachIndexed { idx, h ->
                                            if (idx > 0) BoxviHairline()
                                            Row(
                                                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(h.name, color = c.text, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold)
                                                    Text(h.domains.take(2).joinToString(", "), color = c.textMuted, fontSize = 11.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                }
                                                Spacer(Modifier.width(8.dp))
                                                TrailingPill(if (h.status) "Online" else "Offline", positive = h.status, danger = !h.status)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    2 -> {
                        val u = ui.usenetProvider
                        val nntpPass = u?.password
                        item {
                            BoxviCard(radius = 22.dp, ambientGlow = c.accentCyan) {
                                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                                    Text("TorBox Pro NNTP Server", color = c.text, fontSize = 14.5.sp, fontWeight = FontWeight.ExtraBold)
                                    KeyValRow("Server", "${u?.host ?: "news.torbox.app"}:${u?.port ?: 563}", c.text)
                                    KeyValRow("Connections", (u?.maxConnections ?: 30).toString(), c.text)
                                    KeyValRow("Username", u?.username ?: "Requires Pro plan", c.text)
                                    if (!nntpPass.isNullOrBlank()) {
                                        KeyValRow("Password", nntpPass, c.accentCyan)
                                    }
                                    Spacer(Modifier.height(4.dp))
                                    ConnectedButtonBar(
                                        items = listOf(
                                            ConnectedActionItem("Copy Host", icon = Icons.Rounded.ContentCopy) {
                                                copyToClipboard(ctx, "NNTP Host", "${u?.host ?: "news.torbox.app"}:${u?.port ?: 563}")
                                                vm.showCopyToast("NNTP server copied")
                                            },
                                            ConnectedActionItem("Reset Password", active = true) { vm.resetUsenetPassword() }
                                        )
                                    )
                                }
                            }
                        }
                    }

                    else -> {
                        item {
                            BoxviCard(radius = 22.dp, ambientGlow = c.primary) {
                                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Text("Magnet & Hash Inspector", color = c.text, fontSize = 14.5.sp, fontWeight = FontWeight.ExtraBold)
                                    Text(
                                        text = "Paste a magnet link, 40-char infohash, NZB, or direct link to extract metadata or add directly to TorBox.",
                                        color = c.textMuted,
                                        fontSize = 12.sp,
                                        lineHeight = 17.sp
                                    )
                                    SlimInputBox(
                                        value = inspectorInput,
                                        onValueChange = { inspectorInput = it },
                                        placeholder = "magnet:?xt=urn:btih:… or infohash",
                                        mono = true
                                    )
                                    if (parsedItems.isNotEmpty()) {
                                        val first = parsedItems.first()
                                        val hash = first.cacheHash
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(14.dp))
                                                .background(c.surfaceHigh)
                                                .border(0.8.dp, c.borderStrong, RoundedCornerShape(14.dp))
                                                .padding(12.dp),
                                            verticalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                                Text(first.displayName, color = c.text, fontSize = 12.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                                                Spacer(Modifier.width(8.dp))
                                                BoxviBadge(
                                                    when (first.kind) {
                                                        ItemKind.USENET -> "Usenet"
                                                        ItemKind.WEBDL -> "Web"
                                                        else -> "Torrent"
                                                    },
                                                    c.accentCyan
                                                )
                                            }
                                            if (!hash.isNullOrBlank()) {
                                                Text("Hash: $hash", color = c.textMuted, fontSize = 11.sp, fontFamily = FontFamily.Monospace, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            }
                                        }
                                        ConnectedButtonBar(
                                            items = buildList {
                                                if (!hash.isNullOrBlank()) {
                                                    add(
                                                        ConnectedActionItem("Copy Hash", icon = Icons.Rounded.ContentCopy) {
                                                            copyToClipboard(ctx, "InfoHash", hash)
                                                            vm.showCopyToast("Hash copied")
                                                        }
                                                    )
                                                    add(
                                                        ConnectedActionItem("Copy Magnet", icon = Icons.Rounded.Link) {
                                                            copyToClipboard(ctx, "Magnet URI", "magnet:?xt=urn:btih:$hash")
                                                            vm.showCopyToast("Magnet URI copied")
                                                        }
                                                    )
                                                }
                                                add(
                                                    ConnectedActionItem("Add to TorBox", icon = Icons.Rounded.Add, active = true) {
                                                        vm.addMagnetOrLink(
                                                            input = first,
                                                            customName = null,
                                                            password = null,
                                                            seed = 1,
                                                            allowZip = true,
                                                            asQueued = false,
                                                            onlyIfCached = false
                                                        )
                                                        inspectorInput = ""
                                                    }
                                                )
                                            }
                                        )
                                    } else {
                                        Button(
                                            onClick = {
                                                readClipboardText(ctx)?.let {
                                                    inspectorInput = it
                                                    vm.showToast("Pasted from clipboard")
                                                } ?: vm.showToast("Clipboard is empty")
                                            },
                                            modifier = Modifier.fillMaxWidth().height(42.dp),
                                            shape = CircleShape,
                                            colors = ButtonDefaults.buttonColors(containerColor = c.surfaceHigh, contentColor = c.text)
                                        ) {
                                            Icon(Icons.Rounded.ContentPaste, null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text("Paste Link or InfoHash", fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                                        }
                                    }
                                }
                            }
                        }
                        item {
                            BoxviCard(radius = 22.dp) {
                                BoxviSettingsRow(
                                    icon = Icons.Rounded.Hub,
                                    iconTint = c.accentPurple,
                                    title = "TorBox MCP Server",
                                    subtitle = "https://api.torbox.app/mcp",
                                    trailing = {
                                        BoxviCopyPill(label = "Copy") {
                                            copyToClipboard(ctx, "TorBox MCP", "https://api.torbox.app/mcp")
                                            vm.showCopyToast("MCP endpoint copied")
                                        }
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // Live RSS Filter Tester & Add Sheet
    if (showAddRss) {
        var name by remember { mutableStateOf("") }
        var url by remember { mutableStateOf("") }
        var kindIdx by remember { mutableIntStateOf(0) }
        var includeWords by remember { mutableStateOf("2160p, WEB-DL") }
        var excludeWords by remember { mutableStateOf("CAM, TS") }

        val sampleReleases = remember {
            listOf(
                "Big.Buck.Bunny.2026.2160p.WEB-DL-OPEN",
                "Sintel.Remaster.2026.2160p.TS",
                "Tears.of.Steel.S01E02.2160p.WEB-DL",
                "Cosmos.Laundromat.1080p.HDCAM"
            )
        }
        val incList = remember(includeWords) {
            includeWords.split(",").map { it.trim().lowercase() }.filter { it.isNotEmpty() }
        }
        val excList = remember(excludeWords) {
            excludeWords.split(",").map { it.trim().lowercase() }.filter { it.isNotEmpty() }
        }

        ModalBottomSheet(onDismissRequest = { showAddRss = false }, containerColor = c.surface) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp).padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("New RSS Feed & Live Filter Test", color = c.text, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold)
                SlimInputBox(value = name, onValueChange = { name = it }, placeholder = "Feed name (e.g. 4K Releases)")
                SlimInputBox(value = url, onValueChange = { url = it }, placeholder = "https://.../rss", mono = true)
                ConnectedButtonBar(
                    items = listOf("Torrent", "Usenet", "Web").mapIndexed { i, label ->
                        ConnectedActionItem(label, active = kindIdx == i, onClick = { kindIdx = i })
                    }
                )
                SlimInputBox(value = includeWords, onValueChange = { includeWords = it }, placeholder = "Include words (comma separated)")
                SlimInputBox(value = excludeWords, onValueChange = { excludeWords = it }, placeholder = "Exclude words (comma separated)")

                Text("Live Filter Preview", color = c.textMuted, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    sampleReleases.forEach { sample ->
                        val lower = sample.lowercase()
                        val matches = (incList.isEmpty() || incList.all { lower.contains(it) }) &&
                            excList.none { lower.contains(it) }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (matches) c.accentGreen.copy(alpha = 0.14f) else c.surfaceHigh)
                                .border(0.75.dp, if (matches) c.accentGreen.copy(alpha = 0.34f) else c.border, RoundedCornerShape(12.dp))
                                .padding(horizontal = 11.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(if (matches) Icons.Rounded.Check else Icons.Rounded.Close, null, tint = if (matches) c.accentGreen else c.textMuted, modifier = Modifier.size(15.dp))
                            Text(sample, color = if (matches) c.accentGreen else c.textMuted, fontSize = 11.5.sp, fontWeight = if (matches) FontWeight.Bold else FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }

                Spacer(Modifier.height(2.dp))
                Button(
                    onClick = {
                        val doRx = incList.takeIf { it.isNotEmpty() }?.joinToString(".*") { Regex.escape(it) }
                        val dontRx = excList.takeIf { it.isNotEmpty() }?.joinToString("|") { Regex.escape(it) }
                        val kind = when (kindIdx) {
                            1 -> ItemKind.USENET
                            2 -> ItemKind.WEBDL
                            else -> ItemKind.TORRENT
                        }
                        vm.addRssFeed(url.trim(), name.trim(), doRx, dontRx, kind)
                        showAddRss = false
                    },
                    enabled = name.isNotBlank() && url.isNotBlank(),
                    modifier = Modifier.fillMaxWidth().height(46.dp),
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(containerColor = c.pillActive, contentColor = c.onPillActive)
                ) { Text("Save Feed", fontSize = 13.5.sp, fontWeight = FontWeight.ExtraBold) }
            }
        }
    }

    // Edit Existing RSS Feed Sheet
    editingFeed?.let { feed ->
        var editName by remember(feed.id) { mutableStateOf(feed.name) }
        var editDoRx by remember(feed.id) { mutableStateOf(feed.doRegex.orEmpty()) }
        var editDontRx by remember(feed.id) { mutableStateOf(feed.dontRegex.orEmpty()) }
        var editInterval by remember(feed.id) { mutableStateOf(feed.scanInterval.coerceAtLeast(10).toString()) }
        var editKindIdx by remember(feed.id) {
            mutableIntStateOf(
                when (feed.kind) {
                    ItemKind.USENET -> 1
                    ItemKind.WEBDL -> 2
                    else -> 0
                }
            )
        }
        ModalBottomSheet(onDismissRequest = { editingFeed = null }, containerColor = c.surface) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp).padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Edit RSS Feed", color = c.text, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold)
                SlimInputBox(value = editName, onValueChange = { editName = it }, placeholder = "Feed name")
                ConnectedButtonBar(
                    items = listOf("Torrent", "Usenet", "Web").mapIndexed { i, label ->
                        ConnectedActionItem(label, active = editKindIdx == i, onClick = { editKindIdx = i })
                    }
                )
                SlimInputBox(value = editDoRx, onValueChange = { editDoRx = it }, placeholder = "Include regex (optional)", mono = true)
                SlimInputBox(value = editDontRx, onValueChange = { editDontRx = it }, placeholder = "Exclude regex (optional)", mono = true)
                SlimInputBox(value = editInterval, onValueChange = { editInterval = it.filter { ch -> ch.isDigit() } }, placeholder = "Scan interval in minutes (e.g. 60)", mono = true)
                Button(
                    onClick = {
                        val kind = when (editKindIdx) {
                            1 -> ItemKind.USENET
                            2 -> ItemKind.WEBDL
                            else -> ItemKind.TORRENT
                        }
                        vm.modifyRssFeed(
                            rssFeedId = feed.id,
                            name = editName.trim().ifBlank { null },
                            doRegex = editDoRx.trim().ifBlank { null },
                            dontRegex = editDontRx.trim().ifBlank { null },
                            scanInterval = editInterval.toIntOrNull()?.coerceIn(10, 1440),
                            kind = kind
                        )
                        editingFeed = null
                    },
                    enabled = editName.isNotBlank(),
                    modifier = Modifier.fillMaxWidth().height(46.dp),
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(containerColor = c.pillActive, contentColor = c.onPillActive)
                ) { Text("Update Feed", fontSize = 13.5.sp, fontWeight = FontWeight.ExtraBold) }
            }
        }
    }

    // Rename Tag Dialog
    renamingTag?.let { tag ->
        var newTagName by remember(tag.id) { mutableStateOf(tag.name) }
        AlertDialog(
            onDismissRequest = { renamingTag = null },
            containerColor = c.surface,
            title = { Text("Rename Tag", color = c.text, fontWeight = FontWeight.Bold) },
            text = {
                SlimInputBox(
                    value = newTagName,
                    onValueChange = { newTagName = it },
                    placeholder = "New tag name"
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val cleaned = newTagName.trim()
                        if (cleaned.isNotEmpty() && cleaned != tag.name) {
                            vm.renameTag(tag.id, cleaned)
                        }
                        renamingTag = null
                    }
                ) { Text("Save", color = c.primary, fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = { renamingTag = null }) { Text("Cancel", color = c.textMuted) }
            }
        )
    }
}

// =============================================================================
// 10. WATCH ADDONS & TRACKING HUB (Merged Addons + Tracking)
// =============================================================================
@Composable
private fun WatchHubSubPage(ui: BoxviUiState, vm: BoxviViewModel, initialTab: Int = 0) {
    val c = LocalBoxviColors.current
    val ctx = LocalContext.current
    var tabIdx by remember(initialTab) { mutableIntStateOf(initialTab) }
    var addonUrlInput by remember { mutableStateOf("") }
    var leakWarning by remember { mutableStateOf<String?>(null) }
    var leakBlocked by remember { mutableStateOf(false) }
    var pendingTrustAddon by remember { mutableStateOf<Pair<String, String>?>(null) }

    val trackers = remember {
        listOf(
            Triple("trakt", "Trakt", "Sync watched movies & TV episodes"),
            Triple("anilist", "AniList", "Sync anime progress automatically"),
            Triple("mal", "MyAnimeList", "Track your anime list on TorBox"),
            Triple("simkl", "Simkl", "Track movies, TV shows & anime")
        )
    }

    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(13.dp)) {
        item {
            MorphingSegmentedBar(
                options = listOf("Addons (${ui.prefs.userWatchAddons.size})", "Tracking"),
                selectedIndex = tabIdx,
                onSelect = { tabIdx = it }
            )
        }

        if (tabIdx == 0) {
            // 1. Your API Key Stays Private
            item {
                BoxviCard(
                    radius = 20.dp,
                    bgColor = c.accentGreen.copy(alpha = 0.14f),
                    borderColor = c.accentGreen.copy(alpha = 0.34f)
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                            Icon(Icons.Rounded.VerifiedUser, null, tint = c.accentGreen, modifier = Modifier.size(18.dp))
                            Text("Your API Key Stays Private", color = c.accentGreen, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold)
                        }
                        Text(
                            text = "Your TorBox API key stays on your device and is never shared with third-party addons.",
                            color = c.text,
                            fontSize = 12.sp,
                            lineHeight = 17.sp
                        )
                    }
                }
            }

            // 2. RED Important Warning
            item {
                BoxviCard(
                    radius = 20.dp,
                    bgColor = c.dangerBg,
                    borderColor = c.danger.copy(alpha = 0.45f)
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                            Icon(Icons.Rounded.GppBad, null, tint = c.danger, modifier = Modifier.size(18.dp))
                            Text("Important Warning", color = c.danger, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold)
                        }
                        Text(
                            text = "Third-party addons are not affiliated with Boxvi and none come pre-installed. Never paste URLs that already contain your API key.",
                            color = c.text,
                            fontSize = 12.sp,
                            lineHeight = 17.sp
                        )
                    }
                }
            }

            // 3. Add Addon or Indexer
            item {
                BoxviCard(radius = 22.dp) {
                    Column(modifier = Modifier.padding(15.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text("Add Addon or Indexer", color = c.text, fontSize = 13.5.sp, fontWeight = FontWeight.ExtraBold)
                            Text(
                                text = "Supports Stremio & Nuvio manifest.json (Catalog, Meta & Stream) and stremio:// links.",
                                color = c.textMuted,
                                fontSize = 11.5.sp,
                                lineHeight = 16.sp
                            )
                        }
                        SlimInputBox(
                            value = addonUrlInput,
                            onValueChange = { addonUrlInput = it; leakWarning = null; leakBlocked = false },
                            placeholder = "https://.../manifest.json or stremio://...",
                            mono = true
                        )
                        if (!leakWarning.isNullOrBlank()) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(c.dangerBg)
                                    .border(1.dp, c.danger.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
                                    .padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = if (leakBlocked) "API Key Detected — Blocked" else "Invalid Addon URL",
                                    color = c.danger,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.ExtraBold
                                )
                                Text(leakWarning!!, color = c.text, fontSize = 12.sp, lineHeight = 16.sp)
                                if (leakBlocked) {
                                    Button(
                                        onClick = {
                                            val cleaned = stripAddonUrlSecrets(addonUrlInput)
                                            addonUrlInput = cleaned
                                            val recheck = vm.inspectWatchAddonUrl(cleaned)
                                            if (recheck.ok) {
                                                leakWarning = null
                                                leakBlocked = false
                                                pendingTrustAddon = recheck.normalizedUrl to (recheck.addonName ?: "Custom Addon")
                                                vm.showToast("API key removed — review clean URL")
                                            } else {
                                                leakWarning = recheck.reason
                                                leakBlocked = recheck.blockedForKeyLeak
                                            }
                                        },
                                        modifier = Modifier.fillMaxWidth().height(38.dp),
                                        shape = CircleShape,
                                        colors = ButtonDefaults.buttonColors(containerColor = c.danger, contentColor = Color.White),
                                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp)
                                    ) { Text("Remove Key & Review", fontSize = 12.sp, fontWeight = FontWeight.ExtraBold) }
                                }
                            }
                        }
                        Button(
                            onClick = {
                                val check = vm.inspectWatchAddonUrl(addonUrlInput)
                                if (!check.ok) {
                                    leakWarning = check.reason
                                    leakBlocked = check.blockedForKeyLeak
                                } else {
                                    leakWarning = null
                                    leakBlocked = false
                                    pendingTrustAddon = check.normalizedUrl to (check.addonName ?: "Custom Addon")
                                }
                            },
                            enabled = addonUrlInput.isNotBlank(),
                            modifier = Modifier.fillMaxWidth().height(44.dp),
                            shape = CircleShape,
                            colors = ButtonDefaults.buttonColors(containerColor = c.pillActive, contentColor = c.onPillActive)
                        ) { Text("Verify & Add Source", fontSize = 13.sp, fontWeight = FontWeight.ExtraBold) }
                    }
                }
            }

            // 4. Cinemeta Catalog
            item {
                BoxviCard(radius = 22.dp) {
                    BoxviSettingsRow(
                        icon = Icons.Rounded.MovieFilter,
                        iconTint = c.accentCyan,
                        title = "Cinemeta Catalog",
                        subtitle = "Built-in English fallback · User Meta/Catalog addons take priority",
                        trailing = { Switch(checked = ui.prefs.cinemetaEnabled, onCheckedChange = { vm.setCinemetaEnabled(it) }) }
                    )
                }
            }

            // 5. Your Added Sources
            item { SectionLabel("Your Added Sources (${ui.prefs.userWatchAddons.size})", accentColor = c.primary) }
            if (ui.prefs.userWatchAddons.isEmpty()) {
                item {
                    BoxviCard(radius = 22.dp) {
                        Text(
                            text = "No third-party addons installed yet.",
                            color = c.textMuted,
                            fontSize = 12.5.sp,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth().padding(18.dp)
                        )
                    }
                }
            } else {
                item {
                    BoxviCard(radius = 22.dp) {
                        Column {
                            ui.prefs.userWatchAddons.forEachIndexed { idx, addon ->
                                if (idx > 0) BoxviHairline()
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Text(addon.name, color = c.text, fontSize = 13.5.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(addon.manifestUrl, color = c.textMuted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        if (addon.supportsCatalog || addon.supportsMeta || addon.supportsStream) {
                                            Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                                if (addon.supportsCatalog) BoxviBadge("Catalog", c.accentCyan)
                                                if (addon.supportsMeta) BoxviBadge("Meta", c.accentPurple)
                                                if (addon.supportsStream) BoxviBadge("Stream", c.accentGreen)
                                            }
                                        }
                                    }
                                    if (idx > 0) {
                                        Box(
                                            modifier = Modifier
                                                .size(32.dp)
                                                .clip(CircleShape)
                                                .background(c.surfaceHigh)
                                                .border(0.75.dp, c.borderStrong, CircleShape)
                                                .boxviPressClickable { vm.moveWatchAddonUp(addon.id) },
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(Icons.Rounded.ArrowUpward, "Move higher priority", tint = c.text, modifier = Modifier.size(16.dp))
                                        }
                                    }
                                    Switch(checked = addon.enabled, onCheckedChange = { vm.toggleWatchAddon(addon.id, it) })
                                    Box(
                                        modifier = Modifier
                                            .size(32.dp)
                                            .clip(CircleShape)
                                            .background(c.dangerBg)
                                            .boxviPressClickable { vm.removeWatchAddon(addon.id) },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(Icons.Rounded.DeleteOutline, "Remove", tint = c.danger, modifier = Modifier.size(16.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        } else {
            item {
                BoxviCard(radius = 22.dp) {
                    Column {
                        trackers.forEachIndexed { idx, (key, label, sub) ->
                            if (idx > 0) BoxviHairline()
                            val st = ui.oauthTrackers.firstOrNull { it.provider.equals(key, ignoreCase = true) }
                            val connected = st?.connected == true
                            val uname = st?.username
                            BoxviSettingsRow(
                                icon = Icons.Rounded.BookmarkAdded,
                                iconTint = if (connected) c.accentGreen else c.accentAmber,
                                title = label,
                                subtitle = if (connected) "Connected${uname?.let { " as $it" } ?: ""}" else sub,
                                trailing = {
                                    TrailingPill(if (connected) "Linked" else "Connect", positive = connected)
                                },
                                onClick = {
                                    if (connected) vm.disconnectTracker(key)
                                    else openCustomTab(ctx, "https://torbox.app/settings?section=integrations")
                                }
                            )
                        }
                    }
                }
            }
        }
        item { Spacer(Modifier.navigationBarsPadding().height(8.dp)) }
    }

    pendingTrustAddon?.let { (normUrl, hostName) ->
        AlertDialog(
            onDismissRequest = { pendingTrustAddon = null },
            containerColor = c.surface,
            title = { Text("Add Third-Party Addon?", color = c.text, fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    text = "You are adding '$hostName' ($normUrl). Boxvi verified your TorBox API key is NOT in this link, and Boxvi will never send your API key to this server. Only continue if you trust this source.",
                    color = c.textMuted,
                    fontSize = 13.sp,
                    lineHeight = 19.sp
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    vm.confirmAndAddWatchAddon(normUrl, hostName)
                    addonUrlInput = ""
                    pendingTrustAddon = null
                }) { Text("I Trust & Add", color = c.primary, fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = { pendingTrustAddon = null }) { Text("Cancel", color = c.textMuted) }
            }
        )
    }
}

// =============================================================================
// 11. TORBOX SERVICE STATUS
// =============================================================================
@Composable
private fun ServiceStatusSubPage(ui: BoxviUiState, vm: BoxviViewModel) {
    val c = LocalBoxviColors.current
    val st = ui.serviceStatus
    val incidents = st?.activeIncidents.orEmpty()
    val allOk = st?.apiOnline != false && incidents.isEmpty()

    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item {
            BoxviCard(
                radius = 22.dp,
                ambientGlow = if (allOk) c.accentGreen else c.accentAmber
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            GlowingStatusDot(
                                color = if (allOk) c.accentGreen else c.accentAmber,
                                size = 10.dp,
                                pulse = true
                            )
                            Column {
                                Text(
                                    text = if (allOk) "All Systems Operational" else (st?.overallLabel ?: "Checking…"),
                                    color = c.text,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.ExtraBold
                                )
                                Text("Torrents · Usenet · Web Downloads · CDN", color = c.textMuted, fontSize = 12.sp)
                            }
                        }
                        BoxviBadge("${st?.apiRttMs ?: 0} ms", c.accentCyan)
                    }

                    if (incidents.isNotEmpty()) {
                        BoxviHairline()
                        incidents.forEach { inc ->
                            Text("• $inc", color = c.accentAmber, fontSize = 12.sp)
                        }
                    }

                    Button(
                        onClick = { vm.refreshAll(bypassCache = true, showSpinner = false) },
                        modifier = Modifier.fillMaxWidth().height(44.dp),
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(containerColor = c.surfaceHigh, contentColor = c.text)
                    ) { Text("Re-check Live Status", fontSize = 13.sp, fontWeight = FontWeight.Bold) }
                }
            }
        }
    }
}

// =============================================================================
// 12. ABOUT BOXVI
// =============================================================================
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AboutBoxviSheet(
    vm: BoxviViewModel,
    onDismiss: () -> Unit
) {
    val c = LocalBoxviColors.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = c.bg,
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(top = 12.dp, bottom = 6.dp)
                    .size(width = 38.dp, height = 4.dp)
                    .clip(CircleShape)
                    .background(c.borderStrong)
            )
        }
    ) {
        AboutBoxviContent(vm = vm, modifier = Modifier.fillMaxWidth())
    }
}

@Composable
private fun AboutSubPage(vm: BoxviViewModel) {
    AboutBoxviContent(vm = vm, modifier = Modifier.fillMaxSize())
}

@Composable
private fun AboutBoxviContent(
    vm: BoxviViewModel,
    modifier: Modifier = Modifier
) {
    val c = LocalBoxviColors.current
    val ctx = LocalContext.current
    val isMono = c.id == "mono-dark" || c.id == "mono-light"

    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            BoxviCard(radius = 26.dp, ambientGlow = c.primary) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    BoxviLogoMark(size = 64.dp)
                    Text("Boxvi", color = c.text, fontSize = 23.sp, fontWeight = FontWeight.ExtraBold)
                    Text(
                        text = "Free, open-source Android client for TorBox cloud downloads & streaming.",
                        color = c.textMuted,
                        fontSize = 13.sp,
                        lineHeight = 19.sp,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 8.dp)
                    )

                    val verLabel = BuildConfig.VERSION_NAME.removeSuffix("-debug")
                    BoxviCopyPill(label = "v$verLabel", copiedLabel = "Version Copied") {
                        copyToClipboard(ctx, "Boxvi Version", "Boxvi v$verLabel (${ctx.packageName})")
                        vm.showCopyToast("Version copied")
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        AboutPillChip("Zero Telemetry", if (isMono) c.text else c.accentGreen)
                        AboutPillChip("GPL-3.0-or-later", c.primary)
                        AboutPillChip("No Ads", if (isMono) c.text else c.accentCyan)
                    }
                }
            }
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionLabel("BOXVI PROJECT", accentColor = c.primary)
                BoxviCard(radius = 22.dp) {
                    Column {
                        AboutExternalRow(
                            icon = Icons.Rounded.Info,
                            iconTint = c.primary,
                            title = "Boxvi on GitHub",
                            subtitle = "github.com/nytharrea/Boxvi",
                            onClick = { openCustomTab(ctx, "https://github.com/nytharrea/Boxvi") }
                        )
                        BoxviHairline()
                        AboutExternalRow(
                            icon = Icons.Rounded.WarningAmber,
                            iconTint = c.primary,
                            title = "Report a Bug or Idea",
                            subtitle = "Open an issue on GitHub",
                            onClick = { openCustomTab(ctx, "https://github.com/nytharrea/Boxvi/issues") }
                        )
                        BoxviHairline()
                        AboutExternalRow(
                            icon = Icons.Rounded.VerifiedUser,
                            iconTint = c.primary,
                            title = "Open-Source License",
                            subtitle = "GNU General Public License v3.0",
                            onClick = { openCustomTab(ctx, "https://github.com/nytharrea/Boxvi/blob/main/LICENSE") }
                        )
                    }
                }
            }
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionLabel("BUILT FOR TORBOX", accentColor = c.primary)
                BoxviCard(radius = 22.dp) {
                    Column {
                        AboutExternalRow(
                            icon = Icons.Rounded.Public,
                            iconTint = c.primary,
                            title = "TorBox Web Dashboard",
                            subtitle = "torbox.app",
                            onClick = { openCustomTab(ctx, "https://torbox.app") }
                        )
                        BoxviHairline()
                        AboutExternalRow(
                            icon = Icons.Rounded.Description,
                            iconTint = c.primary,
                            title = "TorBox Support & Docs",
                            subtitle = "support.torbox.app",
                            onClick = { openCustomTab(ctx, "https://support.torbox.app") }
                        )
                    }
                }
            }
        }

        item {
            Text(
                text = "Unofficial community client — not affiliated with or endorsed by TorBox.",
                color = c.textMuted,
                fontSize = 12.sp,
                lineHeight = 17.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
            )
        }
    }
}

@Composable
private fun AboutPillChip(label: String, accent: Color) {
    val c = LocalBoxviColors.current
    val isMono = c.id == "mono-dark" || c.id == "mono-light"
    Box(
        modifier = Modifier
            .clip(CircleShape)
            .background(if (isMono) c.surfaceHigh else accent.copy(alpha = 0.13f))
            .border(0.85.dp, if (isMono) c.borderStrong else accent.copy(alpha = 0.36f), CircleShape)
            .padding(horizontal = 10.dp, vertical = 5.dp)
    ) {
        Text(
            text = label,
            color = if (isMono) c.text else accent,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1
        )
    }
}

@Composable
private fun AboutExternalRow(
    icon: ImageVector,
    iconTint: Color,
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    val c = LocalBoxviColors.current
    val isMono = c.id == "mono-dark" || c.id == "mono-light"
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .boxviPressClickable(pressedScale = 0.985f, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(RoundedCornerShape(13.dp))
                .background(if (isMono) c.surfaceHigh else iconTint.copy(alpha = 0.15f))
                .border(0.85.dp, if (isMono) c.borderStrong else iconTint.copy(alpha = 0.28f), RoundedCornerShape(13.dp)),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = null, tint = if (isMono) c.text else iconTint, modifier = Modifier.size(18.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, color = c.text, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(subtitle, color = c.textMuted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.width(8.dp))
        Icon(
            imageVector = Icons.Rounded.NorthEast,
            contentDescription = "Open external link",
            tint = c.textMuted,
            modifier = Modifier.size(17.dp)
        )
    }
}

@Composable
private fun KeyValRow(label: String, value: String, valueColor: Color) {
    val c = LocalBoxviColors.current
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = c.textMuted, fontSize = 12.5.sp)
        Text(value, color = valueColor, fontSize = 12.5.sp, fontWeight = FontWeight.ExtraBold)
    }
}

// =============================================================================
// 13. UPDATE CHECK SHEET (GitHub flavor only — redirects to GitHub Releases)
// =============================================================================
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun UpdateCheckBottomSheet(
    vm: BoxviViewModel,
    onDismiss: () -> Unit
) {
    if (!BuildConfig.UPDATE_CHECK_ENABLED) return
    val c = LocalBoxviColors.current
    val ctx = LocalContext.current
    val isMono = c.id == "mono-dark" || c.id == "mono-light"
    val state by vm.updateState.collectAsStateWithLifecycle()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val releasesFallbackUrl = "https://github.com/nytharrea/Boxvi/releases"

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = c.surface,
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(top = 12.dp, bottom = 10.dp)
                    .width(38.dp)
                    .height(4.dp)
                    .clip(CircleShape)
                    .background(c.borderStrong)
            )
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 22.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            val accentCol = when {
                state.isChecking -> if (isMono) c.text else c.accentCyan
                state.errorMessage != null -> c.danger
                state.isUpdateAvailable -> if (isMono) c.text else c.accentCyan
                else -> if (isMono) c.text else c.accentGreen
            }
            val headerIcon = when {
                state.isChecking -> Icons.Rounded.Sync
                state.errorMessage != null -> Icons.Rounded.ErrorOutline
                state.isUpdateAvailable -> Icons.Rounded.SystemUpdate
                else -> Icons.Rounded.CheckCircle
            }
            val headerTitle = when {
                state.isChecking -> "Checking for Updates"
                state.errorMessage != null -> "Check Failed"
                state.isUpdateAvailable -> "Update Available"
                else -> "You're Up to Date"
            }
            val headerSub = when {
                state.isChecking -> "Checking latest GitHub release..."
                state.errorMessage != null -> "Unable to reach GitHub Releases right now"
                state.isUpdateAvailable -> "A newer GitHub release is available"
                else -> "No newer GitHub release is available right now"
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(46.dp)
                        .clip(RoundedCornerShape(15.dp))
                        .background(accentCol.copy(alpha = 0.14f))
                        .border(1.dp, accentCol.copy(alpha = 0.34f), RoundedCornerShape(15.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    if (state.isChecking) {
                        BoxviExpressiveLoader(size = 22.dp)
                    } else {
                        Icon(headerIcon, null, tint = accentCol, modifier = Modifier.size(23.dp))
                    }
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(headerTitle, color = c.text, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
                    Text(headerSub, color = c.textMuted, fontSize = 12.5.sp)
                }
            }

            Surface(
                shape = RoundedCornerShape(20.dp),
                color = accentCol.copy(alpha = 0.08f),
                border = BorderStroke(1.dp, accentCol.copy(alpha = 0.34f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    when {
                        state.isChecking -> {
                            Text("Contacting GitHub Releases...", color = accentCol, fontSize = 14.5.sp, fontWeight = FontWeight.Bold)
                            Text(
                                text = "Boxvi never downloads or installs APKs inside the app. If an update exists, you can open GitHub directly.",
                                color = c.textMuted,
                                fontSize = 12.5.sp,
                                lineHeight = 18.sp
                            )
                        }
                        state.errorMessage != null -> {
                            Text("Could not verify latest release", color = c.danger, fontSize = 14.5.sp, fontWeight = FontWeight.Bold)
                            Text(state.errorMessage ?: "Network error", color = c.textMuted, fontSize = 12.5.sp, lineHeight = 18.sp)
                        }
                        state.isUpdateAvailable -> {
                            Text("Boxvi ${state.tag.ifBlank { "v${state.latestVersion}" }} is ready", color = accentCol, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Surface(shape = CircleShape, color = c.surfaceHighest) {
                                    Text(
                                        text = "v${state.currentVersion} → v${state.latestVersion}",
                                        color = c.text,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        fontFamily = FontFamily.Monospace,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                                    )
                                }
                                if (state.publishedAt.isNotBlank()) {
                                    Text(state.publishedAt, color = c.textMuted, fontSize = 12.sp, fontFamily = FontFamily.Monospace)
                                }
                            }
                            if (state.changelog.isNotBlank()) {
                                Text(
                                    text = state.changelog,
                                    color = c.text,
                                    fontSize = 12.5.sp,
                                    lineHeight = 18.sp,
                                    maxLines = 8,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        else -> {
                            Text("You're on the latest version", color = accentCol, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                            Text("No newer GitHub release is available right now.", color = c.textMuted, fontSize = 13.sp)
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Surface(shape = CircleShape, color = c.surfaceHighest) {
                                    Text(
                                        text = "Installed v${state.currentVersion}",
                                        color = c.text,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        fontFamily = FontFamily.Monospace,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                                    )
                                }
                                if (state.publishedAt.isNotBlank()) {
                                    Text(state.publishedAt, color = c.textMuted, fontSize = 12.sp, fontFamily = FontFamily.Monospace)
                                }
                            }
                        }
                    }
                }
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (state.isUpdateAvailable) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = c.surfaceHigh,
                        border = BorderStroke(0.8.dp, c.borderStrong),
                        modifier = Modifier
                            .weight(0.42f)
                            .height(48.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .boxviPressClickable(pressedScale = 0.96f) { onDismiss() }
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text("Later", color = c.text, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = if (c.isLight) Color(0xFF0B0D12) else Color(0xFFF4F6FA),
                        modifier = Modifier
                            .weight(0.58f)
                            .height(48.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .boxviPressClickable(pressedScale = 0.96f) {
                                val target = state.releaseUrl.ifBlank { releasesFallbackUrl }
                                openCustomTab(ctx, target)
                                onDismiss()
                            }
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = "Open on GitHub ↗",
                                color = if (c.isLight) Color.White else Color(0xFF090C12),
                                fontSize = 14.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }
                    }
                } else {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = c.surfaceHigh,
                        border = BorderStroke(0.8.dp, c.borderStrong),
                        modifier = Modifier
                            .weight(0.42f)
                            .height(48.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .boxviPressClickable(pressedScale = 0.96f) {
                                openCustomTab(ctx, releasesFallbackUrl)
                            }
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text("GitHub ↗", color = c.text, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = if (c.isLight) Color(0xFF0B0D12) else Color(0xFFF4F6FA),
                        modifier = Modifier
                            .weight(0.58f)
                            .height(48.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .boxviPressClickable(enabled = !state.isChecking, pressedScale = 0.96f) {
                                vm.checkForUpdates()
                            }
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = if (state.errorMessage != null) "Try Again" else "Check Again",
                                color = if (c.isLight) Color.White else Color(0xFF090C12),
                                fontSize = 14.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }
                    }
                }
            }
        }
    }
}
