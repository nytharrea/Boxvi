package dev.boxvi.android.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import dev.boxvi.android.core.LibraryItem
import dev.boxvi.android.core.WatchCatalogItem
import dev.boxvi.android.data.ContinueWatchingEntry
import dev.boxvi.android.ui.components.*
import dev.boxvi.android.ui.theme.LocalBoxviColors
import dev.boxvi.android.util.formatBytes
import dev.boxvi.android.viewmodel.BoxviUiState
import dev.boxvi.android.viewmodel.BoxviViewModel
import dev.boxvi.android.viewmodel.SubRoute

private val FALLBACK_POSTER_GRADIENTS = listOf(
    listOf(Color(0xFF1E293B), Color(0xFF0F172A), Color(0xFF0B1120)),
    listOf(Color(0xFF312E81), Color(0xFF1E1B4B), Color(0xFF0F0D24)),
    listOf(Color(0xFF0F3D3E), Color(0xFF0C2A2E), Color(0xFF07191C)),
    listOf(Color(0xFF4A1D3D), Color(0xFF2B1026), Color(0xFF150814))
)

/**
 * Approved Watch screen (1:1 with boxvi_interactive_demo.html + user Watch feedback):
 * - Minimal "Watch" header ONLY (no Sources button — addons & trackers live in Settings!)
 * - Slim 42dp BoxviSearchBar (zero OutlinedTextField bloat)
 * - Cinematic Continue Watching card with poster thumbnail + slim gradient progress + circular Play button
 * - ConnectedButtonBar (Movies · Series · In Library)
 * - "Ready in Your Library" HD poster carousel with unobstructed artwork (no quality/library overlay badges)
 * - Popular Movies/Series 2-column poster grid with dedicated bottom caption panel
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WatchScreen(
    ui: BoxviUiState,
    vm: BoxviViewModel
) {
    val c = LocalBoxviColors.current
    var search by remember { mutableStateOf("") }
    var tabIdx by remember { mutableIntStateOf(0) } // 0 = Movies, 1 = Series, 2 = In Library

    BackHandler(enabled = search.isNotBlank()) {
        search = ""
        vm.searchWatchCatalog("")
    }

    val readyVideos = remember(ui.library) {
        ui.library.filter { it.downloadFinished && it.files.any { f -> f.isVideo } }
    }
    val libraryImdbIds = remember(ui.libraryPosters) {
        buildSet {
            ui.libraryPosters.values.forEach { meta ->
                if (meta.imdbId.isNotBlank()) add(meta.imdbId)
                val ext = meta.externalImdbId
                if (!ext.isNullOrBlank()) add(ext)
            }
        }
    }

    Column(modifier = Modifier.fillMaxSize().background(c.bg)) {
        // Minimal Watch Header pinned cleanly above the Bilet x Tarama printer slot (zero search overlap!)
        Text(
            text = "Watch",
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
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(top = 6.dp, bottom = 112.dp, start = 16.dp, end = 16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {

            // Slim 42dp Search Bar matching demo line 2844
            item(key = "watch-search") {
                BoxviSearchBar(
                    value = search,
                    onValueChange = {
                        search = it
                        vm.searchWatchCatalog(it)
                    },
                    placeholder = "Search movies, series & anime…",
                    shape = RoundedCornerShape(16.dp),
                    bgColor = c.surface
                )
            }

            if (search.isNotBlank()) {
                val results = ui.watchSearchResults.orEmpty()
                item { SectionLabel("Search Results (${results.size})") }
                if (results.isEmpty() && !ui.watchLoading) {
                    item {
                        BoxviCard(radius = 20.dp) {
                            Text(
                                text = "No titles found for \"$search\".",
                                color = c.textMuted,
                                fontSize = 12.5.sp,
                                modifier = Modifier.padding(18.dp)
                            )
                        }
                    }
                } else {
                    items(results.chunked(2)) { pair ->
                        PosterRowPair(pair, libraryImdbIds) { item ->
                            vm.openSubRoute(SubRoute.WatchDetail(item.mediaType, item.imdbId))
                        }
                    }
                }
            } else {
                // Cinematic Continue Watching Card(s) matching demo renderContinueCard()
                if (ui.prefs.continueWatching.isNotEmpty()) {
                    if (ui.prefs.continueWatching.size == 1) {
                        val cw = ui.prefs.continueWatching.first()
                        val resolvedPoster = cw.posterUrl.ifBlank { ui.libraryPosters[cw.itemId]?.posterUrl.orEmpty() }
                        item(key = "cw-single") {
                            ContinueWatchingCard(
                                cw = cw,
                                posterUrl = resolvedPoster,
                                modifier = Modifier.fillMaxWidth(),
                                onResume = { resumeContinueWatching(cw, ui, vm) }
                            )
                        }
                    } else {
                        item(key = "cw-row") {
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                items(ui.prefs.continueWatching, key = { it.id }) { cw ->
                                    val resolvedPoster = cw.posterUrl.ifBlank { ui.libraryPosters[cw.itemId]?.posterUrl.orEmpty() }
                                    ContinueWatchingCard(
                                        cw = cw,
                                        posterUrl = resolvedPoster,
                                        modifier = Modifier.width(292.dp),
                                        onResume = { resumeContinueWatching(cw, ui, vm) }
                                    )
                                }
                            }
                        }
                    }
                }

                // Exact 3-segment ConnectedButtonBar: Movies · Series · In Library
                item(key = "watch-tabs") {
                    ConnectedButtonBar(
                        items = listOf(
                            ConnectedActionItem("Movies", active = tabIdx == 0, onClick = { tabIdx = 0 }),
                            ConnectedActionItem("Series", active = tabIdx == 1, onClick = { tabIdx = 1 }),
                            ConnectedActionItem("In Library", active = tabIdx == 2, onClick = { tabIdx = 2 })
                        )
                    )
                }

                if (tabIdx == 2) {
                    // Full 2-column HD Poster Grid of Ready Library Videos
                    if (readyVideos.isEmpty()) {
                        item {
                            BoxviCard(radius = 22.dp) {
                                Column(
                                    modifier = Modifier.fillMaxWidth().padding(28.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(Icons.Rounded.Movie, null, tint = c.textMuted, modifier = Modifier.size(30.dp))
                                    Text("No videos ready in your library", color = c.text, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                                    Text("Videos completed in TorBox appear here for instant one-tap playback.", color = c.textMuted, fontSize = 12.sp)
                                }
                            }
                        }
                    } else {
                        items(readyVideos.chunked(2)) { pair ->
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                pair.forEachIndexed { idx, lib ->
                                    LibraryPosterCard(
                                        item = lib,
                                        posterMeta = ui.libraryPosters[lib.id],
                                        fallbackIdx = (lib.id.toInt() + idx).coerceAtLeast(0),
                                        modifier = Modifier.weight(1f),
                                        height = 232.dp,
                                        onClick = { openLibraryWatchItem(lib, ui.libraryPosters[lib.id], vm) }
                                    )
                                }
                                if (pair.size == 1) Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                } else {
                    // READY IN YOUR LIBRARY — Horizontal 146dp x 208dp HD Poster Carousel
                    if (readyVideos.isNotEmpty()) {
                        item(key = "ready-strip-label") {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                SectionLabel("Ready in Your Library", accentColor = c.accentGreen)
                                Text("Instant play", color = c.textMuted, fontSize = 11.5.sp)
                            }
                        }
                        item(key = "ready-strip") {
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                items(readyVideos.take(10), key = { "rl-${it.id}" }) { lib ->
                                    LibraryPosterCard(
                                        item = lib,
                                        posterMeta = ui.libraryPosters[lib.id],
                                        fallbackIdx = lib.id.toInt().coerceAtLeast(0),
                                        modifier = Modifier.width(150.dp),
                                        height = 212.dp,
                                        onClick = { openLibraryWatchItem(lib, ui.libraryPosters[lib.id], vm) }
                                    )
                                }
                            }
                        }
                    }

                    val catalog = if (tabIdx == 0) ui.watchMovies else ui.watchSeries
                    item(key = "catalog-label") {
                        SectionLabel(if (tabIdx == 0) "Popular Movies" else "Popular Series")
                    }
                    if (catalog.isEmpty()) {
                        item {
                            if (ui.watchLoading) {
                                Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                                    BoxviExpressiveLoader(size = 46.dp)
                                }
                            } else if (!ui.prefs.cinemetaEnabled && ui.prefs.userWatchAddons.none { it.enabled && it.supportsCatalog }) {
                                BoxviCard(radius = 22.dp) {
                                    Column(
                                        modifier = Modifier.fillMaxWidth().padding(18.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Text("No catalog source active", color = c.text, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                                        Text(
                                            text = "Enable Cinemeta or add a Stremio / Nuvio catalog addon in Settings → Watch Addons & Sources.",
                                            color = c.textMuted,
                                            fontSize = 12.sp,
                                            lineHeight = 18.sp
                                        )
                                        OutlinedButton(
                                            onClick = { vm.openSubRoute(SubRoute.SettingsPage("watchSources")) },
                                            shape = CircleShape,
                                            border = BorderStroke(1.dp, c.borderStrong)
                                        ) {
                                            Text("Open Watch Addons", color = c.primary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                        }
                                    }
                                }
                            } else {
                                Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                                    Text("Pull down to load catalog.", color = c.textMuted, fontSize = 13.sp)
                                }
                            }
                        }
                    } else {
                        items(catalog.chunked(2)) { pair ->
                            PosterRowPair(pair, libraryImdbIds) { item ->
                                vm.openSubRoute(SubRoute.WatchDetail(item.mediaType, item.imdbId))
                            }
                        }
                    }
                }
            }
        }
        }
    }
}

private fun resumeContinueWatching(
    cw: ContinueWatchingEntry,
    ui: BoxviUiState,
    vm: BoxviViewModel
) {
    if (cw.imdbId.isNotBlank()) {
        vm.openSubRoute(SubRoute.WatchDetail(cw.mediaType, cw.imdbId))
    } else if (cw.itemId > 0) {
        val lib = ui.library.firstOrNull { it.id == cw.itemId }
        val f = lib?.files?.firstOrNull { it.id == cw.fileId }
        if (lib != null && f != null) vm.playLibraryFile(lib, f)
    }
}

/**
 * Exact cinematic Continue Watching card matching demo renderContinueCard() (lines 1576-1600):
 * Poster thumbnail left (with diagonal gradient fallback) · Accent label + title + sleek progress bar middle · circular Play button right!
 */
