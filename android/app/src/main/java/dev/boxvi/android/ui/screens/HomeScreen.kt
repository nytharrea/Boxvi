package dev.boxvi.android.ui.screens

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.Label
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.platform.LocalContext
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
import dev.boxvi.android.viewmodel.SubRoute
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun HomeScreen(
    ui: BoxviUiState,
    vm: BoxviViewModel,
    listState: LazyListState = rememberLazyListState()
) {
    val c = LocalBoxviColors.current
    val isMono = c.id == "mono-dark" || c.id == "mono-light"
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()

    var searchQuery by remember { mutableStateOf("") }
    var filterKey by remember { mutableStateOf("all") }
    var sortKey by remember { mutableStateOf("newest") }
    var showSortSheet by remember { mutableStateOf(false) }

    BackHandler(enabled = searchQuery.isNotBlank()) {
        searchQuery = ""
    }

    var showSmartAdd by remember { mutableStateOf(false) }
    var smartAddPrefill by remember { mutableStateOf("") }
    var showNotifSheet by remember { mutableStateOf(false) }

    var menuItem by remember { mutableStateOf<LibraryItem?>(null) }
    var cloudTargetItem by remember { mutableStateOf<LibraryItem?>(null) }
    var tagsTargetItem by remember { mutableStateOf<LibraryItem?>(null) }
    var renameTargetItem by remember { mutableStateOf<LibraryItem?>(null) }
    var reportTargetItem by remember { mutableStateOf<LibraryItem?>(null) }
    var deleteTargetItem by remember { mutableStateOf<LibraryItem?>(null) }

    LaunchedEffect(ui.pendingSharedInput) {
        if (!ui.pendingSharedInput.isNullOrBlank()) {
            smartAddPrefill = ui.pendingSharedInput
            showSmartAdd = true
            vm.consumePendingSharedInput()
        }
    }

    // Smooth scroll-aware FAB (tucks cleanly when scrolling down, pops back on scroll up)
    var prevScrollIndex by remember { mutableIntStateOf(0) }
    var prevScrollOffset by remember { mutableIntStateOf(0) }
    var fabVisible by remember { mutableStateOf(true) }
    LaunchedEffect(listState.firstVisibleItemIndex, listState.firstVisibleItemScrollOffset) {
        val idx = listState.firstVisibleItemIndex
        val off = listState.firstVisibleItemScrollOffset
        fabVisible = when {
            idx == 0 && off < 40 -> true
            idx > prevScrollIndex || (idx == prevScrollIndex && off > prevScrollOffset + 22) -> false
            idx < prevScrollIndex || (idx == prevScrollIndex && off < prevScrollOffset - 12) -> true
            else -> fabVisible
        }
        prevScrollIndex = idx
        prevScrollOffset = off
    }

    val libSummary = remember(ui.library) { summarizeLibrary(ui.library) }
    val activeItems = remember(ui.library) { ui.library.filter { it.isActive } }
    val rssCount = libSummary.rssCount
    val airlockCount = libSummary.airlockCount
    val filteredItems = remember(ui.library, filterKey, searchQuery, sortKey, ui.prefs.cleanTitles) {
        filterAndSortLibrary(ui.library, filterKey, sortKey, searchQuery, ui.prefs.cleanTitles)
    }

    val totalDownBps = libSummary.totalDownBps
    val totalUpBps = libSummary.totalUpBps
    val aiDisabled = ui.torboxSettings.disableAi
    val monthBytes = ui.userStats?.monthDownloadedBytes?.takeIf { it > 0 }
        ?: ui.profile?.totalBytesDownloaded ?: 0L

    Box(modifier = Modifier.fillMaxSize().background(c.bg)) {
        Column(modifier = Modifier.fillMaxSize()) {
            // 1. Pinned Brand Header (sits cleanly above the Bilet x Tarama printer slot)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(9.dp)
                ) {
                    BoxviLogoMark(size = 32.dp, isSplashAnchor = true)
                    Text(
                        text = "Boxvi",
                        color = c.text,
                        fontSize = 19.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = (-0.4).sp
                    )
                    val online = ui.serviceStatus?.apiOnline ?: true
                    GlowingStatusDot(
                        color = if (online) Color(0xFF10B981) else c.danger,
                        size = 7.dp,
                        pulse = online
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (!aiDisabled) {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .boxviPressClickable {
                                    vm.openSubRoute(SubRoute.AiAssistant)
                                }
                                .background(c.surfaceHigh)
                                .border(0.6.dp, c.border, CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Rounded.AutoAwesome, "Assistant", tint = c.accentPink, modifier = Modifier.size(18.dp))
                        }
                    }
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .boxviPressClickable { showNotifSheet = true }
                            .background(c.surfaceHigh)
                            .border(0.6.dp, c.border, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Rounded.NotificationsNone, "Notifications", tint = c.text, modifier = Modifier.size(18.dp))
                        if (ui.notifications.isNotEmpty()) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(7.dp)
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xFFFB7185))
                            )
                        }
                    }
                }
            }

            val splashAnchor = LocalBoxviSplashAnchor.current
            BoxviPullToRefreshBox(
                isRefreshing = ui.isRefreshing,
                onRefresh = { vm.refreshEverything() },
                refreshProgress = ui.refreshProgress,
                refreshCycleId = ui.refreshCycleId,
                lastRefreshDelta = ui.lastRefreshDelta,
                lastRefreshError = ui.lastRefreshError,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .graphicsLayer {
                        val rev = splashAnchor?.revealProgress ?: 1f
                        if (rev < 0.999f) {
                            translationY = (1f - rev) * 14.dp.toPx()
                            alpha = 0.25f + 0.75f * rev
                        }
                    }
            ) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        top = 6.dp,
                        bottom = 148.dp,
                        start = 16.dp,
                        end = 16.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {

                // 2. Vibrant OLED-Calibrated Radial-Glow TorBox Speed Hero Card
                item(key = "hero") {
                    val telemetry by vm.telemetry.collectAsStateWithLifecycle()
                    RadialHeroCard(
                        borderColor = Color(0x66818CF8),
                        onClick = { vm.openSubRoute(SubRoute.Stats) }
                    ) {
                        Column(
                            modifier = Modifier.padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "TorBox Speed",
                                    color = c.text,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.ExtraBold
                                )
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    val isFlowing = totalDownBps > 0L || totalUpBps > 0L
                                    GlowingStatusDot(
                                        color = if (isFlowing) Color(0xFF10B981) else c.textMuted,
                                        size = 7.dp,
                                        pulse = isFlowing
                                    )
                                    Text(
                                        text = if (isFlowing) "Live" else "Idle",
                                        color = if (isFlowing) c.accentGreen else c.textMuted,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Icon(
                                            Icons.Rounded.ArrowDownward,
                                            null,
                                            tint = c.accentCyan,
                                            modifier = Modifier.size(18.dp).padding(bottom = 3.dp)
                                        )
                                        Text(
                                            text = formatDecimal(totalDownBps / 1_000_000.0, 1),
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
                                            modifier = Modifier.padding(bottom = 3.dp)
                                        )
                                    }
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                                    ) {
                                        Icon(Icons.Rounded.ArrowUpward, null, tint = c.accentGreen, modifier = Modifier.size(13.dp))
                                        Text(
                                            text = "${formatSpeed(totalUpBps)} upload",
                                            color = c.accentGreen,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                }

                                CompactSpeedGraph(
                                    downHistory = telemetry.tbDownHist,
                                    upHistory = telemetry.tbUpHist,
                                    downColor = c.accentCyan,
                                    upColor = c.accentGreen
                                )
                            }

                            BoxviHairline(Color(0x1AFFFFFF))

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                                    Column {
                                        Text("Active slots", color = c.textMuted, fontSize = 12.sp)
                                        Text(
                                            text = "${activeItems.size} / ${ui.profile?.activeSlotsLimit ?: 10}",
                                            color = c.accentPurple,
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.ExtraBold
                                        )
                                    }
                                    Column {
                                        Text("Last 30 days", color = c.textMuted, fontSize = 12.sp)
                                        Text(
                                            text = formatBytes(monthBytes),
                                            color = c.accentCyan,
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.ExtraBold
                                        )
                                    }
                                }
                                Box(
                                    modifier = Modifier
                                        .size(38.dp)
                                        .clip(CircleShape)
                                        .background(if (isMono) c.surfaceHigh else c.accentCyan.copy(alpha = 0.18f))
                                        .border(0.75.dp, if (isMono) c.borderStrong else c.accentCyan.copy(alpha = 0.30f), CircleShape),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                        "Statistics",
                                        tint = if (isMono) c.text else c.accentCyan,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                // 3. Slim 42dp Search Bar
                item(key = "search") {
                    BoxviSearchBar(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = "Search TorBox files or tags…",
                        shape = CircleShape,
                        bgColor = c.surfaceHigh
                    )
                }

                // 4. Connected-Pill Filter Strip with Spring Corner Morph + Haptics
                item(key = "filters") {
                    val filters = listOf(
                        Triple("all", "All", 0),
                        Triple("torrent", "Torrents", 0),
                        Triple("usenet", "Usenet", 0),
                        Triple("web", "Web", 0),
                        Triple("rss", "RSS", rssCount),
                        Triple("queued", "Queued", ui.queued.size),
                        Triple("airlock", "Airlock", airlockCount)
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        filters.forEachIndexed { idx, (key, label, cnt) ->
                            val selected = filterKey == key
                            val startR by animateDpAsState(
                                targetValue = if (selected || idx == 0) 20.dp else 11.dp,
                                animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMediumLow),
                                label = "fltStart"
                            )
                            val endR by animateDpAsState(
                                targetValue = if (selected || idx == filters.lastIndex) 20.dp else 11.dp,
                                animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMediumLow),
                                label = "fltEnd"
                            )
                            val bg by animateColorAsState(
                                targetValue = if (selected) c.pillActive else c.dockInactiveBg,
                                animationSpec = tween(190),
                                label = "fltBg"
                            )
                            val fg by animateColorAsState(
                                targetValue = if (selected) c.onPillActive else c.text,
                                animationSpec = tween(170),
                                label = "fltFg"
                            )
                            val shape = RoundedCornerShape(
                                topStart = startR,
                                bottomStart = startR,
                                topEnd = endR,
                                bottomEnd = endR
                            )
                            Row(
                                modifier = Modifier
                                    .height(38.dp)
                                    .clip(shape)
                                    .boxviPressClickable(pressedScale = 0.95f) { filterKey = key }
                                    .background(bg)
                                    .padding(horizontal = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Text(
                                    text = label,
                                    color = fg,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                if (cnt > 0) {
                                    Text(
                                        text = cnt.toString(),
                                        color = fg.copy(alpha = 0.62f),
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                        }
                    }
                }

                // RSS quick banner when RSS filter active
                if (filterKey == "rss") {
                    item(key = "rss-bar") {
                        BoxviCard(
                            borderColor = c.accentAmber.copy(alpha = 0.36f),
                            ambientGlow = c.accentAmber,
                            radius = 20.dp,
                            onClick = { vm.openSubRoute(SubRoute.SettingsPage("rssTags")) }
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Icon(Icons.Rounded.RssFeed, null, tint = c.accentAmber, modifier = Modifier.size(18.dp))
                                    Text(
                                        text = "Manage RSS Feeds (${ui.rssFeeds.size} active)",
                                        color = c.accentAmber,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = c.accentAmber, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }

                // 5. Section Header + Sort Pill
                item(key = "files-header") {
                    val headerLabel = when (filterKey) {
                        "rss" -> "DOWNLOADED VIA RSS"
                        "queued" -> "QUEUED"
                        else -> "FILES"
                    }
                    val activeCnt = filteredItems.count { it.isActive }
                    val readyCnt = filteredItems.count { !it.isActive }
                    val countText = if (filterKey == "queued") {
                        "${ui.queued.size} queued"
                    } else {
                        buildList {
                            if (activeCnt > 0) add("$activeCnt active")
                            if (filterKey == "all" && ui.queued.isNotEmpty()) add("${ui.queued.size} queued")
                            if (readyCnt > 0 || (activeCnt == 0 && ui.queued.isEmpty())) add("$readyCnt ready")
                        }.joinToString(" · ")
                    }
                    val sortLabel = when (sortKey) {
                        "largest" -> "Largest"
                        "ratio" -> "Top ratio"
                        "expiring" -> "Expiring"
                        else -> "Newest"
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = headerLabel,
                                color = c.textMuted,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.ExtraBold,
                                letterSpacing = 0.7.sp
                            )
                            Text(
                                text = countText,
                                color = c.textMuted.copy(alpha = 0.85f),
                                fontSize = 11.5.sp
                            )
                        }
                        Row(
                            modifier = Modifier
                                .clip(CircleShape)
                                .boxviPressClickable(pressedScale = 0.94f) { showSortSheet = true }
                                .background(c.surfaceHigh)
                                .border(0.6.dp, c.border, CircleShape)
                                .padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(Icons.Rounded.SwapVert, null, tint = c.textMuted, modifier = Modifier.size(14.dp))
                            Text(sortLabel, color = c.textMuted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }

                // 6. Queued items (rich amber glow + amber clock squircle matching demo)
                if ((filterKey == "all" || filterKey == "queued") && ui.queued.isNotEmpty()) {
                    items(ui.queued, key = { "q-${it.kind}-${it.id}" }) { qItem ->
                        BoxviCard(
                            borderColor = c.accentAmber.copy(alpha = 0.34f),
                            ambientGlow = c.accentAmber
                        ) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(
                                        text = smartWrapName(qItem.name),
                                        color = c.text,
                                        fontSize = 13.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                        BoxviBadge("Queued", c.accentAmber)
                                        val ago = formatAddedAgo(qItem.createdAt)
                                        if (ago.isNotEmpty()) Text("Added $ago", color = c.textMuted, fontSize = 12.sp)
                                    }
                                }
                                BoxviHairline()
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Text("Waiting for active slot", color = c.textMuted, fontSize = 12.sp)
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Row(
                                            modifier = Modifier
                                                .height(32.dp)
                                                .clip(CircleShape)
                                                .boxviPressClickable { vm.controlQueued(qItem.id, "start") }
                                                .background(c.accentAmber.copy(alpha = 0.20f))
                                                .border(0.6.dp, c.accentAmber.copy(alpha = 0.36f), CircleShape)
                                                .padding(horizontal = 12.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Icon(Icons.Rounded.PlayArrow, null, tint = c.accentAmber, modifier = Modifier.size(15.dp))
                                            Text("Start", color = c.accentAmber, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                        }
                                        Box(
                                            modifier = Modifier
                                                .size(32.dp)
                                                .clip(CircleShape)
                                                .boxviPressClickable { vm.controlQueued(qItem.id, "delete") }
                                                .background(c.surfaceHigh),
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

                // 7. Unified Active + Ready File Cards
                if (filterKey != "queued") {
                    if (filteredItems.isEmpty()) {
                        if (!(ui.isRefreshing && ui.library.isEmpty() && searchQuery.isBlank())) {
                            item(key = "empty") {
                                BoxviCard {
                                    Column(
                                        modifier = Modifier.fillMaxWidth().padding(28.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Icon(Icons.Rounded.CloudDone, null, tint = c.textMuted, modifier = Modifier.size(32.dp))
                                        Text(
                                            text = if (searchQuery.isNotBlank()) "No matching files" else "Your TorBox library is empty",
                                            color = c.text,
                                            fontSize = 15.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Text(
                                            text = "Tap + below to add a magnet, torrent, NZB, or web link.",
                                            color = c.textMuted,
                                            fontSize = 12.sp
                                        )
                                    }
                                }
                            }
                        }
                    } else {
                        items(filteredItems, key = { "${it.kind}-${it.id}" }) { item ->
                            if (item.isActive) {
                                HomeActiveCard(
                                    item = item,
                                    cleanTitles = ui.prefs.cleanTitles,
                                    onClick = { vm.openSubRoute(SubRoute.Details(item.kind, item.id)) },
                                    onMenu = { menuItem = item }
                                )
                            } else {
                                HomeReadyCard(
                                    item = item,
                                    cleanTitles = ui.prefs.cleanTitles,
                                    onClick = { vm.openSubRoute(SubRoute.Details(item.kind, item.id)) },
                                    onPlay = {
                                        val bestVid = item.files.filter { it.isVideo && !it.infected }.maxByOrNull { it.sizeBytes }
                                            ?: item.files.firstOrNull { it.isVideo }
                                        if (bestVid != null) vm.playLibraryFile(item, bestVid)
                                    },
                                    onCopyLink = {
                                        scope.launch {
                                            val firstFile = item.files.firstOrNull()
                                            val link = vm.fetchDownloadLink(item.kind, item.id, if (item.files.size == 1) firstFile?.id else null, item.files.size > 1)
                                            if (link != null) {
                                                copyToClipboard(ctx, "Download Link", link)
                                                vm.showCopyToast("Download link copied")
                                            } else vm.showToast("Could not create link")
                                        }
                                    },
                                    onDownload = {
                                        vm.startDeviceDownload(item, if (item.files.size == 1) item.files.first() else null)
                                    },
                                    onMenu = { menuItem = item }
                                )
                            }
                        }
                    }
                }
            }
            }
        }

        // Luminous Gradient Scroll-Aware Floating + FAB (tucks cleanly on scroll down!)
        AnimatedVisibility(
            visible = fabVisible,
            enter = fadeIn(tween(180)) + scaleIn(spring(dampingRatio = 0.7f), initialScale = 0.82f),
            exit = fadeOut(tween(150)) + scaleOut(tween(160), targetScale = 0.82f),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .navigationBarsPadding()
                .padding(end = 16.dp, bottom = 84.dp)
        ) {
            val fabShape = RoundedCornerShape(18.dp)
            val fabBrush = if (isMono) {
                Brush.linearGradient(listOf(c.pillActive, c.pillActive))
            } else {
                Brush.linearGradient(listOf(Color(0xFF38BDF8), Color(0xFF818CF8), Color(0xFFC084FC)))
            }
            Box(
                modifier = Modifier
                    .size(52.dp)
                    .boxviPressClickable(pressedScale = 0.92f) {
                        smartAddPrefill = ""
                        showSmartAdd = true
                    }
                    .shadow(14.dp, fabShape, ambientColor = c.accentCyan, spotColor = c.accentPurple)
                    .clip(fabShape)
                    .background(fabBrush)
                    .border(0.85.dp, Color(0x45FFFFFF), fabShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = "Add download",
                    tint = if (isMono) c.onPillActive else Color(0xFF090B16),
                    modifier = Modifier.size(25.dp)
                )
            }
        }
    }

    // Sort bottom sheet
    if (showSortSheet) {
        ModalBottomSheet(onDismissRequest = { showSortSheet = false }, containerColor = c.surface) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("Sort Files", color = c.text, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.padding(horizontal = 4.dp))
                BoxviCard {
                    Column {
                        listOf(
                            "newest" to "Newest first",
                            "largest" to "Largest size",
                            "ratio" to "Top ratio",
                            "expiring" to "Expiring soon"
                        ).forEachIndexed { idx, (k, label) ->
                            if (idx > 0) BoxviHairline()
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .boxviPressClickable(pressedScale = 0.985f) { sortKey = k; showSortSheet = false }
                                    .padding(horizontal = 16.dp, vertical = 14.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(label, color = if (sortKey == k) c.accentCyan else c.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                                if (sortKey == k) Icon(Icons.Rounded.Check, null, tint = c.accentCyan, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }
        }
    }

    // COMPLETE Home Item Overflow Menu Sheet (1:1 with demo openLibraryMenu lines 4005-4069!)
    menuItem?.let { target ->
        val isSeeding = target.kind == ItemKind.TORRENT && target.uploadSpeed > 0L
        ModalBottomSheet(onDismissRequest = { menuItem = null }, containerColor = c.surface) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = smartWrapName(if (ui.prefs.cleanTitles) target.cleanTitle else target.name),
                    color = c.text,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )

                // Torrent Upload & Ratio Telemetry Header Card
                if (target.kind == ItemKind.TORRENT) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(c.surfaceHigh)
                            .border(0.6.dp, c.border, RoundedCornerShape(16.dp))
                            .padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text("Uploaded", color = c.textMuted, fontSize = 11.5.sp)
                            Text(
                                text = "${formatBytes(target.totalUploaded)} · Ratio ${formatDecimal(target.ratio, 2)}",
                                color = c.accentGreen,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }
                        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text("Upload Speed", color = c.textMuted, fontSize = 11.5.sp)
                            Text(
                                text = if (isSeeding) formatSpeed(target.uploadSpeed) else "Stopped",
                                color = c.text,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }
                    }
                }

                BoxviCard {
                    Column {
                        BoxviSettingsRow(Icons.Rounded.OpenInFull, c.accentCyan, "Open Details") {
                            menuItem = null
                            vm.openSubRoute(SubRoute.Details(target.kind, target.id))
                        }
                        if (!target.isActive) {
                            BoxviHairline()
                            BoxviSettingsRow(Icons.Rounded.CloudUpload, c.accentCyan, "Send to Cloud", "Google Drive, OneDrive, Gofile, Pixeldrain, 1Fichier") {
                                menuItem = null
                                cloudTargetItem = target
                            }
                            if (target.files.size > 1) {
                                BoxviHairline()
                                BoxviSettingsRow(Icons.Rounded.FolderZip, c.accentAmber, "Copy ZIP Link (${target.files.size} files)") {
                                    menuItem = null
                                    scope.launch {
                                        val z = vm.fetchDownloadLink(target.kind, target.id, null, zip = true)
                                        if (z != null) {
                                            copyToClipboard(ctx, "ZIP Link", z)
                                            vm.showCopyToast("ZIP link copied")
                                        }
                                    }
                                }
                            }
                        }
                        BoxviHairline()
                        BoxviSettingsRow(Icons.AutoMirrored.Rounded.Label, c.primary, "Manage Tags") {
                            menuItem = null
                            tagsTargetItem = target
                        }
                        BoxviHairline()
                        BoxviSettingsRow(Icons.Rounded.Edit, c.textMuted, "Rename") {
                            menuItem = null
                            renameTargetItem = target
                        }
                        BoxviHairline()
                        BoxviSettingsRow(
                            if (target.airlocked) Icons.Rounded.LockOpen else Icons.Rounded.Lock,
                            c.accentCyan,
                            if (target.airlocked) "Remove Airlock" else "Protect with Airlock"
                        ) {
                            vm.toggleAirlock(target)
                            menuItem = null
                        }
                        if (target.kind == ItemKind.TORRENT) {
                            BoxviHairline()
                            BoxviSettingsRow(Icons.Rounded.Refresh, c.accentGreen, "Reannounce Trackers") {
                                vm.controlItem(target.kind, target.id, "reannounce")
                                menuItem = null
                            }
                            BoxviHairline()
                            BoxviSettingsRow(Icons.Rounded.StopCircle, c.accentAmber, "Stop Seeding") {
                                vm.controlItem(target.kind, target.id, "stop_seeding")
                                menuItem = null
                            }
                            BoxviHairline()
                            BoxviSettingsRow(Icons.Rounded.Link, c.textMuted, "Copy Magnet Link") {
                                menuItem = null
                                scope.launch {
                                    val mag = vm.fetchExportMagnet(target.id)
                                    if (mag != null) {
                                        copyToClipboard(ctx, "Magnet", mag)
                                        vm.showCopyToast("Magnet link copied")
                                    }
                                }
                            }
                        }
                        if (!aiDisabled) {
                            BoxviHairline()
                            BoxviSettingsRow(Icons.Rounded.AutoAwesome, c.accentPink, "Ask AI Assistant") {
                                menuItem = null
                                vm.openAiAssistantWithPrompt("Check status and safety of ${target.name}")
                            }
                        }
                        BoxviHairline()
                        BoxviSettingsRow(Icons.Rounded.Flag, c.accentAmber, "Report Broken File") {
                            menuItem = null
                            reportTargetItem = target
                        }
                        BoxviHairline()
                        BoxviSettingsRow(Icons.Rounded.DeleteOutline, c.danger, "Delete from TorBox", danger = true) {
                            menuItem = null
                            deleteTargetItem = target
                        }
                    }
                }
            }
        }
    }

    // Home Quick Cloud Picker Sheet (5 active providers — NO Dropbox!)
    cloudTargetItem?.let { target ->
        ModalBottomSheet(onDismissRequest = { cloudTargetItem = null }, containerColor = c.surface) {
            Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Send to Cloud Storage", color = c.text, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold)
                Text(smartWrapName(target.name), color = c.textMuted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                BoxviCard {
                    Column {
                        listOf("googledrive" to "Google Drive", "onedrive" to "OneDrive", "gofile" to "Gofile", "pixeldrain" to "Pixeldrain", "1fichier" to "1Fichier").forEachIndexed { i, (k, label) ->
                            if (i > 0) BoxviHairline()
                            BoxviSettingsRow(Icons.Rounded.CloudUpload, c.accentCyan, label) {
                                vm.sendToCloud(k, target, null, target.files.size > 1)
                                cloudTargetItem = null
                            }
                        }
                    }
                }
            }
        }
    }

    // Home Inline Tags Toggle Sheet
    tagsTargetItem?.let { target ->
        var customTag by remember { mutableStateOf("") }
        val allTags = remember(ui.tags, target.tags) { (ui.tags.map { it.name } + target.tags).distinct() }
        ModalBottomSheet(onDismissRequest = { tagsTargetItem = null }, containerColor = c.surface) {
            Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp).padding(bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Manage Tags", color = c.text, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold)
                if (allTags.isNotEmpty()) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        allTags.forEach { tg ->
                            val on = target.tags.contains(tg)
                            Row(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .boxviPressClickable {
                                        val next = if (on) target.tags - tg else target.tags + tg
                                        vm.updateItemTags(target, next)
                                        tagsTargetItem = target.copy(tags = next)
                                    }
                                    .background(if (on) c.primary.copy(alpha = 0.24f) else c.surfaceHigh)
                                    .border(0.8.dp, if (on) c.primary.copy(alpha = 0.5f) else c.border, CircleShape)
                                    .padding(horizontal = 12.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(Icons.AutoMirrored.Rounded.Label, null, tint = if (on) c.primary else c.textMuted, modifier = Modifier.size(13.dp))
                                Text(tg, color = if (on) c.primary else c.textMuted, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                if (on) Icon(Icons.Rounded.Check, null, tint = c.primary, modifier = Modifier.size(13.dp))
                            }
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    BoxviSearchBar(customTag, { customTag = it }, "Add new tag…", RoundedCornerShape(14.dp), c.surfaceHigh, Modifier.weight(1f))
                    Box(
                        modifier = Modifier
                            .height(42.dp)
                            .clip(CircleShape)
                            .boxviPressClickable(enabled = customTag.isNotBlank()) {
                                val next = (target.tags + customTag.trim()).distinct()
                                vm.updateItemTags(target, next)
                                tagsTargetItem = target.copy(tags = next)
                                customTag = ""
                            }
                            .background(c.pillActive)
                            .padding(horizontal = 16.dp),
                        contentAlignment = Alignment.Center
                    ) { Text("Add", color = c.onPillActive, fontSize = 12.5.sp, fontWeight = FontWeight.ExtraBold) }
                }
            }
        }
    }

    renameTargetItem?.let { target ->
        var newName by remember(target.id) { mutableStateOf(target.name) }
        AlertDialog(
            onDismissRequest = { renameTargetItem = null },
            containerColor = c.surface,
            title = { Text("Rename Item", color = c.text, fontWeight = FontWeight.Bold) },
            text = { BoxviSearchBar(newName, { newName = it }, "New title", RoundedCornerShape(14.dp)) },
            confirmButton = { TextButton(onClick = { vm.renameItem(target, newName); renameTargetItem = null }) { Text("Save", color = c.primary, fontWeight = FontWeight.Bold) } },
            dismissButton = { TextButton(onClick = { renameTargetItem = null }) { Text("Cancel", color = c.textMuted) } }
        )
    }

    reportTargetItem?.let { target ->
        var comment by remember(target.id) { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { reportTargetItem = null },
            containerColor = c.surface,
            title = { Text("Report Issue to TorBox", color = c.text, fontWeight = FontWeight.Bold) },
            text = { BoxviSearchBar(comment, { comment = it }, "Describe broken or unsafe file…", RoundedCornerShape(14.dp)) },
            confirmButton = { TextButton(onClick = { vm.reportBrokenItem(target, "broken", comment); reportTargetItem = null }) { Text("Submit", color = c.danger, fontWeight = FontWeight.Bold) } },
            dismissButton = { TextButton(onClick = { reportTargetItem = null }) { Text("Cancel", color = c.textMuted) } }
        )
    }

    deleteTargetItem?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTargetItem = null },
            containerColor = c.surface,
            title = { Text("Delete from TorBox?", color = c.danger, fontWeight = FontWeight.Bold) },
            text = { Text("This removes '${target.cleanTitle}' from TorBox cloud storage. Files already saved on your phone are not affected.", color = c.text, fontSize = 13.sp) },
            confirmButton = { TextButton(onClick = { vm.controlItem(target.kind, target.id, "delete"); deleteTargetItem = null }) { Text("Delete", color = c.danger, fontWeight = FontWeight.Bold) } },
            dismissButton = { TextButton(onClick = { deleteTargetItem = null }) { Text("Cancel", color = c.textMuted) } }
        )
    }

    if (showSmartAdd) {
        SmartAddSheet(
            initialText = smartAddPrefill,
            activeSlots = activeItems.size,
            maxSlots = ui.profile?.activeSlotsLimit ?: 10,
            vm = vm,
            onDismiss = { showSmartAdd = false }
        )
    }

    if (showNotifSheet) NotificationsSheet(ui = ui, vm = vm, onDismiss = { showNotifSheet = false })
}

/**
 * Exact Active TorBox Transfer Card matching Screenshot 1 (Demo):
 * Top-right radial cyan spotlight, rich opaque gradient squircle, NO Pause button, 24-segment neon LED bar, 0.6dp hairline telemetry!
 */
@Composable
private fun HomeActiveCard(
    item: LibraryItem,
    cleanTitles: Boolean,
    onClick: () -> Unit,
    onMenu: () -> Unit
) {
    val c = LocalBoxviColors.current
    val pct = (item.progress * 100.0).toInt().coerceIn(0, 100)
    val stateBadge = resolveDownloadStateBadge(item.downloadState, isActive = true, isSeeding = false, cached = item.cached)
    val isPaused = stateBadge.tone == DownloadStateTone.PAUSED
    val ledCol = when (stateBadge.tone) {
        DownloadStateTone.WARN -> c.accentAmber
        DownloadStateTone.DANGER -> c.danger
        else -> ledProgressColor(item.progress.toFloat(), isPaused)
    }
    val safeSize = item.sizeBytes.coerceAtLeast(0L)
    val isUploading = item.kind == ItemKind.TORRENT && item.uploadSpeed > 0

    BoxviCard(
        borderColor = when (stateBadge.tone) {
            DownloadStateTone.WARN -> c.accentAmber.copy(alpha = 0.42f)
            DownloadStateTone.DANGER -> c.danger.copy(alpha = 0.45f)
            DownloadStateTone.PAUSED -> c.border
            else -> c.accentCyan.copy(alpha = 0.38f)
        },
        ambientGlow = when (stateBadge.tone) {
            DownloadStateTone.WARN -> c.accentAmber
            DownloadStateTone.PAUSED -> null
            else -> c.accentCyan
        },
        onClick = onClick
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(11.dp)) {
            Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = smartWrapName(if (cleanTitles) item.cleanTitle else item.name),
                        color = c.text,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        val sizeText = if (safeSize > 0L) formatBytes(safeSize) else "Size pending"
                        Text("${item.kind.name.lowercase().replaceFirstChar { it.uppercase() }} · $sizeText", color = c.textMuted, fontSize = 12.sp)
                        if (stateBadge.tone == DownloadStateTone.WARN || stateBadge.tone == DownloadStateTone.DANGER) {
                            BoxviBadge(stateBadge.label, if (stateBadge.tone == DownloadStateTone.DANGER) c.danger else c.accentAmber)
                        }
                        item.rssFeedName?.let { BoxviBadge(it, c.accentAmber, icon = Icons.Rounded.RssFeed) }
                        if (item.airlocked) BoxviBadge("Airlock", c.accentCyan, icon = Icons.Rounded.Lock)
                    }
                }
                Box(
                    modifier = Modifier.size(34.dp).boxviPressClickable { onMenu() }.clip(CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Rounded.MoreVert, "More", tint = c.textMuted, modifier = Modifier.size(19.dp))
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    val leftTelemetry = when {
                        isPaused -> stateBadge.label
                        stateBadge.tone == DownloadStateTone.WARN && item.downloadSpeed == 0L ->
                            "${stateBadge.label} · ${formatEta(item.etaSeconds)}"
                        else -> "${formatSpeed(item.downloadSpeed)} · ${formatEta(item.etaSeconds)}"
                    }
                    Text(
                        text = leftTelemetry,
                        color = if (stateBadge.tone == DownloadStateTone.WARN && item.downloadSpeed == 0L) c.accentAmber else c.textMuted,
                        fontSize = 12.sp,
                        fontWeight = if (stateBadge.tone == DownloadStateTone.WARN && item.downloadSpeed == 0L) FontWeight.SemiBold else FontWeight.Normal
                    )
                    Text("$pct%", color = if (!isPaused) ledCol else c.textMuted, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold)
                }
                LedProgressBar(progress = item.progress.toFloat(), isPaused = isPaused)
            }

            BoxviHairline()

            val doneBytes = if (safeSize > 0L) (safeSize * item.progress).toLong().coerceIn(0L, safeSize) else 0L
            val bytesSummary = if (safeSize > 0L) "${formatBytes(doneBytes)} / ${formatBytes(safeSize)}" else "Size pending"
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                if (isUploading) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("↑ ${formatSpeed(item.uploadSpeed)}", color = c.accentGreen, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        Text("${formatBytes(item.totalUploaded)} up · ${item.seeds} seeds", color = c.textMuted, fontSize = 12.sp)
                    }
                    Text(bytesSummary, color = c.textMuted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                } else {
                    Text("$bytesSummary · ${item.files.size} files", color = c.textMuted, fontSize = 12.sp)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Details", color = c.accentCyan, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = c.accentCyan, modifier = Modifier.size(15.dp))
                    }
                }
            }
        }
    }
}

/**
 * Upgraded Vibrant Ready TorBox Card:
 * - Soft radial ambient card sheen (emerald / violet / cyan) + delicate glass top rim
 * - Color-coded luminous MediaBadgePill badges (4K cyan, DV/HDR gold, Atmos violet, 1080p sky, WEB-DL indigo)
 * - GlowingStatusDot next to Cached/Ready + 0.6dp hairlines + spring-bounce action buttons!
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HomeReadyCard(
    item: LibraryItem,
    cleanTitles: Boolean,
    onClick: () -> Unit,
    onPlay: () -> Unit,
    onCopyLink: () -> Unit,
    onDownload: () -> Unit,
    onMenu: () -> Unit
) {
    val c = LocalBoxviColors.current
    val isSeedingLive = item.kind == ItemKind.TORRENT && item.uploadSpeed > 0
    val hasVideo = remember(item.files) { item.files.any { it.isVideo } }
    val expLabel = if (item.airlocked) "Protected" else (daysUntilIso(item.expiresAt) ?: "Ready")
    val expColor = when {
        item.airlocked -> c.accentCyan
        expLabel == "< 24h" || expLabel == "1d left" -> c.accentAmber
        else -> c.textMuted
    }
    val cardGlow = when {
        item.airlocked -> c.accentCyan
        item.isPrivate -> c.accentPurple
        isSeedingLive -> c.accentGreen
        else -> c.accentCyan
    }
    val cardBorder = when {
        item.airlocked -> c.accentPink.copy(alpha = 0.44f)
        item.isPrivate -> c.accentPurple.copy(alpha = 0.24f)
        else -> c.borderStrong.copy(alpha = 0.62f)
    }

    BoxviCard(
        borderColor = cardBorder,
        ambientGlow = cardGlow
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .boxviPressClickable(pressedScale = 0.99f) { onClick() },
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Top
                ) {
                    Text(
                        text = smartWrapName(if (cleanTitles) item.cleanTitle else item.name),
                        color = c.text,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Bold,
                        lineHeight = 18.5.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f).padding(end = 10.dp)
                    )
                    Text(
                        text = formatBytes(item.sizeBytes),
                        color = c.accentCyan,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                }

                val showBadgeRow = !item.rssFeedName.isNullOrBlank() || item.isPrivate || item.airlocked ||
                    item.tags.isNotEmpty() || item.badges.isNotEmpty()
                if (showBadgeRow) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        verticalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        item.rssFeedName?.let { BoxviBadge(it, c.accentAmber, icon = Icons.Rounded.RssFeed) }
                        if (item.isPrivate) BoxviBadge("Private", c.accentPink)
                        if (item.airlocked) BoxviBadge("Airlock", c.accentCyan, icon = Icons.Rounded.Lock)
                        item.tags.forEach { tg -> BoxviBadge(tg, Color(0xFFA5B4FC), icon = Icons.AutoMirrored.Rounded.Label) }
                        item.badges.take(5).forEach { b -> MediaBadgePill(b) }
                    }
                }
            }

            BoxviHairline()
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (isSeedingLive) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("↑ ${formatSpeed(item.uploadSpeed)}", color = c.accentGreen, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        Text(
                            text = "${formatBytes(item.totalUploaded)} up · ${item.seeds} seeds",
                            color = c.textMuted,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                } else {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f).padding(end = 8.dp)
                    ) {
                        GlowingStatusDot(color = Color(0xFF10B981), size = 6.dp, pulse = false)
                        Text(
                            text = if (item.cached) "Cached" else "Ready",
                            color = c.accentGreen,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                        val extraMeta = buildString {
                            if (item.totalUploaded > 0) append(" · ${formatBytes(item.totalUploaded)} up")
                            else if (!item.tracker.isNullOrBlank()) append(" · ${item.tracker}")
                            val ago = formatAddedAgo(item.createdAt)
                            if (ago.isNotEmpty()) append(" · $ago")
                        }
                        if (extraMeta.isNotEmpty()) {
                            Text(
                                text = extraMeta,
                                color = c.textMuted,
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
                Text(text = expLabel, color = expColor, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            }

            BoxviHairline()
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                val fileCountTxt = "${item.files.size} ${if (item.files.size == 1) "file" else "files"}" +
                    if (item.kind == ItemKind.TORRENT) " · Ratio ${formatDecimal(item.ratio, 2)}" else ""
                Text(
                    text = fileCountTxt,
                    color = c.textMuted,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (hasVideo) {
                        Row(
                            modifier = Modifier
                                .height(32.dp)
                                .clip(CircleShape)
                                .boxviPressClickable(pressedScale = 0.94f) { onPlay() }
                                .background(c.primaryContainer)
                                .border(0.6.dp, c.primary.copy(alpha = 0.30f), CircleShape)
                                .padding(horizontal = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(Icons.Rounded.PlayArrow, "Play", tint = c.onPrimaryContainer, modifier = Modifier.size(15.dp))
                            Text("Play", color = c.onPrimaryContainer, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .boxviPressClickable(pressedScale = 0.92f) { onCopyLink() }
                            .background(c.surfaceHigh)
                            .border(0.6.dp, c.border, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Rounded.Link, "Copy link", tint = c.text, modifier = Modifier.size(15.dp))
                    }
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .boxviPressClickable(pressedScale = 0.92f) { onDownload() }
                            .background(c.surfaceHigh)
                            .border(0.6.dp, c.border, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Rounded.Download, "Download", tint = c.text, modifier = Modifier.size(15.dp))
                    }
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .boxviPressClickable(pressedScale = 0.92f) { onMenu() }
                            .clip(CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Rounded.MoreVert, "More", tint = c.textMuted, modifier = Modifier.size(17.dp))
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SmartAddSheet(
    initialText: String,
    activeSlots: Int,
    maxSlots: Int,
    vm: BoxviViewModel,
    onDismiss: () -> Unit
) {
    val c = LocalBoxviColors.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()

    var inputText by remember { mutableStateOf(initialText) }
    var parsedItems by remember { mutableStateOf<List<ParsedInputItem>>(emptyList()) }
    var cachedHashes by remember { mutableStateOf<Set<String>>(emptySet()) }
    var checkingCache by remember { mutableStateOf(false) }
    var previewByHash by remember { mutableStateOf<Map<String, TorrentPreviewInfo>>(emptyMap()) }
    var previewLoadingHash by remember { mutableStateOf<String?>(null) }

    var showOptions by remember { mutableStateOf(false) }
    var seedMode by remember { mutableIntStateOf(1) }
    var allowZip by remember { mutableStateOf(true) }
    var asQueued by remember { mutableStateOf(false) }
    var onlyIfCached by remember { mutableStateOf(false) }
    var alsoDownloadToDevice by remember { mutableStateOf(false) }
    var customName by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var pickedFileBytes by remember { mutableStateOf<Pair<String, ByteArray>?>(null) }

    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runCatching {
                val bytes = ctx.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return@runCatching
                val fname = uri.lastPathSegment?.substringAfterLast('/') ?: "upload.torrent"
                pickedFileBytes = fname to bytes
                val parsed = if (fname.endsWith(".nzb", ignoreCase = true)) {
                    parseNzbFileBytes(bytes, fname)
                } else {
                    parseTorrentFileBytes(bytes, fname)
                }
                parsedItems = listOf(parsed)
                if (parsed.isPrivate) seedMode = 2
                parsed.cacheHash?.let { h ->
                    scope.launch {
                        checkingCache = true
                        cachedHashes = vm.checkHashesCached(parsed.kind, listOf(h))
                        checkingCache = false
                    }
                }
            }
        }
    }

    LaunchedEffect(inputText) {
        if (pickedFileBytes != null) return@LaunchedEffect
        val list = parseLinksInput(inputText)
        parsedItems = list
        previewByHash = emptyMap()
        if (list.isNotEmpty()) {
            checkingCache = true
            val found = mutableSetOf<String>()
            list.groupBy { it.kind }.forEach { (kind, group) ->
                val hashes = group.mapNotNull { it.cacheHash }
                if (hashes.isNotEmpty()) found += vm.checkHashesCached(kind, hashes)
            }
            cachedHashes = found
            checkingCache = false
        } else {
            cachedHashes = emptySet()
        }
    }

    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = c.surface) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Add to TorBox", color = c.text, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
                BoxviBadge("Slots $activeSlots/$maxSlots", c.accentCyan)
            }

            OutlinedTextField(
                value = inputText,
                onValueChange = { pickedFileBytes = null; inputText = it },
                modifier = Modifier.fillMaxWidth(),
                minLines = 2,
                maxLines = 4,
                placeholder = { Text("Paste magnet, infohash, web link, or NZB URL…", color = c.textMuted, fontSize = 13.sp) },
                shape = RoundedCornerShape(16.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = c.surfaceHigh,
                    unfocusedContainerColor = c.surfaceHigh,
                    focusedBorderColor = c.primary,
                    unfocusedBorderColor = c.border,
                    focusedTextColor = c.text,
                    unfocusedTextColor = c.text
                )
            )

            ConnectedButtonBar(
                items = listOf(
                    ConnectedActionItem("Paste", Icons.Rounded.ContentPaste, c.primary) {
                        readClipboardText(ctx)?.let { pickedFileBytes = null; inputText = it }
                            ?: vm.showToast("Clipboard is empty")
                    },
                    ConnectedActionItem(".torrent / .nzb", Icons.Rounded.UploadFile, c.accentCyan) {
                        filePicker.launch(arrayOf("*/*"))
                    }
                )
            )

            if (parsedItems.isNotEmpty()) {
                BoxviCard(bgColor = c.surfaceHigh, radius = 18.dp, borderColor = c.primary.copy(alpha = 0.45f)) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Detected (${parsedItems.size})", color = c.text, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                            if (checkingCache) Text("Checking cache…", color = c.accentCyan, fontSize = 12.sp)
                        }
                        parsedItems.take(4).forEach { p ->
                            val ch = p.cacheHash?.lowercase()
                            val isCached = ch != null && cachedHashes.contains(ch)
                            val preview = ch?.let { previewByHash[it] }
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                                    Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                        Text(
                                            text = preview?.name?.takeIf { it.isNotBlank() } ?: p.displayName,
                                            color = c.text,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        val sizeBytes = preview?.totalBytes?.takeIf { it > 0 } ?: p.totalBytes
                                        val meta = buildString {
                                            append(p.kind.name)
                                            if (sizeBytes > 0) append(" · ${formatBytes(sizeBytes)}")
                                            if (preview != null && preview.fileCount > 0) append(" · ${preview.fileCount} files")
                                            if (p.isPrivate) append(" · Private")
                                        }
                                        Text(meta, color = c.textMuted, fontSize = 12.sp)
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                        if (p.kind == ItemKind.TORRENT && ch != null && preview == null) {
                                            val loadingThis = previewLoadingHash == ch
                                            Row(
                                                modifier = Modifier
                                                    .clip(CircleShape)
                                                    .background(c.surface)
                                                    .border(0.6.dp, c.border, CircleShape)
                                                    .boxviPressClickable(enabled = !loadingThis) {
                                                        scope.launch {
                                                            previewLoadingHash = ch
                                                            val info = vm.previewTorrentInfo(ch)
                                                            previewLoadingHash = null
                                                            if (info != null) {
                                                                previewByHash = previewByHash + (ch to info)
                                                            } else {
                                                                vm.showToast("Torrent metadata not cached yet")
                                                            }
                                                        }
                                                    }
                                                    .padding(horizontal = 8.dp, vertical = 4.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                                            ) {
                                                if (loadingThis) {
                                                    CircularProgressIndicator(
                                                        modifier = Modifier.size(11.dp),
                                                        strokeWidth = 1.6.dp,
                                                        color = c.primary
                                                    )
                                                } else {
                                                    Icon(Icons.Rounded.FolderOpen, null, tint = c.primary, modifier = Modifier.size(12.dp))
                                                }
                                                Text(
                                                    text = if (loadingThis) "Loading" else "Preview",
                                                    color = c.primary,
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.Bold
                                                )
                                            }
                                        }
                                        BoxviBadge(if (isCached) "Ready instantly" else "Download", if (isCached) c.accentGreen else c.accentAmber)
                                    }
                                }
                                if (preview != null && preview.files.isNotEmpty()) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(c.surface)
                                            .padding(horizontal = 10.dp, vertical = 8.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        preview.files.take(6).forEach { pf ->
                                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                                Text(
                                                    text = pf.name.substringAfterLast('/'),
                                                    color = c.text,
                                                    fontSize = 11.5.sp,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.weight(1f).padding(end = 8.dp)
                                                )
                                                Text(formatBytes(pf.sizeBytes), color = c.textMuted, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
                                            }
                                        }
                                        if (preview.files.size > 6) {
                                            Text(
                                                text = "+${preview.files.size - 6} more files",
                                                color = c.textMuted,
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            TextButton(onClick = { showOptions = !showOptions }, contentPadding = PaddingValues(0.dp)) {
                Text(if (showOptions) "Hide options" else "Options (instant-only, device download, seeding)", color = c.primary, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
            }
            if (showOptions) {
                BoxviCard(bgColor = c.surfaceHigh, radius = 18.dp) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        MorphingSegmentedBar(
                            options = listOf("Auto Seed", "Always", "Never"),
                            selectedIndex = (seedMode - 1).coerceIn(0, 2),
                            onSelect = { seedMode = it + 1 }
                        )
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text("Only if ready instantly", color = c.text, fontSize = 13.sp)
                            Switch(checked = onlyIfCached, onCheckedChange = { onlyIfCached = it })
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text("Also download to device", color = c.text, fontSize = 13.sp)
                            Switch(checked = alsoDownloadToDevice, onCheckedChange = { alsoDownloadToDevice = it })
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text("Add to queue", color = c.text, fontSize = 13.sp)
                            Switch(checked = asQueued, onCheckedChange = { asQueued = it })
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text("Allow ZIP archive", color = c.text, fontSize = 13.sp)
                            Switch(checked = allowZip, onCheckedChange = { allowZip = it })
                        }
                        BoxviSearchBar(customName, { customName = it }, "Optional custom name", RoundedCornerShape(12.dp), c.surface)
                        BoxviSearchBar(password, { password = it }, "Optional archive password", RoundedCornerShape(12.dp), c.surface)
                    }
                }
            }

            Button(
                onClick = {
                    val filePair = pickedFileBytes
                    if (filePair != null && parsedItems.isNotEmpty()) {
                        vm.addTorrentOrNzbFile(filePair.second, filePair.first, parsedItems.first().kind, seedMode, allowZip, asQueued, onlyIfCached)
                        onDismiss()
                    } else if (parsedItems.isNotEmpty()) {
                        parsedItems.forEach { item ->
                            vm.addMagnetOrLink(item, customName.ifBlank { null }, password.ifBlank { null }, seedMode, allowZip, asQueued, onlyIfCached, alsoDownloadToDevice)
                        }
                        onDismiss()
                    }
                },
                enabled = parsedItems.isNotEmpty(),
                modifier = Modifier.fillMaxWidth().height(48.dp),
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(containerColor = c.pillActive, contentColor = c.onPillActive)
            ) {
                Text(
                    text = if (parsedItems.size > 1) "Add ${parsedItems.size} Items to TorBox" else "Add to TorBox",
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 14.sp
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun NotificationsSheet(ui: BoxviUiState, vm: BoxviViewModel, onDismiss: () -> Unit) {
    val c = LocalBoxviColors.current
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = c.surface) {
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Notifications", color = c.text, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold)
                if (ui.notifications.isNotEmpty()) {
                    TextButton(onClick = { vm.clearNotification(null) }) { Text("Clear all", color = c.primary, fontSize = 12.5.sp, fontWeight = FontWeight.Bold) }
                }
            }
            if (ui.notifications.isEmpty()) {
                Text("You're all caught up.", color = c.textMuted, fontSize = 13.sp, modifier = Modifier.padding(vertical = 18.dp))
            } else {
                LazyColumn(modifier = Modifier.heightIn(max = 420.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(ui.notifications, key = { it.id }) { n ->
                        BoxviCard(bgColor = c.surfaceHigh, radius = 16.dp) {
                            Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(n.title, color = c.text, fontSize = 13.5.sp, fontWeight = FontWeight.Bold)
                                    Text(n.message, color = c.textMuted, fontSize = 12.sp)
                                }
                                IconButton(onClick = { vm.clearNotification(n.id) }, modifier = Modifier.size(28.dp)) {
                                    Icon(Icons.Rounded.Close, "Dismiss", tint = c.textMuted, modifier = Modifier.size(16.dp))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
