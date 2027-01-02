package dev.boxvi.android.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.boxvi.android.core.DeviceDownloadTask
import dev.boxvi.android.ui.components.*
import dev.boxvi.android.ui.theme.LocalBoxviColors
import dev.boxvi.android.util.*
import dev.boxvi.android.viewmodel.BoxviUiState
import dev.boxvi.android.viewmodel.BoxviViewModel
import dev.boxvi.android.viewmodel.SubRoute
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DownloadsScreen(
    ui: BoxviUiState,
    vm: BoxviViewModel
) {
    val c = LocalBoxviColors.current
    val isMono = c.id == "mono-dark" || c.id == "mono-light"
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val telemetry by vm.telemetry.collectAsStateWithLifecycle()

    var tabIdx by remember { mutableIntStateOf(0) } // 0 = Device, 1 = Cloud
    var cloudFilterIdx by remember { mutableIntStateOf(0) } // 0 = All, 1 = Uploading, 2 = Done, 3 = Failed
    var showSpeedLimitSheet by remember { mutableStateOf(false) }
    var showRulesSheet by remember { mutableStateOf(false) }
    var showDeviceStatsSheet by remember { mutableStateOf(false) }
    var menuTask by remember { mutableStateOf<DeviceDownloadTask?>(null) }

    val activeDev = remember(ui.deviceDownloads) { ui.deviceDownloads.filter { it.status != "completed" } }
    val completedDev = remember(ui.deviceDownloads) { ui.deviceDownloads.filter { it.status == "completed" } }
    val anyActive = remember(activeDev) { activeDev.any { it.status == "downloading" } }
    val activeCount = remember(activeDev) { activeDev.count { it.status == "downloading" } }
    val totalDevSpeed = remember(activeDev) { activeDev.filter { it.status == "downloading" }.sumOf { it.speedBytesSec } }
    val totalRemBytes = remember(activeDev) { activeDev.sumOf { (it.totalBytes - it.downloadedBytes).coerceAtLeast(0L) } }
    val totalDoneBytes = remember(ui.deviceDownloads) { ui.deviceDownloads.sumOf { it.downloadedBytes } }
    val peakDevSpeed = remember(telemetry.devDownHist, totalDevSpeed) {
        maxOf(telemetry.devDownHist.maxOrNull()?.toDouble() ?: 0.0, totalDevSpeed / 1_000_000.0)
    }
    val etaSec = if (totalDevSpeed > 0L) totalRemBytes / totalDevSpeed else 0L
    val lowSpaceWarning = totalRemBytes > 0L && ui.freeStorageBytes > 0L && totalRemBytes > ui.freeStorageBytes

    val filteredCloud = remember(ui.cloudJobs, cloudFilterIdx) {
        when (cloudFilterIdx) {
            1 -> ui.cloudJobs.filter { it.status == "uploading" || it.status == "preparing" || it.status == "pending" }
            2 -> ui.cloudJobs.filter { it.status == "completed" }
            3 -> ui.cloudJobs.filter { it.status == "failed" }
            else -> ui.cloudJobs
        }
    }

    Column(modifier = Modifier.fillMaxSize().background(c.bg)) {
        // Pinned Downloads Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text(
                    text = "Downloads",
                    color = c.text,
                    fontSize = 21.sp,
                    fontWeight = FontWeight.ExtraBold
                )
                Text(
                    text = "${formatBytes(ui.freeStorageBytes)} free on device",
                    color = if (lowSpaceWarning) c.danger else c.textMuted,
                    fontSize = 12.sp
                )
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(c.primaryContainer)
                        .boxviPressClickable {
                            if (anyActive) vm.pauseAllDeviceDownloads() else vm.resumeAllDeviceDownloads()
                        }
                        .padding(horizontal = 14.dp, vertical = 8.dp)
                ) {
                    Text(
                        text = if (anyActive) "Pause all" else "Resume all",
                        color = c.onPrimaryContainer,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(c.surfaceHigh)
                        .boxviPressClickable { vm.openSubRoute(SubRoute.SettingsPage("downloads")) },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Rounded.Tune, "Download settings", tint = c.text, modifier = Modifier.size(18.dp))
                }
            }
        }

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
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(top = 6.dp, bottom = 112.dp, start = 16.dp, end = 16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {

            // Connected Segmented Tabs: Device (N) · Cloud (N)
            item(key = "dl-tabs") {
                MorphingSegmentedBar(
                    options = listOf(
                        "Device (${ui.deviceDownloads.size})",
                        "Cloud (${ui.cloudJobs.size})"
                    ),
                    selectedIndex = tabIdx,
                    onSelect = { tabIdx = it }
                )
            }

            if (tabIdx == 0) {
                // One-time Native Android Battery Permission Banner (exact demo lines 2650-2659)
                if (!ui.batteryOptimizedIgnored && !ui.prefs.batteryBannerDismissed) {
                    item(key = "battery-banner") {
                        BoxviCard(
                            borderColor = c.accentAmber.copy(alpha = 0.36f),
                            ambientGlow = c.accentAmber,
                            radius = 20.dp
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(Icons.Rounded.BatteryChargingFull, null, tint = c.accentAmber, modifier = Modifier.size(20.dp))
                                Text(
                                    text = "Allow background battery for uninterrupted large downloads.",
                                    color = c.text,
                                    fontSize = 12.sp,
                                    lineHeight = 16.sp,
                                    modifier = Modifier.weight(1f)
                                )
                                Box(
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(c.pillActive)
                                        .boxviPressClickable {
                                            openBatteryOptimizationDialog(ctx)
                                            vm.dismissBatteryBanner()
                                        }
                                        .padding(horizontal = 14.dp, vertical = 7.dp)
                                ) {
                                    Text("Allow", color = c.onPillActive, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold)
                                }
                            }
                        }
                    }
                }

                // Warning-Only Low Storage Banner (Boxvi NEVER deletes or moves user device files!)
                if (lowSpaceWarning) {
                    item(key = "low-space-warn") {
                        BoxviCard(
                            borderColor = c.danger.copy(alpha = 0.40f),
                            bgColor = c.dangerBg,
                            radius = 20.dp
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                verticalAlignment = Alignment.Top,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(Icons.Rounded.WarningAmber, null, tint = c.danger, modifier = Modifier.size(19.dp))
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text("Low Device Storage Warning", color = c.danger, fontSize = 12.5.sp, fontWeight = FontWeight.ExtraBold)
                                    Text(
                                        text = "Queued files need ${formatBytes(totalRemBytes)}, while ${formatBytes(ui.freeStorageBytes)} is free. Free up space in Android Files or pause queued items.",
                                        color = c.text,
                                        fontSize = 12.sp,
                                        lineHeight = 17.sp
                                    )
                                }
                            }
                        }
                    }
                }

                // VIBRANT HERO LIVE DEVICE DOWNLOAD SPEED CARD + 3-SEGMENT M3E CONTROL STRIP (exact demo lines 2671-2726)
                item(key = "dev-hero") {
                    RadialHeroCard(
                        borderColor = c.accentCyan.copy(alpha = 0.36f),
                        onClick = { showDeviceStatsSheet = true }
                    ) {
                        Column(
                            modifier = Modifier.padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            // Top row: Download Speed + luminous GlowingStatusDot
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Download Speed",
                                    color = c.text,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.ExtraBold
                                )
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    GlowingStatusDot(
                                        color = if (anyActive) c.accentGreen else c.textMuted,
                                        size = 7.dp,
                                        pulse = anyActive
                                    )
                                    Text(
                                        text = if (anyActive) "Downloading" else if (activeDev.isNotEmpty()) "Paused" else "Idle",
                                        color = if (anyActive) c.accentGreen else c.textMuted,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }

                            // Side-by-side Speed left + CompactSpeedGraph right
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.Bottom,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Text(
                                            text = "↓",
                                            color = c.accentCyan,
                                            fontSize = 18.sp,
                                            fontWeight = FontWeight.Black,
                                            modifier = Modifier.padding(bottom = 3.dp)
                                        )
                                        Text(
                                            text = formatDecimal(totalDevSpeed / 1_000_000.0, 1),
                                            color = c.text,
                                            fontSize = 28.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            lineHeight = 28.sp
                                        )
                                        Text(
                                            text = "MB/s",
                                            color = c.textMuted,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            modifier = Modifier.padding(bottom = 4.dp)
                                        )
                                    }
                                    Text(
                                        text = when {
                                            anyActive -> "${formatEta(etaSec)} · $activeCount active"
                                            activeDev.isNotEmpty() -> "${activeDev.size} waiting in queue"
                                            else -> "All downloads finished"
                                        },
                                        color = c.textMuted,
                                        fontSize = 12.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                CompactSpeedGraph(
                                    downHistory = telemetry.devDownHist,
                                    downColor = c.accentCyan
                                )
                            }

                            // 3-Segment M3E Connected Button Group (exact demo lines 2700-2710!)
                            val speedLabel = if (ui.prefs.speedLimitMbps <= 0) "Unlimited" else "${ui.prefs.speedLimitMbps} MB/s"
                            val cdnLabel = ui.lastSpeedtestMbps?.let { "${formatDecimal(it, 0)} MB/s" }
                                ?: ui.prefs.preferredCdn
                            val netLabel = if (ui.prefs.wifiOnly) "Wi-Fi" else "Any Net"
                            ConnectedButtonBar(
                                items = listOf(
                                    ConnectedActionItem(
                                        label = speedLabel,
                                        icon = Icons.Rounded.Bolt,
                                        iconTint = if (isMono) c.text else c.accentAmber,
                                        onClick = { showSpeedLimitSheet = true }
                                    ),
                                    ConnectedActionItem(
                                        label = cdnLabel,
                                        icon = Icons.Rounded.Dns,
                                        iconTint = if (isMono) c.text else c.accentGreen,
                                        onClick = { vm.runSpeedTest() }
                                    ),
                                    ConnectedActionItem(
                                        label = netLabel,
                                        icon = Icons.Rounded.Wifi,
                                        iconTint = if (isMono) c.text else c.accentCyan,
                                        onClick = { showRulesSheet = true }
                                    )
                                )
                            )

                            // Bottom hairline stats: Remaining (#C084FC) + Downloaded (#34D399) + circular cyan chevron -> DeviceStatsSheet!
                            BoxviHairline()
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .boxviPressClickable(pressedScale = 0.985f) { showDeviceStatsSheet = true },
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Text("Remaining", color = c.textMuted, fontSize = 11.5.sp)
                                        Text(formatBytes(totalRemBytes), color = c.accentPurple, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold)
                                    }
                                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Text("Downloaded", color = c.textMuted, fontSize = 11.5.sp)
                                        Text(formatBytes(totalDoneBytes), color = c.accentGreen, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold)
                                    }
                                }
                                Box(
                                    modifier = Modifier
                                        .size(38.dp)
                                        .clip(CircleShape)
                                        .background(if (isMono) c.surfaceHigh else c.accentCyan.copy(alpha = 0.16f))
                                        .border(0.75.dp, if (isMono) c.borderStrong else c.accentCyan.copy(alpha = 0.30f), CircleShape),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                        contentDescription = "Device download statistics",
                                        tint = if (isMono) c.text else c.accentCyan,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                // Active & Queued Device Downloads
                if (activeDev.isNotEmpty()) {
                    item(key = "active-hdr") {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            SectionLabel("Active & Queued", accentColor = c.accentCyan)
                            Text("Max ${ui.prefs.maxConcurrent} at once", color = c.textMuted, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                    items(activeDev, key = { it.id }) { task ->
                        DeviceDownloadCard(
                            task = task,
                            onOpenDetails = { vm.openSubRoute(SubRoute.DeviceDownloadDetail(task.id)) },
                            onPauseResume = {
                                if (task.status == "downloading") vm.pauseDeviceDownload(task.id)
                                else vm.resumeDeviceDownload(task.id)
                            },
                            onOpenMenu = { menuTask = task }
                        )
                    }
                }

                // Completed Device Downloads (Play · Verify · Share connected bar + list-only X)
                if (completedDev.isNotEmpty()) {
                    item(key = "done-hdr") {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            SectionLabel("Completed", accentColor = c.accentGreen)
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text("${completedDev.size} saved", color = c.textMuted, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                                Text(
                                    text = "Clear list",
                                    color = c.primary,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.boxviPressClickable { vm.clearCompletedDownloadsFromList() }
                                )
                            }
                        }
                    }
                    items(completedDev, key = { it.id }) { task ->
                        BoxviCard(
                            radius = 20.dp,
                            ambientGlow = c.accentGreen,
                            onClick = { vm.openSubRoute(SubRoute.DeviceDownloadDetail(task.id)) }
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                        Text(
                                            text = smartWrapName(task.fileName),
                                            color = c.text,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                                        ) {
                                            Icon(Icons.Rounded.Folder, null, tint = c.textMuted, modifier = Modifier.size(13.dp))
                                            Text(
                                                text = "Downloads/Boxvi · ${formatBytes(task.totalBytes)}",
                                                color = c.textMuted,
                                                fontSize = 11.5.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                    Box(
                                        modifier = Modifier
                                            .size(30.dp)
                                            .clip(CircleShape)
                                            .background(c.surfaceHigh)
                                            .boxviPressClickable { vm.removeDeviceDownloadFromList(task.id) },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(Icons.Rounded.Close, "Clear from list", tint = c.textMuted, modifier = Modifier.size(15.dp))
                                    }
                                }

                                val actions = buildList {
                                    if (task.isVideo) {
                                        add(
                                            ConnectedActionItem(
                                                label = "Play",
                                                icon = Icons.Rounded.PlayArrow,
                                                iconTint = c.accentCyan,
                                                onClick = { launchExternalVideoPlayer(ctx, task.destPath, task.fileName) }
                                            )
                                        )
                                    }
                                    add(
                                        ConnectedActionItem(
                                            label = "Verify",
                                            icon = Icons.Rounded.VerifiedUser,
                                            iconTint = c.accentGreen,
                                            onClick = { vm.verifyDownloadedFileMd5(task) }
                                        )
                                    )
                                    add(
                                        ConnectedActionItem(
                                            label = "Share",
                                            icon = Icons.Rounded.Share,
                                            onClick = { shareLocalFile(ctx, task.destPath) }
                                        )
                                    )
                                }
                                ConnectedButtonBar(items = actions)
                            }
                        }
                    }
                }

                if (ui.deviceDownloads.isEmpty()) {
                    item(key = "dev-empty") {
                        BoxviCard(radius = 22.dp) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 24.dp, vertical = 28.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(Icons.Rounded.DownloadDone, null, tint = c.textMuted, modifier = Modifier.size(30.dp))
                                Text("No device downloads yet", color = c.text, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                                Text(
                                    text = "Tap Download on any file from Home to save it directly to your phone.",
                                    color = c.textMuted,
                                    fontSize = 12.sp
                                )
                            }
                        }
                    }
                }
            } else {
                // TAB 1: CLOUD TRANSFERS (Connected filter pills + LED cards)
                item(key = "cloud-filters") {
                    ConnectedButtonBar(
                        items = listOf("All", "Uploading", "Done", "Failed").mapIndexed { idx, label ->
                            ConnectedActionItem(
                                label = label,
                                active = cloudFilterIdx == idx,
                                onClick = { cloudFilterIdx = idx }
                            )
                        }
                    )
                }

                if (filteredCloud.isEmpty()) {
                    item(key = "cloud-empty") {
                        BoxviCard(radius = 22.dp) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 24.dp, vertical = 28.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(Icons.Rounded.CloudDone, null, tint = c.textMuted, modifier = Modifier.size(30.dp))
                                Text("No cloud transfers", color = c.text, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                                Text(
                                    text = "Send files from Details → Cloud to Google Drive, OneDrive, Gofile, Pixeldrain, or 1Fichier.",
                                    color = c.textMuted,
                                    fontSize = 12.sp
                                )
                            }
                        }
                    }
                } else {
                    items(filteredCloud, key = { it.id }) { job ->
                        val isDone = job.status.equals("completed", ignoreCase = true) || job.progress >= 0.999
                        val isFailed = job.status.equals("failed", ignoreCase = true)
                        val pctInt = (job.progress * 100.0).toInt().coerceIn(0, 100)
                        val resUrl = job.resultUrl
                        val errDetail = job.detail
                        BoxviCard(
                            radius = 22.dp,
                            borderColor = if (isDone) c.accentGreen.copy(alpha = 0.30f) else if (isFailed) c.danger.copy(alpha = 0.34f) else c.border,
                            ambientGlow = if (isDone) c.accentGreen else if (isFailed) c.danger else c.accentCyan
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
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        GlowingStatusDot(
                                            color = if (isDone) c.accentGreen else if (isFailed) c.danger else c.accentCyan,
                                            size = 6.dp,
                                            pulse = !isDone && !isFailed
                                        )
                                        Text(
                                            text = job.provider,
                                            color = if (isDone) c.accentGreen else if (isFailed) c.danger else c.accentCyan,
                                            fontSize = 12.5.sp,
                                            fontWeight = FontWeight.ExtraBold
                                        )
                                    }
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Text(
                                            text = if (isDone) "Done" else if (isFailed) "Failed" else "$pctInt%",
                                            color = if (isDone) c.accentGreen else if (isFailed) c.danger else ledProgressColor(job.progress.toFloat(), false),
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.ExtraBold
                                        )
                                        Box(
                                            modifier = Modifier
                                                .clip(CircleShape)
                                                .background(c.dangerBg)
                                                .boxviPressClickable { vm.cancelCloudJob(job.id) }
                                                .padding(horizontal = 10.dp, vertical = 4.dp)
                                        ) {
                                            Text(
                                                text = if (isDone) "Clear" else "Cancel",
                                                color = c.danger,
                                                fontSize = 11.5.sp,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                    }
                                }
                                Text(
                                    text = smartWrapName(job.fileName),
                                    color = c.text,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (!isDone && !isFailed) {
                                    LedProgressBar(progress = job.progress.toFloat())
                                }
                                if (isFailed && !errDetail.isNullOrBlank()) {
                                    Text(errDetail, color = c.danger, fontSize = 12.sp)
                                }
                                if (!resUrl.isNullOrBlank()) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                                        Text(
                                            text = "Copy link",
                                            color = c.accentGreen,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.boxviPressClickable {
                                                copyToClipboard(ctx, "Cloud Link", resUrl)
                                                vm.showCopyToast("Share link copied")
                                            }
                                        )
                                        Text(
                                            text = "Share",
                                            color = c.accentCyan,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.boxviPressClickable { shareText(ctx, resUrl, "Share Cloud Link") }
                                        )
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

    // Device Downloads Stats Sheet (exact match of demo openDeviceStatsSheet lines 4236-4266!)
    if (showDeviceStatsSheet) {
        ModalBottomSheet(onDismissRequest = { showDeviceStatsSheet = false }, containerColor = c.surface) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp)
                    .padding(bottom = 30.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("Device Downloads", color = c.text, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StatsKpiTile(
                        label = "Current Speed",
                        value = "${formatDecimal(totalDevSpeed / 1_000_000.0, 1)} MB/s",
                        accent = c.accentCyan,
                        modifier = Modifier.weight(1f)
                    )
                    StatsKpiTile(
                        label = "Peak Speed",
                        value = "${formatDecimal(peakDevSpeed, 1)} MB/s",
                        accent = c.accentPink,
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StatsKpiTile(
                        label = "Remaining",
                        value = formatBytes(totalRemBytes),
                        accent = c.accentPurple,
                        modifier = Modifier.weight(1f)
                    )
                    StatsKpiTile(
                        label = "Free Storage",
                        value = formatBytes(ui.freeStorageBytes),
                        accent = c.accentGreen,
                        modifier = Modifier.weight(1f)
                    )
                }
                BoxviCard(radius = 20.dp) {
                    Column {
                        BoxviSettingsRow(
                            icon = Icons.Rounded.Folder,
                            iconTint = c.accentCyan,
                            title = "Save Folder",
                            trailing = { Text("Downloads/Boxvi", color = c.textMuted, fontSize = 12.sp) }
                        )
                        BoxviHairline()
                        BoxviSettingsRow(
                            icon = Icons.Rounded.Schedule,
                            iconTint = c.accentPurple,
                            title = "Estimated Time",
                            trailing = {
                                Text(
                                    text = if (etaSec > 0L) formatEta(etaSec) else "—",
                                    color = c.textMuted,
                                    fontSize = 12.sp
                                )
                            }
                        )
                        BoxviHairline()
                        BoxviSettingsRow(
                            icon = Icons.Rounded.Tune,
                            iconTint = c.primary,
                            title = "Download Settings",
                            subtitle = "Speed limit, concurrent slots & rules",
                            onClick = {
                                showDeviceStatsSheet = false
                                vm.openSubRoute(SubRoute.SettingsPage("downloads"))
                            }
                        )
                    }
                }
            }
        }
    }

    // Per-Download Overflow Menu Sheet (exact match of demo openDlMenu lines 4211-4235!)
    menuTask?.let { task ->
        ModalBottomSheet(onDismissRequest = { menuTask = null }, containerColor = c.surface) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp)
                    .padding(bottom = 30.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("Download Options", color = c.text, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold)
                BoxviCard(radius = 18.dp, bgColor = c.surfaceHigh) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(smartWrapName(task.fileName), color = c.text, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(Icons.Rounded.Folder, null, tint = c.textMuted, modifier = Modifier.size(13.dp))
                            Text(
                                text = "Downloads/Boxvi · ${formatBytes(task.downloadedBytes)} / ${formatBytes(task.totalBytes)}",
                                color = c.textMuted,
                                fontSize = 11.5.sp
                            )
                        }
                    }
                }
                BoxviCard(radius = 20.dp) {
                    Column {
                        BoxviSettingsRow(
                            icon = Icons.Rounded.Info,
                            iconTint = c.accentCyan,
                            title = "Open Details",
                            onClick = {
                                menuTask = null
                                vm.openSubRoute(SubRoute.DeviceDownloadDetail(task.id))
                            }
                        )
                        if (task.isVideo && task.downloadedBytes > 0L) {
                            BoxviHairline()
                            BoxviSettingsRow(
                                icon = Icons.Rounded.PlayArrow,
                                iconTint = c.primary,
                                title = "Watch While Downloading",
                                subtitle = "Open partial video in Android player",
                                onClick = {
                                    menuTask = null
                                    launchExternalVideoPlayer(ctx, task.destPath, task.fileName)
                                }
                            )
                        }
                        BoxviHairline()
                        BoxviSettingsRow(
                            icon = Icons.Rounded.Folder,
                            iconTint = c.textMuted,
                            title = "Save Folder",
                            subtitle = task.destPath
                        )
                        BoxviHairline()
                        BoxviSettingsRow(
                            icon = Icons.Rounded.DeleteOutline,
                            iconTint = c.danger,
                            title = "Cancel & Remove",
                            subtitle = "Removes from download queue",
                            danger = true,
                            onClick = {
                                menuTask = null
                                vm.removeDeviceDownloadFromList(task.id)
                            }
                        )
                    }
                }
            }
        }
    }

    if (showSpeedLimitSheet) {
        ModalBottomSheet(onDismissRequest = { showSpeedLimitSheet = false }, containerColor = c.surface) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp).padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Download Speed Limit", color = c.text, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                listOf(0 to "Unlimited", 5 to "5 MB/s", 10 to "10 MB/s", 25 to "25 MB/s", 50 to "50 MB/s").forEach { (limit, label) ->
                    BoxviCard(
                        radius = 18.dp,
                        borderColor = if (ui.prefs.speedLimitMbps == limit) c.primary else c.border,
                        onClick = { vm.setSpeedLimit(limit); showSpeedLimitSheet = false }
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

    if (showRulesSheet) {
        ModalBottomSheet(onDismissRequest = { showRulesSheet = false }, containerColor = c.surface) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp).padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Download Rules", color = c.text, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                BoxviCard(radius = 20.dp) {
                    Column {
                        BoxviSettingsRow(
                            icon = Icons.Rounded.Wifi,
                            iconTint = c.accentCyan,
                            title = "Wi-Fi Only",
                            subtitle = "Pause downloads on mobile data",
                            trailing = { Switch(checked = ui.prefs.wifiOnly, onCheckedChange = { vm.setWifiOnly(it) }) }
                        )
                        BoxviHairline()
                        BoxviSettingsRow(
                            icon = Icons.Rounded.BatteryChargingFull,
                            iconTint = c.accentGreen,
                            title = "Only While Charging",
                            subtitle = "Save battery on large files",
                            trailing = { Switch(checked = ui.prefs.chargingOnly, onCheckedChange = { vm.setChargingOnly(it) }) }
                        )
                        BoxviHairline()
                        BoxviSettingsRow(
                            icon = Icons.Rounded.Bedtime,
                            iconTint = c.accentPurple,
                            title = "Night Schedule",
                            subtitle = "Run queued transfers 01:00–07:00",
                            trailing = { Switch(checked = ui.prefs.nightSchedule, onCheckedChange = { vm.setNightSchedule(it) }) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StatsKpiTile(
    label: String,
    value: String,
    accent: androidx.compose.ui.graphics.Color,
    modifier: Modifier = Modifier
) {
    val c = LocalBoxviColors.current
    val isMono = c.id == "mono-dark" || c.id == "mono-light"
    val shape = RoundedCornerShape(18.dp)
    Column(
        modifier = modifier
            .clip(shape)
            .background(if (isMono) c.surfaceHigh else accent.copy(alpha = 0.12f))
            .border(0.85.dp, if (isMono) c.borderStrong else accent.copy(alpha = 0.30f), shape)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Text(label, color = c.textMuted, fontSize = 11.5.sp)
        Text(
            text = value,
            color = if (isMono) c.text else accent,
            fontSize = 16.sp,
            fontWeight = FontWeight.ExtraBold,
            maxLines = 1
        )
    }
}

@Composable
private fun DeviceDownloadCard(
    task: DeviceDownloadTask,
    onOpenDetails: () -> Unit,
    onPauseResume: () -> Unit,
    onOpenMenu: () -> Unit
) {
    val c = LocalBoxviColors.current
    val progress = if (task.totalBytes > 0L) (task.downloadedBytes.toFloat() / task.totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
    val pct = (progress * 100f).toInt()
    val isLive = task.status == "downloading"
    val col = ledProgressColor(progress, !isLive)

    BoxviCard(
        radius = 22.dp,
        borderColor = if (isLive) c.accentCyan.copy(alpha = 0.36f) else c.border,
        ambientGlow = if (isLive) c.accentCyan else null,
        onClick = onOpenDetails
    ) {
        Column(modifier = Modifier.padding(15.dp), verticalArrangement = Arrangement.spacedBy(11.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                SourceSquircleIcon(task.kind, size = 42.dp)
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = smartWrapName(task.fileName),
                        color = c.text,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${formatBytes(task.downloadedBytes)} / ${formatBytes(task.totalBytes)}",
                        color = c.textMuted,
                        fontSize = 11.5.sp
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(c.surfaceHigh)
                            .boxviPressClickable(onClick = onPauseResume),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (isLive) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = if (isLive) "Pause" else "Resume",
                            tint = c.text,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .boxviPressClickable(onClick = onOpenMenu),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Rounded.MoreVert, "Download options", tint = c.textMuted, modifier = Modifier.size(18.dp))
                    }
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    val errText = task.errorMessage
                    Text(
                        text = when (task.status) {
                            "downloading" -> "${formatSpeed(task.speedBytesSec)} · ${formatEta(task.etaSeconds)}"
                            "failed" -> errText ?: "Interrupted"
                            else -> "Paused"
                        },
                        color = if (task.status == "failed") c.danger else c.textMuted,
                        fontSize = 11.5.sp
                    )
                    Text("$pct%", color = if (isLive) col else c.textMuted, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold)
                }
                LedProgressBar(progress = progress, isPaused = !isLive)
            }
        }
    }
}

@Composable
fun DeviceDownloadDetailScreen(
    taskId: String,
    ui: BoxviUiState,
    vm: BoxviViewModel
) {
    val c = LocalBoxviColors.current
    val ctx = LocalContext.current
    val task = remember(ui.deviceDownloads, taskId) { ui.deviceDownloads.firstOrNull { it.id == taskId } }

    Column(Modifier.fillMaxSize().background(c.bg).statusBarsPadding()) {
        if (task == null) {
            BoxviSubTopBar("Download Details", onBack = { vm.popSubRoute() })
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("Download entry no longer in list.", color = c.textMuted, fontSize = 13.sp)
            }
            return
        }

        val isLive = task.status == "downloading"
        val isDone = task.status == "completed"
        val progress = if (task.totalBytes > 0L) (task.downloadedBytes.toFloat() / task.totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
        val pct = (progress * 100f).toInt()
        val ledCol = ledProgressColor(progress, !isLive && !isDone)

        BoxviSubTopBar(
            title = "Download Details",
            subtitle = "Downloads/Boxvi",
            onBack = { vm.popSubRoute() },
            actions = {
                if (!isDone) {
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(if (isLive) c.surfaceHigh else c.accentCyan.copy(alpha = 0.20f))
                            .boxviPressClickable {
                                if (isLive) vm.pauseDeviceDownload(task.id) else vm.resumeDeviceDownload(task.id)
                            }
                            .padding(horizontal = 14.dp, vertical = 7.dp)
                    ) {
                        Text(
                            text = if (isLive) "Pause" else "Resume",
                            color = if (isLive) c.text else c.accentCyan,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        )

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 36.dp, top = 4.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Exact RadialHeroCard matching renderDeviceDetails() in demo lines 2567-2588
            item {
                RadialHeroCard(borderColor = if (isLive) c.accentCyan.copy(alpha = 0.36f) else c.borderStrong) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                GlowingStatusDot(
                                    color = if (isDone) c.accentGreen else if (isLive) ledCol else c.textMuted,
                                    size = 7.dp,
                                    pulse = isLive
                                )
                                Text(
                                    text = when {
                                        isDone -> "Saved on device"
                                        isLive -> "Downloading to device"
                                        else -> "Paused"
                                    },
                                    color = if (isDone) c.accentGreen else if (isLive) ledCol else c.textMuted,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Text(
                                text = "$pct%",
                                color = if (isDone) c.accentGreen else if (isLive) ledCol else c.textMuted,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }

                        Text(
                            text = smartWrapName(task.fileName),
                            color = c.text,
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            lineHeight = 20.sp,
                            modifier = Modifier.boxviPressClickable(pressedScale = 0.99f) {
                                copyToClipboard(ctx, "Filename", task.fileName)
                                vm.showCopyToast("Filename copied")
                            }
                        )

                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            LedProgressBar(progress = progress, isPaused = !isLive && !isDone)
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("${formatBytes(task.downloadedBytes)} / ${formatBytes(task.totalBytes)}", color = c.textMuted, fontSize = 12.sp)
                                Text(
                                    text = if (isDone) "Done" else if (isLive) formatEta(task.etaSeconds) else "Paused",
                                    color = if (isDone) c.accentGreen else if (isLive) c.accentPurple else c.textMuted,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }

            // 2 Tinted KPI Tiles (Speed + Remaining)
            item {
                val rem = (task.totalBytes - task.downloadedBytes).coerceAtLeast(0L)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StatsKpiTile(
                        label = "Speed",
                        value = if (isLive) formatSpeed(task.speedBytesSec) else "0.0 MB/s",
                        accent = c.accentCyan,
                        modifier = Modifier.weight(1f)
                    )
                    StatsKpiTile(
                        label = "Remaining",
                        value = formatBytes(rem),
                        accent = c.accentPurple,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            // Grouped Actions Card
            item {
                BoxviCard(radius = 22.dp) {
                    Column {
                        if (task.isVideo && (isDone || task.downloadedBytes > 0L)) {
                            BoxviSettingsRow(
                                icon = Icons.Rounded.PlayArrow,
                                iconTint = c.accentCyan,
                                title = if (isDone) "Play Video" else "Watch While Downloading",
                                subtitle = "Open in Android video player"
                            ) { launchExternalVideoPlayer(ctx, task.destPath, task.fileName) }
                            BoxviHairline()
                        }
                        if (isDone) {
                            BoxviSettingsRow(
                                icon = Icons.Rounded.VerifiedUser,
                                iconTint = c.accentGreen,
                                title = "Verify MD5 Checksum",
                                subtitle = "Confirm local file integrity"
                            ) { vm.verifyDownloadedFileMd5(task) }
                            BoxviHairline()
                            BoxviSettingsRow(
                                icon = Icons.Rounded.Share,
                                iconTint = c.primary,
                                title = "Share File",
                                subtitle = "Send via Android share sheet"
                            ) { shareLocalFile(ctx, task.destPath) }
                            BoxviHairline()
                        }
                        BoxviSettingsRow(
                            icon = Icons.Rounded.Folder,
                            iconTint = c.textMuted,
                            title = "Save Location",
                            subtitle = task.destPath
                        )
                        BoxviHairline()
                        BoxviSettingsRow(
                            icon = Icons.Rounded.DeleteOutline,
                            iconTint = c.danger,
                            title = if (isDone) "Remove from List" else "Cancel & Remove",
                            subtitle = "Keeps files already saved on device",
                            danger = true
                        ) {
                            vm.removeDeviceDownloadFromList(task.id)
                            vm.popSubRoute()
                        }
                    }
                }
            }
        }
    }
}