@Composable
private fun ContinueWatchingCard(
    cw: ContinueWatchingEntry,
    posterUrl: String,
    modifier: Modifier = Modifier,
    onResume: () -> Unit
) {
    val c = LocalBoxviColors.current
    val isMono = c.id == "mono-dark" || c.id == "mono-light"
    val pct = cw.progress.coerceIn(0.04f, 1f)

    BoxviCard(
        modifier = modifier,
        radius = 24.dp,
        ambientGlow = c.primary,
        onClick = onResume
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Left poster thumbnail (52dp x 72dp rounded 14dp)
            val thumbShape = RoundedCornerShape(14.dp)
            Box(
                modifier = Modifier
                    .size(width = 52.dp, height = 72.dp)
                    .clip(thumbShape)
                    .background(
                        Brush.linearGradient(
                            listOf(c.primaryContainer, if (isMono) c.surfaceHighest else Color(0xFF14192B))
                        )
                    )
                    .border(0.8.dp, c.borderStrong, thumbShape),
                contentAlignment = Alignment.Center
            ) {
                if (posterUrl.isNotBlank()) {
                    AsyncImage(
                        model = posterUrl,
                        contentDescription = cw.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(7.dp),
                        verticalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = if (cw.mediaType == "series") "TV" else "HD",
                            color = c.onPrimaryContainer,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Text(
                            text = cw.subtitle.take(6).ifBlank { "PLAY" },
                            color = c.text.copy(alpha = 0.82f),
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1
                        )
                    }
                }
            }

            // Middle info + sleek gradient progress bar
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Continue Watching",
                        color = if (isMono) c.text else c.accentCyan,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1
                    )
                    if (cw.subtitle.isNotBlank()) {
                        Text(
                            text = cw.subtitle,
                            color = c.textMuted,
                            fontSize = 10.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Text(
                    text = cw.title,
                    color = c.text,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(5.dp)
                        .clip(CircleShape)
                        .background(c.surfaceHighest)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .fillMaxWidth(pct)
                            .clip(CircleShape)
                            .background(
                                if (isMono) Brush.horizontalGradient(listOf(c.primary, c.primary))
                                else Brush.horizontalGradient(listOf(c.accentCyan, c.primary))
                            )
                    )
                }
            }

            // Right circular Play button
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(c.primaryContainer)
                    .border(0.75.dp, c.primary.copy(alpha = 0.34f), CircleShape)
                    .boxviPressClickable(onClick = onResume),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.PlayArrow,
                    contentDescription = "Resume",
                    tint = c.onPrimaryContainer,
                    modifier = Modifier.size(22.dp)
                )
            }
        }
    }
}

