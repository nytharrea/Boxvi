package dev.boxvi.android.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.boxvi.android.core.ItemKind
import dev.boxvi.android.ui.components.*
import dev.boxvi.android.ui.theme.LocalBoxviColors
import dev.boxvi.android.util.formatBytes
import dev.boxvi.android.util.formatDecimal
import dev.boxvi.android.util.formatSpeed
import dev.boxvi.android.viewmodel.BoxviUiState
import dev.boxvi.android.viewmodel.BoxviViewModel
import dev.boxvi.android.viewmodel.SubRoute

@Composable
fun StatisticsScreen(
    ui: BoxviUiState,
    vm: BoxviViewModel
) {
    val c = LocalBoxviColors.current
    val isMono = c.id == "mono-dark" || c.id == "mono-light"
    var range30d by remember { mutableStateOf(true) }
    var groupIdx by remember { mutableIntStateOf(0) }
    var selectedBar by remember { mutableIntStateOf(-1) }
    val groupings = listOf("day", "week", "month")

    LaunchedEffect(groupIdx) {
        selectedBar = -1
        vm.loadStatistics(groupings[groupIdx])
    }

    val activeItems = remember(ui.library) { ui.library.filter { it.isActive } }
    val downBps = activeItems.sumOf { it.downloadSpeed }
    val upBps = ui.library.sumOf { it.uploadSpeed }
    val slotLimit = ui.profile?.activeSlotsLimit ?: 10

    val monthDl = ui.userStats?.monthDownloadedBytes ?: 0L
    val allTimeDl = maxOf(
        ui.profile?.totalBytesDownloaded ?: 0L,
        ui.userStats?.totalDownloadedBytes ?: 0L,
        monthDl
    )
    val allTimeUl = maxOf(
        ui.profile?.totalBytesUploaded ?: 0L,
        ui.userStats?.totalUploadedBytes ?: 0L
    )
    val monthUl = if (allTimeDl > 0 && monthDl > 0 && allTimeDl > monthDl) {
        ((allTimeUl.toDouble() / allTimeDl.toDouble()) * monthDl.toDouble()).toLong()
    } else {
        allTimeUl
    }

    val shownDl = if (range30d) monthDl else allTimeDl
    val shownUl = if (range30d) monthUl else allTimeUl
    val shownRatio = if (shownDl > 0L) shownUl.toDouble() / shownDl.toDouble() else 0.0

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(c.bg)
            .statusBarsPadding()
    ) {
        BoxviSubTopBar(
            title = "TorBox Statistics",
            onBack = { vm.popSubRoute() }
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
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 36.dp, top = 4.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
            item {
                RadialHeroCard(borderColor = c.accentCyan.copy(alpha = 0.34f)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 15.dp),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text("Cloud Down", color = c.textMuted, fontSize = 11.5.sp)
                                Text(formatSpeed(downBps), color = c.accentCyan, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
                            }
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text("Cloud Up", color = c.textMuted, fontSize = 11.5.sp)
                                Text(formatSpeed(upBps), color = c.accentGreen, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
                            }
                            Column(modifier = Modifier.weight(0.78f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text("Slots", color = c.textMuted, fontSize = 11.5.sp)
                                Text("${activeItems.size} / $slotLimit", color = c.accentPink, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
                            }
                        }
                    }
                }

                item {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            SectionLabel("Totals")
                            Row(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(c.surfaceHigh)
                                    .padding(2.dp)
                            ) {
                                RangePill("30 Days", range30d) { range30d = true }
                                RangePill("All Time", !range30d) { range30d = false }
                            }
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            VibrantKpiTile("Downloaded", formatBytes(shownDl), c.accentCyan, Modifier.weight(1f))
                            VibrantKpiTile("Uploaded", formatBytes(shownUl), c.accentGreen, Modifier.weight(1f))
                            VibrantKpiTile("Ratio", formatDecimal(shownRatio, 2), c.accentPink, Modifier.weight(0.86f))
                        }
                    }
                }

                item {
                    val rawPts = ui.userStats?.bandwidthPoints.orEmpty()
                    val pts = remember(rawPts) { rawPts.takeLast(7) }
                    val effectiveSel = if (pts.isEmpty()) 0 else if (selectedBar in pts.indices) selectedBar else pts.lastIndex
                    val maxBytes = pts.maxOfOrNull { it.bytes }?.coerceAtLeast(1L) ?: 1L
                    val avgBytes = if (pts.isNotEmpty()) pts.sumOf { it.bytes } / pts.size else 0L

                    BoxviCard(
                        borderColor = if (isMono) c.borderStrong else c.primary.copy(alpha = 0.30f),
                        ambientGlow = c.primary,
                        radius = 24.dp
                    ) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = if (pts.isNotEmpty()) {
                                        val p = pts[effectiveSel]
                                        "${shortDateLabel(p.label)}: ${formatBytes(p.bytes)}"
                                    } else "Bandwidth History",
                                    color = c.accentCyan,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.ExtraBold
                                )
                                Text("Avg ${formatBytes(avgBytes)}", color = c.textMuted, fontSize = 12.sp)
                            }

                            MorphingSegmentedBar(
                                options = listOf("Day", "Week", "Month"),
                                selectedIndex = groupIdx,
                                onSelect = { groupIdx = it }
                            )

                            if (pts.isEmpty()) {
                                Box(Modifier.fillMaxWidth().height(96.dp), contentAlignment = Alignment.Center) {
                                    Text("No bandwidth history yet for this range.", color = c.textMuted, fontSize = 12.sp)
                                }
                            } else {
                                Row(
                                    modifier = Modifier.fillMaxWidth().height(132.dp).padding(top = 6.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.Bottom
                                ) {
                                    pts.forEachIndexed { idx, pt ->
                                        val isSel = idx == effectiveSel
                                        val frac = (pt.bytes.toFloat() / maxBytes.toFloat()).coerceIn(0.14f, 1f)
                                        val barBrush = when {
                                            isMono && isSel -> Brush.verticalGradient(listOf(c.primary, c.primary.copy(alpha = 0.72f)))
                                            isMono -> Brush.verticalGradient(listOf(c.surfaceHighest, c.surfaceHigh))
                                            isSel -> Brush.verticalGradient(listOf(Color(0xFF38BDF8), Color(0xFF818CF8), Color(0xFFE879F9)))
                                            else -> Brush.verticalGradient(listOf(Color(0x5A38BDF8), Color(0x2A818CF8)))
                                        }
                                        Column(
                                            modifier = Modifier
                                                .weight(1f)
                                                .fillMaxHeight()
                                                .boxviPressClickable(pressedScale = 0.94f) { selectedBar = idx },
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.Bottom
                                        ) {
                                            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.BottomCenter) {
                                                Box(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .fillMaxHeight(frac)
                                                        .clip(RoundedCornerShape(topStart = 11.dp, topEnd = 11.dp))
                                                        .background(barBrush)
                                                )
                                            }
                                            Spacer(Modifier.height(6.dp))
                                            Text(
                                                text = shortDateLabel(pt.label),
                                                color = if (isSel) c.accentCyan else c.textMuted,
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                item {
                    val tCnt = ui.library.count { it.kind == ItemKind.TORRENT }
                    val uCnt = ui.library.count { it.kind == ItemKind.USENET }
                    val wCnt = ui.library.count { it.kind == ItemKind.WEBDL }
                    BoxviCard(radius = 22.dp) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text("By Source", color = c.text, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                SourceCountTile("Torrents", tCnt, c.accentCyan, Modifier.weight(1f)) { vm.popSubRoute() }
                                SourceCountTile("Usenet", uCnt, c.accentPink, Modifier.weight(1f)) { vm.popSubRoute() }
                                SourceCountTile("Web", wCnt, c.accentAmber, Modifier.weight(1f)) { vm.popSubRoute() }
                            }
                        }
                    }
                }

                item {
                    val used = ui.userStats?.airlockUsedBytes?.takeIf { it > 0 }
                        ?: ui.library.filter { it.airlocked }.sumOf { it.sizeBytes }
                    val limit = ui.userStats?.airlockLimitBytes?.takeIf { it > 0 }
                        ?: (1024L * 1024 * 1024 * 1024)
                    val pct = (used.toFloat() / limit.toFloat()).coerceIn(0f, 1f)
                    val pctInt = (pct * 100f).toInt()
                    val serverLabel = ui.speedtestServers.firstOrNull()?.name ?: "Auto"

                    BoxviCard(radius = 22.dp) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Column(
                                modifier = Modifier.fillMaxWidth().boxviPressClickable(pressedScale = 0.985f) { vm.popSubRoute() },
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Text("Airlock Storage", color = c.accentAmber, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                                    Text("${formatBytes(used)} / ${formatBytes(limit)} ($pctInt%)", color = c.textMuted, fontSize = 12.sp)
                                }
                                Box(Modifier.fillMaxWidth().height(8.dp).clip(CircleShape).background(c.surfaceHighest)) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth(pct.coerceAtLeast(if (used > 0) 0.04f else 0f))
                                            .fillMaxHeight()
                                            .clip(CircleShape)
                                            .background(
                                                if (isMono) Brush.horizontalGradient(listOf(c.primary, c.primary))
                                                else Brush.horizontalGradient(listOf(Color(0xFFF59E0B), Color(0xFFFBBF24)))
                                            )
                                    )
                                }
                            }

                            BoxviHairline()

                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text("Download Server", color = c.textMuted, fontSize = 12.sp)
                                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Text(serverLabel, color = c.text, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        ui.lastSpeedtestMbps?.let { mbps ->
                                            Text("· ${formatDecimal(mbps, 1)} MB/s", color = c.accentGreen, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                                        }
                                    }
                                }
                                Box(
                                    modifier = Modifier
                                        .boxviPressClickable(pressedScale = 0.94f) { vm.runSpeedTest() }
                                        .clip(CircleShape)
                                        .background(c.accentGreen.copy(alpha = 0.22f))
                                        .border(0.6.dp, c.accentGreen.copy(alpha = 0.36f), CircleShape)
                                        .padding(horizontal = 14.dp, vertical = 7.dp)
                                ) {
                                    Text("Test", color = c.accentGreen, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }

                // Exact Demo renderOverviewBento() vibrant gradient Bento cards!
                item {
                    val activeRss = ui.rssFeeds.count { it.status.equals("active", true) }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        BentoShortcutCard(
                            icon = Icons.Rounded.RssFeed,
                            tint = c.accentAmber,
                            title = "RSS Feeds",
                            subtitle = "$activeRss active · Auto",
                            modifier = Modifier.weight(1f)
                        ) { vm.openSubRoute(SubRoute.SettingsPage("rssTags")) }

                        BentoShortcutCard(
                            icon = Icons.Rounded.CloudUpload,
                            tint = c.accentCyan,
                            title = "Cloud Uploads",
                            subtitle = "${ui.cloudJobs.size} synced",
                            modifier = Modifier.weight(1f)
                        ) { vm.selectTab(MainTab.DOWNLOADS) }
                    }
                }
            }
        }
    }
}

