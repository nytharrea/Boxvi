package dev.boxvi.android.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Label
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.boxvi.android.core.*
import dev.boxvi.android.ui.components.*
import dev.boxvi.android.ui.theme.LocalBoxviColors
import dev.boxvi.android.util.*
import dev.boxvi.android.viewmodel.BoxviUiState
import dev.boxvi.android.viewmodel.BoxviViewModel
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun DetailsScreen(
    kind: ItemKind,
    itemId: Long,
    ui: BoxviUiState,
    vm: BoxviViewModel
) {
    val c = LocalBoxviColors.current
    val isMono = c.id == "mono-dark" || c.id == "mono-light"
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()

    val item = remember(ui.library, kind, itemId) {
        ui.library.firstOrNull { it.kind == kind && it.id == itemId }
    }

    if (item == null) {
        Column(Modifier.fillMaxSize().background(c.bg).statusBarsPadding()) {
            BoxviSubTopBar("Details", onBack = { vm.popSubRoute() })
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = c.primary)
            }
        }
        return
    }

    var detailTab by remember { mutableIntStateOf(0) } // 0 = Files, 1 = Info, 2 = Cloud
    var selectedFileIds by remember { mutableStateOf<Set<Long>>(emptySet()) }
    var showAltHashes by remember { mutableStateOf(false) }

    var showItemMenu by remember { mutableStateOf(false) }
    var showRenameDialog by remember { mutableStateOf(false) }
    var showTagDialog by remember { mutableStateOf(false) }
    var showReportDialog by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var fileSheetTarget by remember { mutableStateOf<LibraryFile?>(null) }
    var hlsTargetFile by remember { mutableStateOf<LibraryFile?>(null) }
    var subtitlesTargetFile by remember { mutableStateOf<LibraryFile?>(null) }
    var infectedConfirmFile by remember { mutableStateOf<LibraryFile?>(null) }
    var cloudSendFileId by remember { mutableStateOf<Long?>(null) }
    var showCloudPicker by remember { mutableStateOf(false) }

    val selectedFiles = remember(item.files, selectedFileIds) {
        item.files.filter { selectedFileIds.contains(it.id) }
    }
    val selectedTotalBytes = remember(selectedFiles) { selectedFiles.sumOf { it.sizeBytes } }
    val itemCloudJobs = remember(ui.cloudJobs, item.hash) {
        ui.cloudJobs.filter { it.hash.equals(item.hash, ignoreCase = true) }
    }
    val primaryVideo = remember(item.files) {
        item.files.filter { it.isVideo && !it.infected }.maxByOrNull { it.sizeBytes }
    }
    val infectedCount = remember(item.files) { item.files.count { it.infected } }
    val pct = (item.progress * 100.0).toInt().coerceIn(0, 100)
    val safeSize = item.sizeBytes.coerceAtLeast(0L)
    val isSeeding = !item.isActive && item.kind == ItemKind.TORRENT && item.uploadSpeed > 0L
    val stateBadge = resolveDownloadStateBadge(item.downloadState, item.isActive, isSeeding, item.cached)
    val isPaused = item.isActive && stateBadge.tone == DownloadStateTone.PAUSED
    val isDl = item.isActive && !isPaused
    val ledCol = when (stateBadge.tone) {
        DownloadStateTone.WARN -> c.accentAmber
        DownloadStateTone.DANGER -> c.danger
        else -> ledProgressColor(item.progress.toFloat(), isPaused)
    }
    val kindLabel = when (item.kind) {
        ItemKind.TORRENT -> "Torrent"
        ItemKind.USENET -> "Usenet"
        ItemKind.WEBDL -> "Web"
    }
    val statusText = stateBadge.label
    val statusCol = when (stateBadge.tone) {
        DownloadStateTone.ACTIVE -> ledCol
        DownloadStateTone.WARN -> c.accentAmber
        DownloadStateTone.DANGER -> c.danger
        DownloadStateTone.PAUSED -> c.textMuted
        DownloadStateTone.READY -> c.accentGreen
    }
    val showGraph = isDl || isSeeding
    val hasUp = item.kind == ItemKind.TORRENT && (isSeeding || (isDl && item.uploadSpeed > 0L))

    Box(modifier = Modifier.fillMaxSize().background(c.bg).statusBarsPadding()) {
        Column(modifier = Modifier.fillMaxSize()) {
            if (selectedFileIds.isNotEmpty() && !item.isActive) {
                val freeLeft = ui.freeStorageBytes - selectedTotalBytes
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(c.surfaceHigh)
                        .border(0.6.dp, c.borderStrong)
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .boxviPressClickable { selectedFileIds = emptySet() }
                                .background(c.surfaceHighest),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Rounded.Close, "Clear", tint = c.text, modifier = Modifier.size(18.dp))
                        }
                        Column {
                            Text("${selectedFileIds.size} selected · ${formatBytes(selectedTotalBytes)}", color = c.text, fontSize = 13.5.sp, fontWeight = FontWeight.ExtraBold)
                            Text(
                                text = if (freeLeft >= 0L) "${formatBytes(freeLeft)} free left" else "Need ${formatBytes(-freeLeft)} more",
                                color = if (freeLeft >= 0L) c.accentGreen else c.danger,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .boxviPressClickable {
                                selectedFileIds = if (selectedFileIds.size == item.files.size) emptySet()
                                else item.files.filter { !it.infected }.map { it.id }.toSet()
                            }
                            .background(c.surfaceHighest)
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Text(if (selectedFileIds.size == item.files.size) "None" else "All Safe", color = c.text, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
            } else {
                BoxviSubTopBar(
                    title = "Details",
                    subtitle = "$kindLabel · ${if (safeSize > 0L) formatBytes(safeSize) else "Size pending"}",
                    onBack = { vm.popSubRoute() },
                    actions = {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .boxviPressClickable { vm.toggleAirlock(item) }
                                    .background(if (item.airlocked) c.accentCyan.copy(alpha = 0.20f) else c.surfaceHigh)
                                    .border(0.6.dp, if (item.airlocked) c.accentCyan.copy(alpha = 0.4f) else c.border, CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = if (item.airlocked) Icons.Rounded.Lock else Icons.Rounded.LockOpen,
                                    contentDescription = "Airlock",
                                    tint = if (item.airlocked) c.accentCyan else c.text,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .boxviPressClickable { showItemMenu = true }
                                    .background(c.surfaceHigh)
                                    .border(0.6.dp, c.border, CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Rounded.MoreVert, "More", tint = c.text, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                )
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
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 112.dp, top = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                // APPROVED LIVE COMMAND HERO CARD (with Ratio + Neon Glow Dot + Color-Coded Media Badges!)
                item(key = "hero") {
                    val heroBorder = when {
                        stateBadge.tone == DownloadStateTone.WARN -> c.accentAmber.copy(alpha = 0.44f)
                        stateBadge.tone == DownloadStateTone.DANGER -> c.danger.copy(alpha = 0.48f)
                        isDl -> c.accentCyan.copy(alpha = 0.42f)
                        item.airlocked -> c.accentPurple.copy(alpha = 0.44f)
                        else -> c.borderStrong
                    }
                    RadialHeroCard(borderColor = heroBorder) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    GlowingStatusDot(color = statusCol, size = 7.dp, pulse = !isPaused)
                                    Text(statusText, color = statusCol, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                }
                                if (item.isActive) {
                                    Text("$pct%", color = if (isDl) ledCol else c.textMuted, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold)
                                } else {
                                    val expText = if (item.airlocked) "Protected" else (daysUntilIso(item.expiresAt)?.let { "Expires · $it" } ?: "Ready")
                                    Text(expText, color = if (item.airlocked) c.accentCyan else c.textMuted, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                }
                            }

                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .boxviPressClickable(pressedScale = 0.99f) {
                                        copyToClipboard(ctx, "Title", item.name)
                                        vm.showCopyToast("Title copied")
                                    },
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = smartWrapName(if (ui.prefs.cleanTitles) item.cleanTitle else item.name),
                                    color = c.text,
                                    fontSize = 14.5.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    lineHeight = 20.sp
                                )

                                val hasBadges = !item.rssFeedName.isNullOrBlank() || item.isPrivate || item.airlocked ||
                                    item.longTermSeeding || item.tags.isNotEmpty() || item.badges.isNotEmpty()
                                if (hasBadges) {
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        val rss = item.rssFeedName
                                        if (!rss.isNullOrBlank()) BoxviBadge(rss, c.accentAmber, icon = Icons.Rounded.RssFeed)
                                        if (item.isPrivate) {
                                            val trk = item.tracker
                                            BoxviBadge(if (!trk.isNullOrBlank()) "Private · $trk" else "Private", c.accentPink)
                                        }
                                        if (item.airlocked) BoxviBadge("Airlock", c.accentCyan, icon = Icons.Rounded.Lock)
                                        if (item.longTermSeeding) BoxviBadge("Long-Term Seed", c.accentGreen)
                                        item.tags.forEach { tg -> BoxviBadge(tg, c.primary, icon = Icons.AutoMirrored.Rounded.Label) }
                                        item.badges.forEach { b -> MediaBadgePill(b) }
                                    }
                                }
                            }

                            if (showGraph) {
                                BoxviHairline()
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                        if (isDl) {
                                            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                                Text("↓", color = c.accentCyan, fontSize = 16.sp, fontWeight = FontWeight.Black)
                                                Text(formatDecimal(item.downloadSpeed / 1_000_000.0, 1), color = c.text, fontSize = 21.sp, fontWeight = FontWeight.ExtraBold, lineHeight = 22.sp)
                                                Text("MB/s", color = c.textMuted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                            }
                                        }
                                        if (hasUp) {
                                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                                Text("↑ ${formatSpeed(item.uploadSpeed)}", color = c.accentGreen, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                                Text("· ${formatBytes(item.totalUploaded)} up", color = c.textMuted, fontSize = 12.sp)
                                            }
                                            Text("Ratio ${formatDecimal(item.ratio, 2)}", color = c.primary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                        }
                                    }
                                    val telemetry by vm.telemetry.collectAsStateWithLifecycle()
                                    CompactSpeedGraph(
                                        downHistory = telemetry.tbDownHist,
                                        upHistory = if (hasUp) telemetry.tbUpHist else emptyList(),
                                        downColor = c.accentCyan,
                                        upColor = c.accentGreen
                                    )
                                }
                            } else if (item.kind == ItemKind.TORRENT) {
                                BoxviHairline()
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Text("${formatBytes(item.totalUploaded)} uploaded", color = c.textMuted, fontSize = 12.sp)
                                    Text("Ratio ${formatDecimal(item.ratio, 2)}", color = c.primary, fontSize = 12.5.sp, fontWeight = FontWeight.ExtraBold)
                                }
                            }

                            if (item.isActive) {
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    LedProgressBar(progress = item.progress.toFloat(), isPaused = isPaused)
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                        val doneBytes = if (safeSize > 0L) (safeSize * item.progress).toLong().coerceIn(0L, safeSize) else 0L
                                        val bytesLabel = if (safeSize > 0L) "${formatBytes(doneBytes)} / ${formatBytes(safeSize)}" else "Size pending"
                                        Text(bytesLabel, color = c.textMuted, fontSize = 12.sp)
                                        Text(if (isDl) formatEta(item.etaSeconds) else stateBadge.label, color = if (isDl) c.accentPurple else c.textMuted, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }

                            BoxviHairline()
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (item.isActive) {
                                    DetailActionPill(
                                        icon = if (isDl) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                        label = if (isDl) "Pause" else "Resume",
                                        bg = if (isDl) c.surfaceHigh else c.accentCyan.copy(alpha = 0.22f),
                                        fg = if (isDl) c.text else c.accentCyan,
                                        modifier = Modifier.weight(1f)
                                    ) { vm.controlItem(item.kind, item.id, if (isPaused) "resume" else "pause") }

                                    if (item.kind == ItemKind.TORRENT) {
                                        DetailActionPill(
                                            icon = Icons.Rounded.Refresh,
                                            label = "Reannounce",
                                            bg = c.surfaceHigh,
                                            fg = c.text,
                                            modifier = Modifier.weight(1f)
                                        ) { vm.controlItem(item.kind, item.id, "reannounce") }

                                        CircleIconBtn(Icons.Rounded.Link, c.text, c.surfaceHigh) {
                                            scope.launch {
                                                val mag = vm.fetchExportMagnet(item.id)
                                                copyToClipboard(ctx, "Magnet", mag ?: item.hash)
                                                vm.showCopyToast(if (mag != null) "Magnet copied" else "Hash copied")
                                            }
                                        }
                                    }
                                } else {
                                    if (primaryVideo != null) {
                                        DetailActionPill(
                                            icon = Icons.Rounded.PlayArrow,
                                            label = "Play",
                                            bg = c.pillActive,
                                            fg = c.onPillActive,
                                            modifier = Modifier.weight(1f)
                                        ) { vm.playLibraryFile(item, primaryVideo) }
                                    }
                                    DetailActionPill(
                                        icon = Icons.Rounded.Download,
                                        label = "Download",
                                        bg = if (isMono) c.surfaceHigh else c.accentCyan.copy(alpha = 0.20f),
                                        fg = if (isMono) c.text else c.accentCyan,
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        vm.startDeviceDownload(item, if (item.files.size == 1) item.files.first() else null)
                                    }
                                    CircleIconBtn(Icons.Rounded.CloudUpload, c.text, c.surfaceHigh) {
                                        cloudSendFileId = null
                                        showCloudPicker = true
                                    }
                                    CircleIconBtn(Icons.Rounded.Link, c.text, c.surfaceHigh) {
                                        scope.launch {
                                            val link = vm.fetchDownloadLink(
                                                item.kind,
                                                item.id,
                                                if (item.files.size == 1) item.files.first().id else null,
                                                item.files.size > 1
                                            )
                                            if (link != null) {
                                                copyToClipboard(ctx, "Download Link", link)
                                                vm.showCopyToast("Download link copied")
                                            } else vm.showToast("Could not create link")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Helpful Checking / Stalled telemetry banner when TorBox reports 0 seeds & 0 B/s
                if (item.isActive && stateBadge.isStuckCandidate && item.downloadSpeed == 0L && item.seeds == 0) {
                    item(key = "stuck-helper") {
                        BoxviCard(
                            radius = 20.dp,
                            bgColor = c.accentAmber.copy(alpha = 0.08f),
                            borderColor = c.accentAmber.copy(alpha = 0.36f)
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(34.dp)
                                            .clip(RoundedCornerShape(11.dp))
                                            .background(c.accentAmber.copy(alpha = 0.16f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.HourglassTop,
                                            contentDescription = null,
                                            tint = c.accentAmber,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Text(
                                            text = if (stateBadge.label == "Checking") "TorBox is checking this torrent" else "Download looks stalled",
                                            color = c.text,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.ExtraBold
                                        )
                                        Text(
                                            text = "No active seeders reported right now. TorBox clears stalled downloads with no progress after 2 days.",
                                            color = c.textMuted,
                                            fontSize = 11.5.sp,
                                            lineHeight = 16.sp
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // M3E Connected Tabs: Files · Info · Cloud
                item(key = "tabs") {
                    MorphingSegmentedBar(
                        options = listOf(
                            "Files (${item.files.size})",
                            "Info",
                            if (itemCloudJobs.isNotEmpty()) "Cloud (${itemCloudJobs.size})" else "Cloud"
                        ),
                        selectedIndex = detailTab,
                        onSelect = { detailTab = it }
                    )
                }

                // TAB 0: CLEAN DIRECT FILES LIST
                if (detailTab == 0) {
                    if (infectedCount > 0) {
                        item(key = "infected-warn") {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(18.dp))
                                    .background(c.dangerBg)
                                    .border(0.9.dp, c.danger.copy(alpha = 0.38f), RoundedCornerShape(18.dp))
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(Icons.Rounded.GppBad, null, tint = c.danger, modifier = Modifier.size(18.dp))
                                Text("$infectedCount file flagged unsafe by TorBox security scan", color = c.danger, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }

                    if (item.files.size > 1 && !item.isActive) {
                        item(key = "quick-chips") {
                            Row(
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                TintedQuickChip("Videos", Icons.Rounded.Movie, c.accentCyan) {
                                    selectedFileIds = item.files.filter { it.isVideo && !it.infected }.map { it.id }.toSet()
                                }
                                if (item.files.any { it.isSubtitle }) {
                                    TintedQuickChip("Subtitles", Icons.Rounded.Subtitles, c.accentAmber) {
                                        selectedFileIds = item.files.filter { it.isSubtitle && !it.infected }.map { it.id }.toSet()
                                    }
                                }
                                TintedQuickChip("Select Safe All", null, c.text, neutral = true) {
                                    selectedFileIds = item.files.filter { !it.infected }.map { it.id }.toSet()
                                }
                                TintedQuickChip("ZIP Link", Icons.Rounded.FolderZip, c.accentPink) {
                                    scope.launch {
                                        val z = vm.fetchDownloadLink(item.kind, item.id, null, zip = true)
                                        if (z != null) {
                                            copyToClipboard(ctx, "ZIP Link", z)
                                            vm.showCopyToast("ZIP link copied")
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (item.files.isEmpty()) {
                        item {
                            BoxviCard(radius = 20.dp) {
                                Text(
                                    text = if (item.isActive) {
                                        "No files yet — files appear once TorBox finishes downloading this item."
                                    } else {
                                        "No files available for this item."
                                    },
                                    color = c.textMuted,
                                    fontSize = 12.5.sp,
                                    modifier = Modifier.padding(18.dp)
                                )
                            }
                        }
                    } else {
                        items(item.files, key = { it.id }) { f ->
                            val isSel = selectedFileIds.contains(f.id)
                            val osHashVal = f.opensubtitlesHash
                            val cardBg = when {
                                f.infected -> c.dangerBg.copy(alpha = 0.55f)
                                isSel -> c.accentCyan.copy(alpha = 0.14f)
                                else -> c.surface
                            }
                            val cardBorder = when {
                                f.infected -> c.danger.copy(alpha = 0.45f)
                                isSel -> c.accentCyan
                                else -> c.border
                            }

                            BoxviCard(
                                bgColor = cardBg,
                                borderColor = cardBorder,
                                ambientGlow = if (f.isVideo && !f.infected) c.accentCyan else null,
                                radius = 20.dp,
                                onClick = {
                                    if (!item.isActive) {
                                        selectedFileIds = if (isSel) selectedFileIds - f.id else selectedFileIds + f.id
                                    } else {
                                        fileSheetTarget = f
                                    }
                                }
                            ) {
                                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.Top,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        if (!item.isActive) {
                                            Box(
                                                modifier = Modifier
                                                    .padding(top = 2.dp)
                                                    .size(22.dp)
                                                    .clip(RoundedCornerShape(7.dp))
                                                    .boxviPressClickable(pressedScale = 0.9f) {
                                                        selectedFileIds = if (isSel) selectedFileIds - f.id else selectedFileIds + f.id
                                                    }
                                                    .background(if (isSel) c.accentCyan else c.surfaceHigh)
                                                    .border(1.4.dp, if (isSel) c.accentCyan else c.borderStrong, RoundedCornerShape(7.dp)),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                if (isSel) Icon(Icons.Rounded.Check, null, tint = Color(0xFF08121F), modifier = Modifier.size(14.dp))
                                            }
                                        } else {
                                            val tileTint = when {
                                                f.infected -> c.danger
                                                f.isVideo -> c.accentCyan
                                                f.isSubtitle -> c.accentAmber
                                                else -> c.textMuted
                                            }
                                            val tileIcon = when {
                                                f.infected -> Icons.Rounded.GppBad
                                                f.isVideo -> Icons.Rounded.Movie
                                                f.isSubtitle -> Icons.Rounded.Subtitles
                                                else -> Icons.Rounded.InsertDriveFile
                                            }
                                            Box(
                                                modifier = Modifier.size(32.dp).clip(RoundedCornerShape(10.dp)).background(tileTint.copy(alpha = 0.16f)),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Icon(tileIcon, null, tint = tileTint, modifier = Modifier.size(16.dp))
                                            }
                                        }

                                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                            Text(smartWrapName(f.shortName), color = c.text, fontSize = 13.sp, fontWeight = FontWeight.Bold, lineHeight = 18.sp)
                                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                                Text(formatBytes(f.sizeBytes), color = c.textMuted, fontSize = 11.5.sp)
                                                if (f.infected) BoxviBadge("Unsafe file", c.danger, c.dangerBg, icon = Icons.Rounded.GppBad)
                                                if (!osHashVal.isNullOrBlank() && !item.isActive) BoxviBadge("Subs Ready", c.accentPurple)
                                            }
                                        }

                                        if (item.isActive) {
                                            val isPrimary = f.id == item.files.firstOrNull()?.id
                                            Box(
                                                modifier = Modifier
                                                    .clip(CircleShape)
                                                    .background(if (isPrimary && isDl) c.accentCyan.copy(alpha = 0.16f) else c.surfaceHigh)
                                                    .padding(horizontal = 10.dp, vertical = 4.dp)
                                            ) {
                                                Text(
                                                    text = if (isPrimary) "$pct%" else if (isDl) "Queued" else "Paused",
                                                    color = if (isPrimary && isDl) ledCol else c.textMuted,
                                                    fontSize = 11.5.sp,
                                                    fontWeight = FontWeight.Bold
                                                )
                                            }
                                        } else {
                                            Box(
                                                modifier = Modifier.size(30.dp).boxviPressClickable { fileSheetTarget = f }.clip(CircleShape),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Icon(Icons.Rounded.MoreVert, "Options", tint = c.textMuted, modifier = Modifier.size(18.dp))
                                            }
                                        }
                                    }

                                    if (!item.isActive) {
                                        BoxviHairline()
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                when {
                                                    f.infected -> {
                                                        MiniFileActionPill(Icons.Rounded.GppBad, "Warning", c.dangerBg, c.danger) {
                                                            infectedConfirmFile = f
                                                        }
                                                    }
                                                    f.isVideo -> {
                                                        MiniFileActionPill(Icons.Rounded.PlayArrow, "Play", c.primaryContainer, c.onPrimaryContainer) {
                                                            vm.playLibraryFile(item, f)
                                                        }
                                                        MiniFileActionPill(
                                                            Icons.Rounded.Cast,
                                                            "Stream",
                                                            if (isMono) c.surfaceHigh else c.accentPurple.copy(alpha = 0.18f),
                                                            if (isMono) c.text else c.accentPink
                                                        ) { hlsTargetFile = f }
                                                    }
                                                    else -> {
                                                        MiniFileActionPill(Icons.Rounded.Download, "Download", c.surfaceHigh, c.text) {
                                                            vm.startDeviceDownload(item, f)
                                                        }
                                                    }
                                                }
                                            }

                                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                if (!osHashVal.isNullOrBlank()) {
                                                    MiniCircleBtn(Icons.Rounded.Subtitles, c.accentAmber, c.accentAmber.copy(alpha = 0.16f)) {
                                                        subtitlesTargetFile = f
                                                    }
                                                }
                                                MiniCircleBtn(Icons.Rounded.Link, c.text, c.surfaceHigh) {
                                                    scope.launch {
                                                        val u = vm.fetchDownloadLink(item.kind, item.id, f.id, false, false)
                                                        if (u != null) {
                                                            copyToClipboard(ctx, "Direct Link", u)
                                                            vm.showCopyToast("Direct link copied")
                                                        }
                                                    }
                                                }
                                                MiniCircleBtn(Icons.Rounded.CloudUpload, c.accentCyan, c.surfaceHigh) {
                                                    cloudSendFileId = f.id
                                                    showCloudPicker = true
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // TAB 1: INFO
                if (detailTab == 1) {
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            if (item.isActive) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    InfoKpiTile("Download Speed", if (isDl) formatSpeed(item.downloadSpeed) else "0.0 MB/s", c.accentCyan, modifier = Modifier.weight(1f))
                                    if (item.kind == ItemKind.TORRENT) {
                                        InfoKpiTile("Upload", if (isDl) formatSpeed(item.uploadSpeed) else "0.0 MB/s", c.accentGreen, "${formatBytes(item.totalUploaded)} up", Modifier.weight(1f))
                                    } else {
                                        InfoKpiTile("Source", kindLabel, c.accentPurple, modifier = Modifier.weight(1f))
                                    }
                                }
                                if (item.kind == ItemKind.TORRENT) {
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        InfoKpiTile("Seeds / Peers", "${item.seeds} / ${item.peers}", c.accentPurple, modifier = Modifier.weight(1f))
                                        InfoKpiTile("Availability", "${(item.availability * 100.0).toInt().coerceIn(0, 100)}%", c.accentAmber, modifier = Modifier.weight(1f))
                                    }
                                }
                            } else if (item.kind == ItemKind.TORRENT) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    InfoKpiTile("Upload Speed", formatSpeed(item.uploadSpeed), c.accentGreen, "${formatBytes(item.totalUploaded)} up", Modifier.weight(1f))
                                    InfoKpiTile("Ratio", formatDecimal(item.ratio, 2), c.accentCyan, "${item.seeds} seeds · ${item.peers} peers", Modifier.weight(1f))
                                }
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    InfoKpiTile("Total Size", formatBytes(item.sizeBytes), c.accentPurple, modifier = Modifier.weight(1f))
                                    InfoKpiTile("Storage Life", if (item.airlocked) "Protected" else (daysUntilIso(item.expiresAt) ?: "Active"), c.accentAmber, modifier = Modifier.weight(1f))
                                }
                            } else {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    InfoKpiTile("Total Size", formatBytes(item.sizeBytes), c.accentCyan, modifier = Modifier.weight(1f))
                                    InfoKpiTile("Storage Life", if (item.airlocked) "Protected" else (daysUntilIso(item.expiresAt) ?: "Active"), c.accentGreen, modifier = Modifier.weight(1f))
                                }
                            }
                        }
                    }

                    item {
                        val allTags = remember(ui.tags, item.tags) { (ui.tags.map { it.name } + item.tags).distinct() }
                        BoxviCard(radius = 22.dp) {
                            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Text("Tags", color = c.text, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                    Text("Tap to toggle", color = c.textMuted, fontSize = 11.5.sp)
                                }
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    allTags.forEach { tg ->
                                        val on = item.tags.contains(tg)
                                        Row(
                                            modifier = Modifier
                                                .clip(CircleShape)
                                                .boxviPressClickable {
                                                    val next = if (on) item.tags - tg else item.tags + tg
                                                    vm.updateItemTags(item, next)
                                                }
                                                .background(if (on) c.primary.copy(alpha = 0.22f) else c.surfaceHigh)
                                                .border(0.8.dp, if (on) c.primary.copy(alpha = 0.45f) else c.border, CircleShape)
                                                .padding(horizontal = 11.dp, vertical = 6.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Icon(Icons.AutoMirrored.Rounded.Label, null, tint = if (on) c.primary else c.textMuted, modifier = Modifier.size(13.dp))
                                            Text(tg, color = if (on) c.primary else c.textMuted, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                            if (on) Icon(Icons.Rounded.Check, null, tint = c.primary, modifier = Modifier.size(13.dp))
                                        }
                                    }
                                    Row(
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .boxviPressClickable { showTagDialog = true }
                                            .background(c.surfaceHigh)
                                            .border(0.8.dp, c.borderStrong, CircleShape)
                                            .padding(horizontal = 11.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                                    ) {
                                        Icon(Icons.Rounded.Add, null, tint = c.primary, modifier = Modifier.size(14.dp))
                                        Text("New", color = c.primary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                    }

                    item {
                        val srv = item.serverNode
                        val trk = item.tracker
                        val trkMsg = item.trackerMessage
                        val rss = item.rssFeedName
                        val expIso = item.expiresAt
                        BoxviCard(radius = 22.dp) {
                            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
                                if (item.kind == ItemKind.TORRENT) {
                                    MetaRow("Ratio", formatDecimal(item.ratio, 2), valueColor = c.accentGreen)
                                    BoxviHairline()
                                }
                                MetaRow("Source", trk?.takeIf { it.isNotBlank() } ?: kindLabel)
                                if (!srv.isNullOrBlank()) {
                                    BoxviHairline()
                                    MetaRow("Server Node", srv)
                                }
                                if (!rss.isNullOrBlank()) {
                                    BoxviHairline()
                                    MetaRow("RSS Feed", rss, valueColor = c.accentAmber)
                                }
                                BoxviHairline()
                                MetaRow("Added", formatAddedAgo(item.createdAt).ifEmpty { item.createdAt.take(10) })
                                if (!expIso.isNullOrBlank()) {
                                    BoxviHairline()
                                    MetaRow("Expires", daysUntilIso(expIso) ?: expIso.take(10))
                                }
                                if (!trkMsg.isNullOrBlank()) {
                                    BoxviHairline()
                                    Box(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp).clip(RoundedCornerShape(10.dp)).background(c.dangerBg).padding(10.dp)) {
                                        Text("Tracker notice: $trkMsg", color = c.danger, fontSize = 12.sp)
                                    }
                                }
                                BoxviHairline()
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .boxviPressClickable(pressedScale = 0.985f) {
                                            copyToClipboard(ctx, "Hash", item.hash)
                                            vm.showCopyToast("Hash copied")
                                        }
                                        .padding(vertical = 12.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text("Hash", color = c.text, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                                    Spacer(Modifier.width(12.dp))
                                    Text(item.hash.ifBlank { "—" }, color = c.textMuted, fontSize = 11.5.sp, fontFamily = FontFamily.Monospace, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                                }
                                if (item.alternativeHashes.isNotEmpty()) {
                                    BoxviHairline()
                                    Row(
                                        modifier = Modifier.fillMaxWidth().boxviPressClickable { showAltHashes = !showAltHashes }.padding(vertical = 12.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text("Alternative Hashes (${item.alternativeHashes.size})", color = c.text, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                                        Icon(if (showAltHashes) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null, tint = c.textMuted, modifier = Modifier.size(18.dp))
                                    }
                                    if (showAltHashes) {
                                        item.alternativeHashes.forEach { ah ->
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clip(RoundedCornerShape(10.dp))
                                                    .boxviPressClickable {
                                                        copyToClipboard(ctx, "Alternative hash", ah)
                                                        vm.showCopyToast("Alternative hash copied")
                                                    }
                                                    .background(c.surfaceHigh)
                                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text(ah, color = c.textMuted, fontSize = 11.sp, fontFamily = FontFamily.Monospace, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                                                Icon(Icons.Rounded.ContentCopy, null, tint = c.accentCyan, modifier = Modifier.size(14.dp))
                                            }
                                            Spacer(Modifier.height(6.dp))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // TAB 2: CLOUD (5 Active Providers — NO Dropbox!)
                if (detailTab == 2) {
                    item {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            SectionLabel("Cloud Transfers (${itemCloudJobs.size})")
                            Row(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .boxviPressClickable { cloudSendFileId = null; showCloudPicker = true }
                                    .background(c.accentCyan.copy(alpha = 0.20f))
                                    .padding(horizontal = 12.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Icon(Icons.Rounded.CloudUpload, null, tint = c.accentCyan, modifier = Modifier.size(14.dp))
                                Text("Send to Cloud", color = c.accentCyan, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }

                    if (itemCloudJobs.isEmpty()) {
                        item {
                            BoxviCard(radius = 22.dp) {
                                Text("No cloud transfers for this item yet.", color = c.textMuted, fontSize = 12.5.sp, modifier = Modifier.fillMaxWidth().padding(22.dp))
                            }
                        }
                    } else {
                        items(itemCloudJobs, key = { it.id }) { job ->
                            val done = job.status.equals("completed", ignoreCase = true) || job.progress >= 0.999
                            val rUrl = job.resultUrl
                            val jPct = (job.progress * 100.0).toInt().coerceIn(0, 100)
                            BoxviCard(
                                radius = 22.dp,
                                borderColor = if (done) c.accentGreen.copy(alpha = 0.34f) else c.accentCyan.copy(alpha = 0.34f),
                                ambientGlow = if (done) c.accentGreen else c.accentCyan
                            ) {
                                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                        Text(job.provider, color = if (done) c.accentGreen else c.accentCyan, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold)
                                        Text(if (done) "Completed" else if (jPct > 0) "$jPct%" else job.status, color = if (done) c.accentGreen else ledProgressColor(job.progress.toFloat(), false), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                    }
                                    if (!done && jPct > 0) LedProgressBar(progress = job.progress.toFloat())
                                    BoxviHairline()
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                        Text(rUrl ?: job.status, color = c.textMuted, fontSize = 11.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                                        Spacer(Modifier.width(8.dp))
                                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            if (!rUrl.isNullOrBlank()) {
                                                Box(
                                                    modifier = Modifier
                                                        .boxviPressClickable { copyToClipboard(ctx, "Cloud Link", rUrl); vm.showCopyToast("Cloud link copied") }
                                                        .clip(CircleShape).background(c.accentGreen.copy(alpha = 0.18f)).padding(horizontal = 12.dp, vertical = 5.dp)
                                                ) { Text("Copy Link", color = c.accentGreen, fontSize = 11.5.sp, fontWeight = FontWeight.Bold) }
                                            }
                                            if (!done) {
                                                Box(
                                                    modifier = Modifier
                                                        .boxviPressClickable { vm.cancelCloudJob(job.id) }
                                                        .clip(CircleShape).background(c.dangerBg).padding(horizontal = 12.dp, vertical = 5.dp)
                                                ) { Text("Cancel", color = c.danger, fontSize = 11.5.sp, fontWeight = FontWeight.Bold) }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    item {
                        val providers = listOf(
                            Triple("googledrive", "Google Drive", c.accentCyan),
                            Triple("onedrive", "OneDrive", c.primary),
                            Triple("gofile", "Gofile", c.accentGreen),
                            Triple("pixeldrain", "Pixeldrain", c.accentPink),
                            Triple("1fichier", "1Fichier", c.accentAmber)
                        )
                        BoxviCard(radius = 22.dp) {
                            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text("Quick Upload Destinations", color = c.text, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    providers.chunked(2).forEach { row ->
                                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            row.forEach { (key, name, tint) ->
                                                Row(
                                                    modifier = Modifier
                                                        .weight(1f)
                                                        .boxviPressClickable(pressedScale = 0.96f) { vm.sendToCloud(key, item, null, item.files.size > 1) }
                                                        .clip(RoundedCornerShape(16.dp))
                                                        .background(c.surfaceHigh)
                                                        .border(0.75.dp, c.border, RoundedCornerShape(16.dp))
                                                        .padding(horizontal = 12.dp, vertical = 11.dp),
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Text(name, color = c.text, fontSize = 12.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                                                    Icon(Icons.Rounded.CloudUpload, null, tint = if (isMono) c.text else tint, modifier = Modifier.size(16.dp))
                                                }
                                            }
                                            if (row.size == 1) Spacer(Modifier.weight(1f))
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

        AnimatedVisibility(
            visible = selectedFileIds.isNotEmpty() && !item.isActive,
            enter = slideInVertically { it },
            exit = slideOutVertically { it },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(horizontal = 14.dp, vertical = 12.dp)
        ) {
            Surface(shape = CircleShape, color = c.dockBg, border = BorderStroke(0.9.dp, c.borderStrong), shadowElevation = 14.dp) {
                Row(modifier = Modifier.fillMaxWidth().padding(6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    DetailActionPill(Icons.Rounded.Link, "Copy Links", c.pillActive, c.onPillActive, Modifier.weight(1f)) {
                        scope.launch {
                            val links = vm.fetchBatchLinks(item.kind, item.id, selectedFiles.map { it.id })
                            if (links.isNotEmpty()) {
                                copyToClipboard(ctx, "TorBox Links", links.joinToString("\n"))
                                vm.showCopyToast("Copied ${links.size} links")
                                selectedFileIds = emptySet()
                            }
                        }
                    }
                    DetailActionPill(Icons.Rounded.Download, "Download", c.surfaceHigh, c.text, Modifier.weight(1f)) {
                        selectedFiles.forEach { vm.startDeviceDownload(item, it) }
                        selectedFileIds = emptySet()
                    }
                    DetailActionPill(Icons.Rounded.PlayArrow, "Play", c.surfaceHigh, c.text, Modifier.weight(0.76f)) {
                        val vids = selectedFiles.filter { it.isVideo }.ifEmpty { selectedFiles }
                        vm.playSelectedFilesAsM3u(item, vids)
                        selectedFileIds = emptySet()
                    }
                }
            }
        }
    }

    // Per-file options sheet
    fileSheetTarget?.let { f ->
        val osHashVal = f.opensubtitlesHash
        val md5Val = f.md5
        ModalBottomSheet(onDismissRequest = { fileSheetTarget = null }, containerColor = c.surface) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(smartWrapName(f.shortName), color = c.text, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                Text(formatBytes(f.sizeBytes), color = c.textMuted, fontSize = 12.sp)
                BoxviCard {
                    Column {
                        if (f.isVideo && !item.isActive) {
                            BoxviSettingsRow(Icons.Rounded.PlayArrow, c.accentCyan, "Play Video", "Choose player on Android") {
                                fileSheetTarget = null
                                if (f.infected) infectedConfirmFile = f else vm.playLibraryFile(item, f)
                            }
                            BoxviHairline()
                            BoxviSettingsRow(Icons.Rounded.Cast, c.accentPurple, "Stream / Cast with Tracks", "Pro HLS audio, subtitles & scrobble") {
                                fileSheetTarget = null
                                hlsTargetFile = f
                            }
                            BoxviHairline()
                        }
                        if (!osHashVal.isNullOrBlank()) {
                            BoxviSettingsRow(Icons.Rounded.Subtitles, c.accentAmber, "Find Exact Subtitles", "OpenSubtitles hash match") {
                                fileSheetTarget = null
                                subtitlesTargetFile = f
                            }
                            BoxviHairline()
                        }
                        BoxviSettingsRow(Icons.Rounded.Download, c.primary, "Download to Device", "Save via Boxvi downloader") {
                            fileSheetTarget = null
                            if (f.infected) infectedConfirmFile = f else vm.startDeviceDownload(item, f)
                        }
                        BoxviHairline()
                        BoxviSettingsRow(Icons.Rounded.Link, c.accentGreen, "Copy Direct Link", "3-hour link (no API key)") {
                            fileSheetTarget = null
                            scope.launch {
                                val u = vm.fetchDownloadLink(item.kind, item.id, f.id, false, false)
                                if (u != null) {
                                    copyToClipboard(ctx, "Direct Link", u)
                                    vm.showCopyToast("Direct link copied")
                                }
                            }
                        }
                        BoxviHairline()
                        BoxviSettingsRow(Icons.Rounded.CloudUpload, c.accentCyan, "Send File to Cloud", "Copy directly to cloud storage") {
                            fileSheetTarget = null
                            cloudSendFileId = f.id
                            showCloudPicker = true
                        }
                        if (!md5Val.isNullOrBlank()) {
                            BoxviHairline()
                            BoxviSettingsRow(Icons.Rounded.Fingerprint, c.textMuted, "Copy MD5 Checksum", md5Val) {
                                copyToClipboard(ctx, "MD5", md5Val)
                                vm.showCopyToast("MD5 copied")
                                fileSheetTarget = null
                            }
                        }
                    }
                }
            }
        }
    }

    // Exact Subtitles Sheet (1:1 with demo openSubtitlesSheet!)
    subtitlesTargetFile?.let { f ->
        val osHash = f.opensubtitlesHash.orEmpty()
        ModalBottomSheet(onDismissRequest = { subtitlesTargetFile = null }, containerColor = c.surface) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp).padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("Exact Subtitles", color = c.text, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold)
                Text(smartWrapName(f.shortName), color = c.textMuted, fontSize = 12.sp, maxLines = 2)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(c.surfaceHigh)
                        .padding(13.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("OpenSubtitles Match ID", color = c.textMuted, fontSize = 11.5.sp)
                        Text(osHash.ifBlank { "—" }, color = c.text, fontSize = 13.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
                    }
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .boxviPressClickable { copyToClipboard(ctx, "OpenSubtitles Hash", osHash); vm.showCopyToast("Subtitle ID copied") }
                            .background(c.accentAmber.copy(alpha = 0.20f))
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    ) { Text("Copy", color = c.accentAmber, fontSize = 12.sp, fontWeight = FontWeight.Bold) }
                }
                Button(
                    onClick = {
                        openCustomTab(ctx, "https://www.opensubtitles.org/en/search/sublanguageid-all/moviehash-$osHash")
                        subtitlesTargetFile = null
                    },
                    modifier = Modifier.fillMaxWidth().height(46.dp),
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(containerColor = c.pillActive, contentColor = c.onPillActive)
                ) {
                    Icon(Icons.Rounded.Subtitles, null, modifier = Modifier.size(17.dp))
                    Spacer(Modifier.width(7.dp))
                    Text("Search Exact Hash on OpenSubtitles", fontWeight = FontWeight.ExtraBold)
                }
            }
        }
    }

    // UPGRADED Interactive Pro HLS Stream & Cast Sheet (Real selectable Quality, Audio, Subtitles & Scrobble!)
    hlsTargetFile?.let { f ->
        var loadingHls by remember(f.id) { mutableStateOf(true) }
        var launchingHls by remember(f.id) { mutableStateOf(false) }
        var hlsData by remember(f.id) { mutableStateOf<HlsStreamResult?>(null) }
        var hlsErr by remember(f.id) { mutableStateOf<String?>(null) }
        var selectedAudio by remember(f.id) { mutableIntStateOf(0) }
        var selectedSub by remember(f.id) { mutableStateOf<Int?>(null) }
        var selectedRes by remember(f.id) { mutableStateOf<Int?>(null) }
        var scrobble by remember { mutableStateOf(true) }

        LaunchedEffect(f.id) {
            val res = vm.fetchHlsStream(item.kind, item.id, f.id, scrobble = scrobble)
            res.onSuccess { data ->
                hlsData = data
                selectedAudio = data.audioTracks.firstOrNull()?.index ?: 0
                selectedRes = data.resolutions.firstOrNull()?.index
            }.onFailure { hlsErr = it.message }
            loadingHls = false
        }

        ModalBottomSheet(onDismissRequest = { hlsTargetFile = null }, containerColor = c.surface) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp).padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(13.dp)
            ) {
                Text("Stream & Cast with Tracks", color = c.text, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold)
                Text(smartWrapName(f.shortName), color = c.textMuted, fontSize = 12.sp, maxLines = 2)

                if (loadingHls) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        CircularProgressIndicator(color = c.primary, modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                        Text("Inspecting audio, subtitles & quality…", color = c.textMuted, fontSize = 12.5.sp)
                    }
                } else if (hlsErr != null) {
                    Box(modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(c.dangerBg).padding(12.dp)) {
                        Text(hlsErr ?: "Pro plan required for HLS streaming.", color = c.danger, fontSize = 12.5.sp)
                    }
                } else if (hlsData != null) {
                    val data = hlsData!!
                    if (data.resolutions.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("Quality", color = c.textMuted, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                data.resolutions.forEach { r ->
                                    HlsTrackChip(r.label, selectedRes == r.index) { selectedRes = r.index }
                                }
                            }
                        }
                    }
                    if (data.audioTracks.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("Audio Track", color = c.textMuted, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                data.audioTracks.forEach { a ->
                                    val lbl = listOf(a.label, a.language).filter { it.isNotBlank() }.distinct().joinToString(" · ")
                                    HlsTrackChip(lbl.ifBlank { "Track ${a.index}" }, selectedAudio == a.index) { selectedAudio = a.index }
                                }
                            }
                        }
                    }
                    if (data.subtitleTracks.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("Subtitles", color = c.textMuted, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                HlsTrackChip("Off", selectedSub == null) { selectedSub = null }
                                data.subtitleTracks.take(10).forEach { s ->
                                    val lbl = listOf(s.label, s.language).filter { it.isNotBlank() }.distinct().joinToString(" · ")
                                    HlsTrackChip(lbl.ifBlank { "Sub ${s.index}" }, selectedSub == s.index) { selectedSub = s.index }
                                }
                            }
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(c.surfaceHigh)
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text("Scrobble Progress", color = c.text, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                            Text("Sync to Trakt, AniList & MAL", color = c.textMuted, fontSize = 11.5.sp)
                        }
                        Switch(checked = scrobble, onCheckedChange = { scrobble = it })
                    }

                    Button(
                        enabled = !launchingHls,
                        onClick = {
                            launchingHls = true
                            scope.launch {
                                val finalRes = vm.fetchHlsStream(item.kind, item.id, f.id, selectedAudio, selectedSub, selectedRes, scrobble)
                                val url = finalRes.getOrNull()?.hlsUrl ?: data.hlsUrl
                                launchExternalVideoPlayer(ctx, url, f.shortName)
                                launchingHls = false
                                hlsTargetFile = null
                            }
                        },
                        modifier = Modifier.fillMaxWidth().height(46.dp),
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(containerColor = c.pillActive, contentColor = c.onPillActive)
                    ) {
                        Icon(Icons.Rounded.PlayArrow, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (launchingHls) "Starting Stream…" else "Start HLS Stream", fontWeight = FontWeight.ExtraBold)
                    }
                }
            }
        }
    }

    infectedConfirmFile?.let { f ->
        AlertDialog(
            onDismissRequest = { infectedConfirmFile = null },
            containerColor = c.surface,
            title = { Text("Unsafe File Detected", color = c.danger, fontWeight = FontWeight.Bold) },
            text = { Text("TorBox flagged '${f.shortName}' during security scanning. Continue only if you fully trust this source.", color = c.text, fontSize = 13.sp) },
            confirmButton = {
                TextButton(onClick = { vm.startDeviceDownload(item, f); infectedConfirmFile = null }) {
                    Text("Download Anyway", color = c.danger, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = { TextButton(onClick = { infectedConfirmFile = null }) { Text("Cancel", color = c.text) } }
        )
    }

    if (showCloudPicker) {
        ModalBottomSheet(onDismissRequest = { showCloudPicker = false }, containerColor = c.surface) {
            Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Send to Cloud Storage", color = c.text, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                BoxviCard {
                    Column {
                        listOf("googledrive" to "Google Drive", "onedrive" to "OneDrive", "gofile" to "Gofile", "pixeldrain" to "Pixeldrain", "1fichier" to "1Fichier").forEachIndexed { i, (k, label) ->
                            if (i > 0) BoxviHairline()
                            BoxviSettingsRow(Icons.Rounded.CloudUpload, c.accentCyan, label) {
                                vm.sendToCloud(k, item, cloudSendFileId, cloudSendFileId == null && item.files.size > 1)
                                showCloudPicker = false
                            }
                        }
                    }
                }
            }
        }
    }

    if (showItemMenu) {
        ModalBottomSheet(onDismissRequest = { showItemMenu = false }, containerColor = c.surface) {
            Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Item Actions", color = c.text, fontSize = 17.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 4.dp))
                BoxviCard {
                    Column {
                        BoxviSettingsRow(Icons.Rounded.Edit, c.primary, "Rename Item") { showItemMenu = false; showRenameDialog = true }
                        BoxviHairline()
                        BoxviSettingsRow(Icons.AutoMirrored.Rounded.Label, c.accentCyan, "Manage Tags") { showItemMenu = false; showTagDialog = true }
                        if (item.kind == ItemKind.TORRENT) {
                            BoxviHairline()
                            BoxviSettingsRow(Icons.Rounded.Refresh, c.accentGreen, "Reannounce Trackers") { showItemMenu = false; vm.controlItem(item.kind, item.id, "reannounce") }
                            BoxviHairline()
                            BoxviSettingsRow(Icons.Rounded.StopCircle, c.accentPurple, "Stop Seeding") { showItemMenu = false; vm.controlItem(item.kind, item.id, "stop_seeding") }
                            BoxviHairline()
                            BoxviSettingsRow(Icons.Rounded.Link, c.accentAmber, "Copy Magnet Link") {
                                showItemMenu = false
                                scope.launch {
                                    val mag = vm.fetchExportMagnet(item.id)
                                    if (mag != null) {
                                        copyToClipboard(ctx, "Magnet", mag)
                                        vm.showCopyToast("Magnet link copied")
                                    }
                                }
                            }
                            BoxviHairline()
                            BoxviSettingsRow(Icons.Rounded.FileDownload, c.accentCyan, "Export .torrent File") {
                                showItemMenu = false
                                vm.exportTorrentFile(item)
                            }
                        }
                        BoxviHairline()
                        BoxviSettingsRow(Icons.Rounded.Flag, c.accentAmber, "Report Broken or Unsafe File") { showItemMenu = false; showReportDialog = true }
                        BoxviHairline()
                        BoxviSettingsRow(Icons.Rounded.DeleteOutline, c.danger, "Delete from TorBox", danger = true) { showItemMenu = false; showDeleteConfirm = true }
                    }
                }
            }
        }
    }

    if (showRenameDialog) {
        var newName by remember { mutableStateOf(item.name) }
        AlertDialog(
            onDismissRequest = { showRenameDialog = false },
            containerColor = c.surface,
            title = { Text("Rename Item", color = c.text, fontWeight = FontWeight.Bold) },
            text = { BoxviSearchBar(value = newName, onValueChange = { newName = it }, placeholder = "New title", shape = RoundedCornerShape(14.dp)) },
            confirmButton = { TextButton(onClick = { vm.renameItem(item, newName); showRenameDialog = false }) { Text("Save", color = c.primary, fontWeight = FontWeight.Bold) } },
            dismissButton = { TextButton(onClick = { showRenameDialog = false }) { Text("Cancel", color = c.textMuted) } }
        )
    }

    if (showTagDialog) {
        var newTag by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showTagDialog = false },
            containerColor = c.surface,
            title = { Text("Add Tag", color = c.text, fontWeight = FontWeight.Bold) },
            text = { BoxviSearchBar(value = newTag, onValueChange = { newTag = it }, placeholder = "e.g. movies, phone, tv", shape = RoundedCornerShape(14.dp)) },
            confirmButton = {
                TextButton(onClick = {
                    if (newTag.isNotBlank()) vm.updateItemTags(item, (item.tags + newTag.trim()).distinct())
                    showTagDialog = false
                }) { Text("Add", color = c.primary, fontWeight = FontWeight.Bold) }
            },
            dismissButton = { TextButton(onClick = { showTagDialog = false }) { Text("Cancel", color = c.textMuted) } }
        )
    }

    if (showReportDialog) {
        var comment by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showReportDialog = false },
            containerColor = c.surface,
            title = { Text("Report Issue to TorBox", color = c.text, fontWeight = FontWeight.Bold) },
            text = { BoxviSearchBar(value = comment, onValueChange = { comment = it }, placeholder = "Describe broken or unsafe file…", shape = RoundedCornerShape(14.dp)) },
            confirmButton = { TextButton(onClick = { vm.reportBrokenItem(item, "broken", comment); showReportDialog = false }) { Text("Submit", color = c.danger, fontWeight = FontWeight.Bold) } },
            dismissButton = { TextButton(onClick = { showReportDialog = false }) { Text("Cancel", color = c.textMuted) } }
        )
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            containerColor = c.surface,
            title = { Text("Delete from TorBox?", color = c.danger, fontWeight = FontWeight.Bold) },
            text = { Text("This removes the item from your TorBox cloud library. Files already saved on your phone are not affected.", color = c.text, fontSize = 13.sp) },
            confirmButton = { TextButton(onClick = { vm.controlItem(item.kind, item.id, "delete"); showDeleteConfirm = false }) { Text("Delete", color = c.danger, fontWeight = FontWeight.Bold) } },
            dismissButton = { TextButton(onClick = { showDeleteConfirm = false }) { Text("Cancel", color = c.textMuted) } }
        )
    }
}

@Composable
private fun HlsTrackChip(label: String, selected: Boolean, onClick: () -> Unit) {
    val c = LocalBoxviColors.current
    Box(
        modifier = Modifier
            .clip(CircleShape)
            .boxviPressClickable(pressedScale = 0.94f) { onClick() }
            .background(if (selected) c.pillActive else c.surfaceHigh)
            .border(0.6.dp, if (selected) Color.Transparent else c.border, CircleShape)
            .padding(horizontal = 12.dp, vertical = 7.dp)
    ) {
        Text(label, color = if (selected) c.onPillActive else c.text, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

@Composable
private fun DetailActionPill(
    icon: ImageVector,
    label: String,
    bg: Color,
    fg: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Row(
        modifier = modifier
            .height(40.dp)
            .clip(CircleShape)
            .boxviPressClickable(pressedScale = 0.95f) { onClick() }
            .background(bg)
            .padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, null, tint = fg, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(5.dp))
        Text(label, color = fg, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

@Composable
private fun CircleIconBtn(icon: ImageVector, tint: Color, bg: Color, onClick: () -> Unit) {
    val c = LocalBoxviColors.current
    Box(
        modifier = Modifier
            .size(40.dp)
            .clip(CircleShape)
            .boxviPressClickable(pressedScale = 0.92f) { onClick() }
            .background(bg)
            .border(0.6.dp, c.border, CircleShape),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(18.dp))
    }
}

@Composable
private fun MiniFileActionPill(icon: ImageVector, label: String, bg: Color, fg: Color, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .height(32.dp)
            .clip(CircleShape)
            .boxviPressClickable(pressedScale = 0.94f) { onClick() }
            .background(bg)
            .padding(horizontal = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Icon(icon, null, tint = fg, modifier = Modifier.size(14.dp))
        Text(label, color = fg, fontSize = 11.5.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

@Composable
private fun MiniCircleBtn(icon: ImageVector, tint: Color, bg: Color, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(32.dp)
            .clip(CircleShape)
            .boxviPressClickable(pressedScale = 0.92f) { onClick() }
            .background(bg),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(15.dp))
    }
}

@Composable
private fun TintedQuickChip(
    label: String,
    icon: ImageVector?,
    tint: Color,
    neutral: Boolean = false,
    onClick: () -> Unit
) {
    val c = LocalBoxviColors.current
    val isMono = c.id == "mono-dark" || c.id == "mono-light"
    Row(
        modifier = Modifier
            .clip(CircleShape)
            .boxviPressClickable(pressedScale = 0.94f) { onClick() }
            .background(if (neutral || isMono) c.surfaceHigh else tint.copy(alpha = 0.18f))
            .border(0.6.dp, if (neutral || isMono) c.border else tint.copy(alpha = 0.34f), CircleShape)
            .padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        if (icon != null) {
            Icon(icon, null, tint = if (neutral || isMono) c.text else tint, modifier = Modifier.size(14.dp))
        }
        Text(label, color = if (neutral || isMono) c.text else tint, fontSize = 12.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun InfoKpiTile(
    label: String,
    value: String,
    tint: Color,
    sub: String? = null,
    modifier: Modifier = Modifier
) {
    val c = LocalBoxviColors.current
    val isMono = c.id == "mono-dark" || c.id == "mono-light"
    val shape = RoundedCornerShape(20.dp)
    Column(
        modifier = modifier
            .clip(shape)
            .background(if (isMono) c.surface else tint.copy(alpha = 0.14f))
            .border(0.85.dp, if (isMono) c.borderStrong else tint.copy(alpha = 0.28f), shape)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(label, color = c.textMuted, fontSize = 11.5.sp)
        Text(value, color = if (isMono) c.text else tint, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
        if (!sub.isNullOrBlank()) Text(sub, color = c.textMuted, fontSize = 11.sp, maxLines = 1)
    }
}

@Composable
private fun MetaRow(label: String, value: String, valueColor: Color? = null) {
    val c = LocalBoxviColors.current
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 11.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, color = c.text, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.width(12.dp))
        Text(
            text = value,
            color = valueColor ?: c.textMuted,
            fontSize = 12.sp,
            fontWeight = if (valueColor != null) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