private fun openLibraryWatchItem(lib: LibraryItem, meta: WatchCatalogItem?, vm: BoxviViewModel) {
    if (meta != null && meta.imdbId.isNotBlank()) {
        vm.openSubRoute(SubRoute.WatchDetail(meta.mediaType, meta.imdbId))
    } else {
        val bestVid = lib.files.filter { it.isVideo }.maxByOrNull { it.sizeBytes }
        if (bestVid != null) vm.playLibraryFile(lib, bestVid)
    }
}

/**
 * Clean Library Poster Card:
 * - Unobstructed poster artwork with compact top-right rating pill
 * - Bottom block with crisp Title and Year/Size only
 */
@Composable
private fun LibraryPosterCard(
    item: LibraryItem,
    posterMeta: WatchCatalogItem?,
    fallbackIdx: Int,
    modifier: Modifier = Modifier,
    height: Dp = 212.dp,
    onClick: () -> Unit
) {
    val grad = FALLBACK_POSTER_GRADIENTS[fallbackIdx % FALLBACK_POSTER_GRADIENTS.size]
    val rating = posterMeta?.rating?.takeIf { it.isNotBlank() && it != "—" }
    val displayTitle = posterMeta?.title?.takeIf { it.isNotBlank() } ?: item.cleanTitle
    val displaySub = posterMeta?.year?.takeIf { it.isNotBlank() } ?: formatBytes(item.sizeBytes)
    val shape = RoundedCornerShape(22.dp)

    Box(
        modifier = modifier
            .height(height)
            .boxviPressClickable(pressedScale = 0.97f, onClick = onClick)
            .clip(shape)
            .background(Brush.verticalGradient(grad))
            .border(0.9.dp, Color(0x28FFFFFF), shape)
    ) {
        if (posterMeta != null && posterMeta.posterUrl.isNotBlank()) {
            AsyncImage(
                model = posterMeta.posterUrl,
                contentDescription = displayTitle,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }
        // Balanced readability scrim keeping center artwork bright & vivid
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0.0f to Color.Black.copy(alpha = 0.28f),
                        0.28f to Color.Transparent,
                        0.58f to Color.Black.copy(alpha = 0.24f),
                        1.0f to Color.Black.copy(alpha = 0.90f)
                    )
                )
        )
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(10.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Top-right rating pill only (clean, unobstructed top-left!)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (rating != null) {
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.60f))
                            .border(0.6.dp, Color(0x2EFFFFFF), CircleShape)
                            .padding(horizontal = 7.dp, vertical = 3.dp)
                    ) {
                        Text("★ $rating", color = Color(0xFFFCD34D), fontSize = 10.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                    }
                }
            }

            // Bottom: Title + Year/Size cleanly aligned
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = displayTitle,
                    color = Color.White,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Black,
                    lineHeight = 16.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = displaySub,
                    color = Color.White.copy(alpha = 0.80f),
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun PosterRowPair(
    pair: List<WatchCatalogItem>,
    libraryImdbIds: Set<String>,
    onClick: (WatchCatalogItem) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        pair.forEach { item ->
            val extId = item.externalImdbId
            val owned = (item.imdbId.isNotBlank() && item.imdbId in libraryImdbIds) ||
                (!extId.isNullOrBlank() && extId in libraryImdbIds)
            WatchPosterCard(
                item = item,
                inLibrary = owned,
                modifier = Modifier.weight(1f),
                onClick = { onClick(item) }
            )
        }
        if (pair.size == 1) Spacer(Modifier.weight(1f))
    }
}