@Composable
private fun BentoShortcutCard(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    tint: Color,
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val c = LocalBoxviColors.current
    val isMono = c.id == "mono-dark" || c.id == "mono-light"
    val shape = RoundedCornerShape(22.dp)
    Column(
        modifier = modifier
            .boxviPressClickable(pressedScale = 0.96f) { onClick() }
            .clip(shape)
            .background(
                if (isMono) Brush.linearGradient(listOf(c.surface, c.surface))
                else Brush.linearGradient(listOf(tint.copy(alpha = 0.16f), c.surface))
            )
            .border(0.85.dp, if (isMono) c.borderStrong else tint.copy(alpha = 0.30f), shape)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (isMono) c.surfaceHigh else tint.copy(alpha = 0.22f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, null, tint = if (isMono) c.text else tint, modifier = Modifier.size(18.dp))
            }
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = c.textMuted, modifier = Modifier.size(18.dp))
        }
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, color = c.text, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold)
            Text(subtitle, color = c.textMuted, fontSize = 11.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun RangePill(label: String, active: Boolean, onClick: () -> Unit) {
    val c = LocalBoxviColors.current
    Box(
        modifier = Modifier
            .boxviPressClickable(pressedScale = 0.94f) { onClick() }
            .clip(CircleShape)
            .background(if (active) c.accentCyan.copy(alpha = 0.22f) else Color.Transparent)
            .padding(horizontal = 12.dp, vertical = 5.dp)
    ) {
        Text(text = label, color = if (active) c.accentCyan else c.textMuted, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun VibrantKpiTile(label: String, value: String, tint: Color, modifier: Modifier = Modifier) {
    val c = LocalBoxviColors.current
    val isMono = c.id == "mono-dark" || c.id == "mono-light"
    val shape = RoundedCornerShape(20.dp)
    Column(
        modifier = modifier
            .clip(shape)
            .background(
                if (isMono) Brush.linearGradient(listOf(c.surface, c.surface))
                else Brush.linearGradient(listOf(tint.copy(alpha = 0.20f), c.surface))
            )
            .border(0.9.dp, if (isMono) c.borderStrong else tint.copy(alpha = 0.36f), shape)
            .padding(horizontal = 12.dp, vertical = 13.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Text(label, color = c.textMuted, fontSize = 11.5.sp, maxLines = 1)
        Text(value, color = if (isMono) c.text else tint, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
    }
}

@Composable
private fun SourceCountTile(label: String, count: Int, tint: Color, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val c = LocalBoxviColors.current
    val isMono = c.id == "mono-dark" || c.id == "mono-light"
    val shape = RoundedCornerShape(16.dp)
    Column(
        modifier = modifier
            .boxviPressClickable(pressedScale = 0.96f) { onClick() }
            .clip(shape)
            .background(if (isMono) c.surfaceHigh else tint.copy(alpha = 0.16f))
            .border(0.85.dp, if (isMono) c.borderStrong else tint.copy(alpha = 0.30f), shape)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(label, color = if (isMono) c.textMuted else tint.copy(alpha = 0.88f), fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
        Text(count.toString(), color = if (isMono) c.text else tint, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold)
    }
}

private fun shortDateLabel(raw: String): String {
    val s = raw.trim()
    return when {
        s.length >= 10 && s[4] == '-' && s[7] == '-' -> s.substring(5, 10)
        s.length > 6 -> s.take(6)
        else -> s.ifEmpty { "—" }
    }
}