/**
 * Clean 2-column catalog poster card:
 * Poster image stays unobstructed (top-right rating pill + optional bottom-right "In Library" badge when owned);
 * Title & Year live cleanly in a dedicated bottom caption panel below the poster!
 */
@Composable
private fun WatchPosterCard(
    item: WatchCatalogItem,
    inLibrary: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val c = LocalBoxviColors.current
    BoxviCard(modifier = modifier, radius = 20.dp, onClick = onClick) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(206.dp)
                    .background(c.surfaceHigh)
            ) {
                AsyncImage(
                    model = item.posterUrl,
                    contentDescription = item.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                if (item.rating != "—" && item.rating.isNotBlank()) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(8.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.68f))
                            .border(0.6.dp, Color(0x2EFFFFFF), CircleShape)
                            .padding(horizontal = 7.dp, vertical = 3.dp)
                    ) {
                        Text("★ ${item.rating}", color = Color(0xFFFCD34D), fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
                    }
                }
                if (inLibrary) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(8.dp)
                            .clip(CircleShape)
                            .background(Color(0xCC064E3B))
                            .border(0.8.dp, Color(0x9934D399), CircleShape)
                            .padding(horizontal = 7.dp, vertical = 2.dp)
                    ) {
                        Text("In Library", color = Color(0xFF6EE7B7), fontSize = 9.5.sp, fontWeight = FontWeight.ExtraBold)
                    }
                }
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 11.dp, vertical = 9.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = item.title,
                    color = c.text,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = item.year.ifBlank { if (item.mediaType == "series") "Series" else "Movie" },
                    color = c.textMuted,
                    fontSize = 11.5.sp,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
fun WatchDetailScreen(
    mediaType: String,
    imdbId: String,
    ui: BoxviUiState,
    vm: BoxviViewModel
) {
    val c = LocalBoxviColors.current
    val detail = ui.watchDetail
    var selectedSeason by remember { mutableIntStateOf(1) }
    var selectedEpisode by remember { mutableIntStateOf(1) }
    var streamFilterIdx by remember { mutableIntStateOf(0) } // 0 = All, 1 = Instant, 2 = 4K

    val filteredStreams = remember(ui.watchStreams, streamFilterIdx) {
        when (streamFilterIdx) {
            1 -> ui.watchStreams.filter { it.cachedInstant }
            2 -> ui.watchStreams.filter { it.quality.contains("4K", true) || it.quality.contains("2160", true) }
            else -> ui.watchStreams
        }
    }
    val bestInstant = remember(ui.watchStreams) {
        ui.watchStreams.firstOrNull { it.cachedInstant } ?: ui.watchStreams.firstOrNull()
    }

    Column(Modifier.fillMaxSize().background(c.bg).statusBarsPadding()) {
        BoxviSubTopBar(
            title = detail?.item?.title ?: "Loading…",
            subtitle = detail?.item?.let {
                listOfNotNull(
                    it.year.takeIf { y -> y.isNotBlank() },
                    it.rating.takeIf { r -> r.isNotBlank() && r != "—" }?.let { r -> "Rating $r" }
                ).joinToString(" · ")
            },
            onBack = { vm.popSubRoute() }
        )

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 36.dp, top = 4.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            if (detail != null) {
                item {
                    val shape = RoundedCornerShape(26.dp)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(shape)
                            .background(c.surface)
                            .border(0.9.dp, c.borderStrong, shape)
                    ) {
                        Column {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(196.dp)
                                    .background(c.surfaceHigh)
                            ) {
                                AsyncImage(
                                    model = detail.item.backdropUrl.ifBlank { detail.item.posterUrl },
                                    contentDescription = detail.item.title,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                                Box(
                                    Modifier.fillMaxSize().background(
                                        Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.16f), c.surface))
                                    )
                                )
                            }

                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(11.dp)
                            ) {
                                Text(detail.item.title, color = c.text, fontSize = 19.sp, fontWeight = FontWeight.ExtraBold)
                                if (detail.item.genres.isNotEmpty() || detail.item.runtime.isNotBlank()) {
                                    Row(
                                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        if (detail.item.runtime.isNotBlank()) BoxviBadge(detail.item.runtime, c.accentCyan)
                                        detail.item.genres.take(3).forEach { g -> BoxviBadge(g, c.primary) }
                                    }
                                }
                                if (detail.item.overview.isNotBlank()) {
                                    var expandOverview by remember(detail.item.imdbId) { mutableStateOf(false) }
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .boxviPressClickable(pressedScale = 0.99f) { expandOverview = !expandOverview },
                                        verticalArrangement = Arrangement.spacedBy(3.dp)
                                    ) {
                                        Text(
                                            text = detail.item.overview,
                                            color = c.textMuted,
                                            fontSize = 12.5.sp,
                                            lineHeight = 18.sp,
                                            maxLines = if (expandOverview) 24 else 4,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        if (detail.item.overview.length > 170) {
                                            Text(
                                                text = if (expandOverview) "Show less" else "Read more",
                                                color = c.primary,
                                                fontSize = 11.5.sp,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                    }
                                }

                                Button(
                                    onClick = {
                                        if (bestInstant != null) {
                                            vm.playWatchStream(bestInstant, detail.item.title, detail.item.posterUrl)
                                        } else {
                                            vm.showToast("Add a Watch Addon in Settings → Watch Addons to find streams")
                                        }
                                    },
                                    modifier = Modifier.fillMaxWidth().height(46.dp),
                                    shape = CircleShape,
                                    colors = ButtonDefaults.buttonColors(containerColor = c.pillActive, contentColor = c.onPillActive)
                                ) {
                                    Icon(Icons.Rounded.PlayArrow, null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = if (bestInstant != null) "Play Best Instant (${bestInstant.quality})" else "Play Best Instant",
                                        fontWeight = FontWeight.ExtraBold,
                                        fontSize = 13.5.sp
                                    )
                                }

                                ConnectedButtonBar(
                                    items = listOf(
                                        ConnectedActionItem(
                                            label = "Stream / Cast",
                                            icon = Icons.Rounded.Cast,
                                            onClick = {
                                                val st = bestInstant
                                                val libId = st?.inLibraryItemId
                                                val stKind = st?.kind
                                                if (libId != null && stKind != null) {
                                                    vm.openSubRoute(SubRoute.Details(stKind, libId))
                                                } else if (st != null) {
                                                    vm.playWatchStream(st, detail.item.title, detail.item.posterUrl)
                                                } else {
                                                    vm.showToast("No stream ready yet")
                                                }
                                            }
                                        ),
                                        ConnectedActionItem(
                                            label = "Download",
                                            icon = Icons.Rounded.Download,
                                            onClick = {
                                                val st = bestInstant
                                                val libId = st?.inLibraryItemId
                                                val fId = st?.inLibraryFileId
                                                if (libId != null) {
                                                    val lib = ui.library.firstOrNull { it.id == libId }
                                                    val f = lib?.files?.firstOrNull { it.id == fId }
                                                    if (lib != null) {
                                                        vm.startDeviceDownload(lib, f)
                                                    }
                                                } else {
                                                    vm.showToast("Play or add a stream first to download to device")
                                                }
                                            }
                                        )
                                    )
                                )
                            }
                        }
                    }
                }

                // Series Season / Episode selector
                if (mediaType == "series" && detail.episodes.isNotEmpty()) {
                    val seasons = detail.episodes.map { it.season }.distinct().sorted()
                    val eps = detail.episodes.filter { it.season == selectedSeason }.sortedBy { it.episode }
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            SectionLabel("Seasons")
                            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                seasons.forEach { s ->
                                    val sel = s == selectedSeason
                                    Box(
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .background(if (sel) c.pillActive else c.surfaceHigh)
                                            .boxviPressClickable {
                                                selectedSeason = s
                                                selectedEpisode = 1
                                                vm.loadWatchDetail(mediaType, imdbId, s, 1)
                                            }
                                            .padding(horizontal = 13.dp, vertical = 7.dp)
                                    ) {
                                        Text("Season $s", color = if (sel) c.onPillActive else c.text, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                eps.forEach { ep ->
                                    val sel = ep.episode == selectedEpisode
                                    Box(
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .background(if (sel) c.primaryContainer else c.surfaceHigh)
                                            .boxviPressClickable {
                                                selectedEpisode = ep.episode
                                                vm.loadWatchDetail(mediaType, imdbId, selectedSeason, ep.episode)
                                            }
                                            .padding(horizontal = 12.dp, vertical = 7.dp)
                                    ) {
                                        Text(
                                            text = "E${ep.episode} · ${ep.title.take(18)}",
                                            color = if (sel) c.onPrimaryContainer else c.textMuted,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Streams Filter Connected Bar
                item {
                    ConnectedButtonBar(
                        items = listOf(
                            ConnectedActionItem("All (${ui.watchStreams.size})", active = streamFilterIdx == 0, onClick = { streamFilterIdx = 0 }),
                            ConnectedActionItem("Instant", active = streamFilterIdx == 1, onClick = { streamFilterIdx = 1 }),
                            ConnectedActionItem("4K Only", active = streamFilterIdx == 2, onClick = { streamFilterIdx = 2 })
                        )
                    )
                }

                if (ui.watchLoading) {
                    item {
                        Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                            BoxviExpressiveLoader(size = 46.dp)
                        }
                    }
                } else if (filteredStreams.isEmpty()) {
                    item {
                        BoxviCard(radius = 22.dp) {
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(18.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text("No external streams found", color = c.text, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                                Text(
                                    text = "Boxvi does not pre-install third-party addons. You can add Stremio or Nuvio HTTPS addons safely inside Settings → Watch Addons & Sources.",
                                    color = c.textMuted,
                                    fontSize = 12.sp,
                                    lineHeight = 18.sp
                                )
                                OutlinedButton(
                                    onClick = { vm.openSubRoute(SubRoute.SettingsPage("watchSources")) },
                                    shape = CircleShape,
                                    border = BorderStroke(1.dp, c.borderStrong)
                                ) {
                                    Text("Open Watch Addons in Settings", color = c.primary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                } else {
                    item {
                        BoxviCard(radius = 22.dp) {
                            Column {
                                filteredStreams.forEachIndexed { idx, st ->
                                    if (idx > 0) BoxviHairline()
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .boxviPressClickable(pressedScale = 0.985f) {
                                                vm.playWatchStream(st, detail.item.title, detail.item.posterUrl)
                                            }
                                            .padding(horizontal = 14.dp, vertical = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                            Text(
                                                text = st.title,
                                                color = c.text,
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.Bold,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Row(
                                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                if (st.quality.isNotBlank()) MediaBadgePill(st.quality)
                                                Text(
                                                    text = listOfNotNull(
                                                        st.sizeLabel.takeIf { it.isNotBlank() },
                                                        st.sourceName.takeIf { it.isNotBlank() }
                                                    ).joinToString(" · "),
                                                    color = c.textMuted,
                                                    fontSize = 11.5.sp,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                        if (st.cachedInstant) {
                                            BoxviBadge("Instant", c.accentGreen)
                                        } else {
                                            Icon(Icons.Rounded.PlayArrow, null, tint = c.primary, modifier = Modifier.size(20.dp))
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
