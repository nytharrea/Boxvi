package dev.boxvi.android.ui.screens

import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.boxvi.android.core.AssistantAttachment
import dev.boxvi.android.core.AssistantConversationSummary
import dev.boxvi.android.ui.components.*
import dev.boxvi.android.ui.theme.LocalBoxviColors
import dev.boxvi.android.util.copyToClipboard
import dev.boxvi.android.util.formatBytes
import dev.boxvi.android.util.openCustomTab
import dev.boxvi.android.viewmodel.AiChatMessage
import dev.boxvi.android.viewmodel.BoxviViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private const val MAX_ATTACHMENT_BYTES = 8 * 1024 * 1024 // 8 MB raw -> ~10.7 MB base64 (<14 MB TorBox cap)
private const val MAX_ATTACHMENTS_PER_MSG = 5

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AiAssistantScreen(
    vm: BoxviViewModel
) {
    val c = LocalBoxviColors.current
    val isMono = c.id == "mono-dark" || c.id == "mono-light"
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    val ai by vm.aiState.collectAsStateWithLifecycle()

    var prompt by remember { mutableStateOf("") }
    var attachments by remember { mutableStateOf<List<AssistantAttachment>>(emptyList()) }
    var showHistorySheet by remember { mutableStateOf(false) }
    var showClearAllConfirm by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        vm.loadAiUsage()
        vm.loadAiConversations()
    }

    // Auto-scroll smoothly when new messages arrive or live streaming text grows
    val lastTextLen = ai.aiMessages.lastOrNull()?.text?.length ?: 0
    LaunchedEffect(ai.aiMessages.size, lastTextLen, ai.aiActiveTool) {
        if (ai.aiMessages.isNotEmpty()) {
            listState.animateScrollToItem(ai.aiMessages.lastIndex)
        }
    }

    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        if (attachments.size >= MAX_ATTACHMENTS_PER_MSG) {
            vm.showToast("Up to $MAX_ATTACHMENTS_PER_MSG files per message")
            return@rememberLauncherForActivityResult
        }
        scope.launch {
            val loaded = withContext(Dispatchers.IO) {
                runCatching {
                    val resolver = ctx.contentResolver
                    var name = "attachment"
                    resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cur ->
                        if (cur.moveToFirst()) {
                            cur.getString(0)?.takeIf { it.isNotBlank() }?.let { name = it }
                        }
                    }
                    val bytes = resolver.openInputStream(uri)?.use { it.readBytes() } ?: return@runCatching null
                    if (bytes.isEmpty()) return@runCatching null
                    if (bytes.size > MAX_ATTACHMENT_BYTES) return@runCatching "TOO_LARGE"
                    AssistantAttachment(name = name.take(240), dataBytes = bytes)
                }.getOrNull()
            }
            when (loaded) {
                is AssistantAttachment -> {
                    attachments = (attachments + loaded).take(MAX_ATTACHMENTS_PER_MSG)
                }
                "TOO_LARGE" -> vm.showToast("File exceeds 8 MB attachment limit")
                else -> vm.showToast("Could not read selected file")
            }
        }
    }

    val usageLabel = remember(ai.aiUsage) {
        val u = ai.aiUsage ?: return@remember null
        val pct = u.usedPercent.coerceIn(0.0, 100.0)
        val formatted = when {
            pct <= 0.0 -> "0%"
            pct < 10.0 -> String.format(Locale.US, "%.1f%%", pct)
            else -> String.format(Locale.US, "%.0f%%", pct)
        }
        "$formatted used"
    }

    val resetSubtitle = remember(ai.aiUsage?.resetAt) {
        formatResetTimeLabel(ai.aiUsage?.resetAt)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(c.bg)
            .imePadding()
    ) {
        // Dedicated full-screen top bar with Usage, History (30-day cloud), and New Chat
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(c.surfaceHigh)
                    .border(0.6.dp, c.border, CircleShape)
                    .boxviPressClickable { vm.popSubRoute() },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "Back",
                    tint = c.text,
                    modifier = Modifier.size(19.dp)
                )
            }

            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "TorBox AI",
                        color = c.text,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    usageLabel?.let { lbl ->
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(if (isMono) c.surfaceHigh else c.primaryContainer)
                                .border(0.6.dp, if (isMono) c.borderStrong else c.primary.copy(alpha = 0.35f), CircleShape)
                                .padding(horizontal = 8.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = lbl,
                                color = if (isMono) c.text else c.onPrimaryContainer,
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
                Text(
                    text = buildString {
                        if (ai.aiSessionTitle.isNotBlank()) append(ai.aiSessionTitle)
                        else append("Account-aware assistant")
                        if (!resetSubtitle.isNullOrBlank()) {
                            append(" · ")
                            append(resetSubtitle)
                        }
                    },
                    color = c.textMuted,
                    fontSize = 11.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            // 30-day Cloud Conversations History button
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(c.surfaceHigh)
                    .border(0.6.dp, c.border, CircleShape)
                    .boxviPressClickable {
                        vm.loadAiConversations()
                        showHistorySheet = true
                    },
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Rounded.History, "Conversations", tint = c.text, modifier = Modifier.size(18.dp))
            }

            // New Chat button
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(c.surfaceHigh)
                    .border(0.6.dp, c.border, CircleShape)
                    .boxviPressClickable {
                        vm.startNewAiChat()
                        attachments = emptyList()
                    },
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Rounded.Add, "New chat", tint = c.text, modifier = Modifier.size(19.dp))
            }
        }

        BoxviHairline()

        // Optional rate limit / error banner
        AnimatedVisibility(visible = !ai.aiErrorBanner.isNullOrBlank(), enter = fadeIn(), exit = fadeOut()) {
            ai.aiErrorBanner?.let { err ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 8.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(c.dangerBg)
                        .border(0.8.dp, c.danger.copy(alpha = 0.4f), RoundedCornerShape(14.dp))
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Rounded.ErrorOutline, null, tint = c.danger, modifier = Modifier.size(16.dp))
                    Text(
                        text = err,
                        color = c.text,
                        fontSize = 12.sp,
                        lineHeight = 16.sp,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = { vm.clearAiErrorBanner() }, modifier = Modifier.size(24.dp)) {
                        Icon(Icons.Rounded.Close, "Dismiss", tint = c.textMuted, modifier = Modifier.size(15.dp))
                    }
                }
            }
        }

        // Conversation Messages Area
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            if (ai.aiLoadingHistory && ai.aiMessages.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    BoxviExpressiveLoader(size = 44.dp)
                }
            } else if (ai.aiMessages.isEmpty()) {
                AiEmptyWelcomeState(
                    onPickPrompt = { vm.sendAiPrompt(it, attachments); attachments = emptyList() },
                    onOpenHistory = {
                        vm.loadAiConversations()
                        showHistorySheet = true
                    },
                    historyCount = ai.aiConversations.size
                )
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(ai.aiMessages, key = { it.id }) { msg ->
                        AiMessageItem(
                            msg = msg,
                            activeTool = if (msg.isStreaming) ai.aiActiveTool else null,
                            onCopy = { text ->
                                copyToClipboard(ctx, "TorBox AI Response", text)
                                vm.showCopyToast("Response copied")
                            },
                            onOpenSupport = {
                                openCustomTab(ctx, "https://torbox.app/dashboard")
                            }
                        )
                    }
                }
            }
        }

        BoxviHairline()

        // Composer area (pending attachments + input bar)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(c.surface)
                .navigationBarsPadding()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (attachments.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    attachments.forEachIndexed { idx, file ->
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .background(c.surfaceHigh)
                                .border(0.7.dp, c.borderStrong, RoundedCornerShape(12.dp))
                                .padding(start = 10.dp, end = 6.dp, top = 5.dp, bottom = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(Icons.Rounded.Description, null, tint = c.primary, modifier = Modifier.size(14.dp))
                            Text(
                                text = "${file.name.take(22)} (${formatBytes(file.dataBytes.size.toLong())})",
                                color = c.text,
                                fontSize = 11.5.sp,
                                maxLines = 1
                            )
                            Box(
                                modifier = Modifier
                                    .size(20.dp)
                                    .clip(CircleShape)
                                    .boxviPressClickable {
                                        attachments = attachments.filterIndexed { i, _ -> i != idx }
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Rounded.Close, "Remove", tint = c.textMuted, modifier = Modifier.size(13.dp))
                            }
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // File attachment button (base64 upload supported by TorBox Assistant API)
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(CircleShape)
                        .background(c.surfaceHigh)
                        .border(0.7.dp, c.borderStrong, CircleShape)
                        .boxviPressClickable(enabled = !ai.aiBusy) {
                            filePicker.launch(arrayOf("*/*"))
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AttachFile,
                        contentDescription = "Attach file",
                        tint = if (attachments.isNotEmpty()) c.primary else c.textMuted,
                        modifier = Modifier.size(19.dp)
                    )
                }

                // Multi-line composer input
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 42.dp, max = 124.dp)
                        .clip(RoundedCornerShape(21.dp))
                        .background(c.surfaceHigh)
                        .border(0.8.dp, c.borderStrong.copy(alpha = 0.72f), RoundedCornerShape(21.dp))
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    contentAlignment = Alignment.CenterStart
                ) {
                    if (prompt.isEmpty()) {
                        Text(
                            text = "Ask TorBox AI anything about your account…",
                            color = c.textMuted.copy(alpha = 0.78f),
                            fontSize = 13.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    BasicTextField(
                        value = prompt,
                        onValueChange = { if (it.length <= 16000) prompt = it },
                        textStyle = TextStyle(
                            color = c.text,
                            fontSize = 13.5.sp,
                            lineHeight = 19.sp,
                            fontWeight = FontWeight.Normal
                        ),
                        cursorBrush = SolidColor(c.primary),
                        maxLines = 4,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                val canSend = !ai.aiBusy && (prompt.isNotBlank() || attachments.isNotEmpty())
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(CircleShape)
                        .background(if (canSend) c.pillActive else c.surfaceHigh)
                        .border(
                            0.7.dp,
                            if (canSend) Color.Transparent else c.border,
                            CircleShape
                        )
                        .boxviPressClickable(enabled = canSend) {
                            val textToSend = prompt.trim().ifBlank { "Please inspect the attached file(s)." }
                            val filesToSend = attachments
                            prompt = ""
                            attachments = emptyList()
                            vm.sendAiPrompt(textToSend, filesToSend)
                        },
                    contentAlignment = Alignment.Center
                ) {
                    if (ai.aiBusy) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = c.primary
                        )
                    } else {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.Send,
                            contentDescription = "Send",
                            tint = if (canSend) c.onPillActive else c.textMuted,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    }

    // 30-day Cloud Conversations History Sheet
    if (showHistorySheet) {
        ModalBottomSheet(
            onDismissRequest = { showHistorySheet = false },
            containerColor = c.surface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text("Recent Conversations", color = c.text, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold)
                        Text("Encrypted on TorBox for 30 days", color = c.textMuted, fontSize = 11.5.sp)
                    }
                    if (ai.aiConversations.isNotEmpty()) {
                        TextButton(onClick = { showClearAllConfirm = true }) {
                            Text("Clear all", color = c.danger, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }

                if (ai.aiLoadingHistory && ai.aiConversations.isEmpty()) {
                    Box(Modifier.fillMaxWidth().padding(vertical = 28.dp), contentAlignment = Alignment.Center) {
                        BoxviExpressiveLoader(size = 38.dp)
                    }
                } else if (ai.aiConversations.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(c.surfaceHigh)
                            .padding(20.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("No saved conversations yet.", color = c.textMuted, fontSize = 13.sp)
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.heightIn(max = 420.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(ai.aiConversations, key = { it.id }) { conv ->
                            AiConversationRow(
                                conv = conv,
                                isActive = conv.id == ai.aiSessionId,
                                onOpen = {
                                    showHistorySheet = false
                                    vm.openAiConversation(conv.id)
                                },
                                onDelete = { vm.deleteAiConversation(conv.id) }
                            )
                        }
                    }
                }
            }
        }
    }

    if (showClearAllConfirm) {
        AlertDialog(
            onDismissRequest = { showClearAllConfirm = false },
            containerColor = c.surface,
            title = { Text("Delete all conversations?", color = c.text, fontWeight = FontWeight.ExtraBold) },
            text = {
                Text(
                    "This removes all saved AI chats from your TorBox account. Daily token usage persists.",
                    color = c.textMuted,
                    fontSize = 13.sp
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showClearAllConfirm = false
                        showHistorySheet = false
                        vm.deleteAllAiConversations()
                    }
                ) {
                    Text("Delete all", color = c.danger, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearAllConfirm = false }) {
                    Text("Cancel", color = c.textMuted)
                }
            }
        )
    }
}

@Composable
private fun AiEmptyWelcomeState(
    onPickPrompt: (String) -> Unit,
    onOpenHistory: () -> Unit,
    historyCount: Int
) {
    val c = LocalBoxviColors.current
    val isMono = c.id == "mono-dark" || c.id == "mono-light"
    val prompts = remember {
        listOf(
            "List my active torrents and speeds",
            "Show my largest files on TorBox",
            "Check for stuck or failed downloads",
            "Summarize my plan and 30-day usage",
            "Help me troubleshoot a download"
        )
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 22.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(c.surface)
                    .border(0.8.dp, c.border, RoundedCornerShape(22.dp))
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(13.dp))
                        .background(if (isMono) c.surfaceHigh else c.primaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        tint = if (isMono) c.text else c.primary,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Text(
                    text = "TorBox AI Assistant",
                    color = c.text,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.ExtraBold
                )
                Text(
                    text = "Inspect downloads, pause or manage torrents, attach .torrent/.nzb files, or hand off directly to TorBox support. Rate limit: 5 messages/min.",
                    color = c.textMuted,
                    fontSize = 12.5.sp,
                    lineHeight = 18.sp
                )
                if (historyCount > 0) {
                    Spacer(Modifier.height(2.dp))
                    Row(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(c.surfaceHigh)
                            .border(0.7.dp, c.borderStrong, CircleShape)
                            .boxviPressClickable(onClick = onOpenHistory)
                            .padding(horizontal = 12.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(Icons.Rounded.History, null, tint = c.primary, modifier = Modifier.size(15.dp))
                        Text(
                            text = "Resume $historyCount recent chat${if (historyCount == 1) "" else "s"}",
                            color = c.text,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }

        item {
            SectionLabel("Try asking")
        }

        items(prompts) { suggestion ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(c.surface)
                    .border(0.7.dp, c.border, RoundedCornerShape(16.dp))
                    .boxviPressClickable(pressedScale = 0.985f) { onPickPrompt(suggestion) }
                    .padding(horizontal = 14.dp, vertical = 13.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = suggestion,
                    color = c.text,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.weight(1f)
                )
                Icon(
                    imageVector = Icons.Rounded.ArrowOutward,
                    contentDescription = null,
                    tint = c.textMuted,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

@Composable
private fun AiConversationRow(
    conv: AssistantConversationSummary,
    isActive: Boolean,
    onOpen: () -> Unit,
    onDelete: () -> Unit
) {
    val c = LocalBoxviColors.current
    val dateLabel = remember(conv.updatedAt) {
        if (conv.updatedAt <= 0L) "" else runCatching {
            val instant = Instant.ofEpochSecond(conv.updatedAt)
            DateTimeFormatter.ofPattern("MMM d, HH:mm", Locale.US)
                .withZone(ZoneId.systemDefault())
                .format(instant)
        }.getOrDefault("")
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(if (isActive) c.primaryContainer else c.surfaceHigh)
            .border(
                0.8.dp,
                if (isActive) c.primary.copy(alpha = 0.45f) else c.border,
                RoundedCornerShape(16.dp)
            )
            .boxviPressClickable(pressedScale = 0.985f, onClick = onOpen)
            .padding(start = 14.dp, end = 8.dp, top = 11.dp, bottom = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(
                text = conv.title,
                color = if (isActive) c.onPrimaryContainer else c.text,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = buildString {
                        append("${conv.messageCount} msg${if (conv.messageCount == 1) "" else "s"}")
                        if (dateLabel.isNotBlank()) append(" · $dateLabel")
                    },
                    color = if (isActive) c.onPrimaryContainer.copy(alpha = 0.78f) else c.textMuted,
                    fontSize = 11.5.sp
                )
                if (!conv.supportId.isNullOrBlank()) {
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(c.surfaceHighest)
                            .padding(horizontal = 6.dp, vertical = 1.dp)
                    ) {
                        Text(
                            text = "Support",
                            color = c.primary,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
        IconButton(onClick = onDelete, modifier = Modifier.size(32.dp)) {
            Icon(
                imageVector = Icons.Rounded.DeleteOutline,
                contentDescription = "Delete conversation",
                tint = if (isActive) c.onPrimaryContainer.copy(alpha = 0.78f) else c.textMuted,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
private fun AiMessageItem(
    msg: AiChatMessage,
    activeTool: String?,
    onCopy: (String) -> Unit,
    onOpenSupport: () -> Unit
) {
    val c = LocalBoxviColors.current
    val isMono = c.id == "mono-dark" || c.id == "mono-light"
    var justCopied by remember { mutableStateOf(false) }

    LaunchedEffect(justCopied) {
        if (justCopied) {
            delay(1400)
            justCopied = false
        }
    }

    if (msg.isUser) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            if (msg.attachments.isNotEmpty()) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    modifier = Modifier.horizontalScroll(rememberScrollState())
                ) {
                    msg.attachments.forEach { fname ->
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(c.surfaceHigh)
                                .border(0.6.dp, c.borderStrong, RoundedCornerShape(10.dp))
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(Icons.Rounded.AttachFile, null, tint = c.primary, modifier = Modifier.size(12.dp))
                            Text(fname.take(26), color = c.textMuted, fontSize = 11.sp, maxLines = 1)
                        }
                    }
                }
            }
            Box(
                modifier = Modifier
                    .widthIn(max = 300.dp)
                    .clip(RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp, bottomStart = 18.dp, bottomEnd = 5.dp))
                    .background(c.primaryContainer)
                    .border(0.7.dp, c.primary.copy(alpha = 0.25f), RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp, bottomStart = 18.dp, bottomEnd = 5.dp))
                    .padding(horizontal = 14.dp, vertical = 10.dp)
            ) {
                Text(
                    text = msg.text,
                    color = c.onPrimaryContainer,
                    fontSize = 13.5.sp,
                    lineHeight = 19.sp
                )
            }
        }
    } else {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(if (msg.isError) c.dangerBg else c.surface)
                .border(
                    0.8.dp,
                    if (msg.isError) c.danger.copy(alpha = 0.4f) else c.border,
                    RoundedCornerShape(20.dp)
                )
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Header row: AI badge + active tool / tools used + Copy button
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = if (msg.isError) Icons.Rounded.ErrorOutline else Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        tint = when {
                            msg.isError -> c.danger
                            isMono -> c.text
                            else -> c.primary
                        },
                        modifier = Modifier.size(15.dp)
                    )
                    Text(
                        text = if (msg.isError) "Assistant Error" else "TorBox AI",
                        color = if (msg.isError) c.danger else c.textMuted,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                if (!msg.isStreaming && msg.text.isNotBlank()) {
                    Row(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(c.surfaceHigh)
                            .boxviPressClickable {
                                onCopy(msg.text)
                                justCopied = true
                            }
                            .padding(horizontal = 9.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = if (justCopied) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
                            contentDescription = "Copy response",
                            tint = if (justCopied) c.primary else c.textMuted,
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            text = if (justCopied) "Copied" else "Copy",
                            color = if (justCopied) c.primary else c.textMuted,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }

            // Tool pills (live running tool or completed tools)
            if (msg.toolsUsed.isNotEmpty() || !activeTool.isNullOrBlank()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    msg.toolsUsed.forEach { tool ->
                        val isRunningNow = msg.isStreaming && tool == activeTool
                        Row(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(c.surfaceHigh)
                                .border(0.6.dp, if (isRunningNow) c.primary.copy(alpha = 0.55f) else c.border, CircleShape)
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                imageVector = if (isRunningNow) Icons.Rounded.Sync else Icons.Rounded.Build,
                                contentDescription = null,
                                tint = if (isRunningNow) c.primary else c.textMuted,
                                modifier = Modifier.size(12.dp)
                            )
                            Text(
                                text = prettifyToolName(tool),
                                color = if (isRunningNow) c.text else c.textMuted,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }
            }

            // Body: full Markdown + horizontally scrollable Tables + Code Blocks
            if (msg.text.isNotBlank()) {
                SelectionContainer {
                    BoxviMarkdownContent(
                        markdown = msg.text,
                        onCopyCode = { code ->
                            onCopy(code)
                        }
                    )
                }
            } else if (msg.isStreaming) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(14.dp),
                        strokeWidth = 2.dp,
                        color = c.primary
                    )
                    Text(
                        text = activeTool?.let { "Running ${prettifyToolName(it)}…" } ?: "Thinking…",
                        color = c.textMuted,
                        fontSize = 12.5.sp
                    )
                }
            }

            // Live cursor pill while streaming text
            if (msg.isStreaming && msg.text.isNotBlank()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(11.dp),
                        strokeWidth = 1.6.dp,
                        color = c.primary
                    )
                    Text(
                        text = activeTool?.let { "Using ${prettifyToolName(it)}…" } ?: "Streaming…",
                        color = c.textMuted,
                        fontSize = 11.sp
                    )
                }
            }

            // Support handoff card when TorBox escalates conversation to human support
            if (!msg.supportId.isNullOrBlank()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(c.primaryContainer)
                        .border(0.7.dp, c.primary.copy(alpha = 0.4f), RoundedCornerShape(14.dp))
                        .boxviPressClickable(onClick = onOpenSupport)
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(Icons.Rounded.SupportAgent, null, tint = c.onPrimaryContainer, modifier = Modifier.size(20.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Transferred to TorBox Support",
                            color = c.onPrimaryContainer,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Ticket #${msg.supportId} · Open dashboard",
                            color = c.onPrimaryContainer.copy(alpha = 0.78f),
                            fontSize = 11.5.sp
                        )
                    }
                    Icon(Icons.Rounded.OpenInNew, null, tint = c.onPrimaryContainer, modifier = Modifier.size(16.dp))
                }
            }
        }
    }
}

// =============================================================================
// CLEAN MARKDOWN + HORIZONTALLY SCROLLABLE TABLE RENDERER (ZERO SCRAMBLED PIPES)
// =============================================================================

private sealed interface MdBlock {
    data class Heading(val level: Int, val text: String) : MdBlock
    data class Paragraph(val text: String) : MdBlock
    data class BulletItem(val marker: String, val text: String) : MdBlock
    data class Quote(val text: String) : MdBlock
    data class CodeBlock(val lang: String, val code: String) : MdBlock
    data class Table(val headers: List<String>, val rows: List<List<String>>) : MdBlock
    data object Divider : MdBlock
}

@Composable
private fun BoxviMarkdownContent(
    markdown: String,
    onCopyCode: (String) -> Unit
) {
    val c = LocalBoxviColors.current
    val blocks = remember(markdown) { parseMarkdownBlocks(markdown) }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        blocks.forEach { block ->
            when (block) {
                is MdBlock.Heading -> {
                    val size = when (block.level) {
                        1 -> 16.sp
                        2 -> 15.sp
                        else -> 14.sp
                    }
                    Text(
                        text = parseInlineMarkdown(block.text, c.primary, c.surfaceHighest),
                        color = c.text,
                        fontSize = size,
                        fontWeight = FontWeight.ExtraBold,
                        lineHeight = (size.value + 5f).sp,
                        modifier = Modifier.padding(top = 2.dp)
                    )
                }

                is MdBlock.Paragraph -> {
                    Text(
                        text = parseInlineMarkdown(block.text, c.primary, c.surfaceHighest),
                        color = c.text,
                        fontSize = 13.5.sp,
                        lineHeight = 20.sp
                    )
                }

                is MdBlock.BulletItem -> {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(start = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Text(
                            text = block.marker,
                            color = c.primary,
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.Bold,
                            lineHeight = 20.sp
                        )
                        Text(
                            text = parseInlineMarkdown(block.text, c.primary, c.surfaceHighest),
                            color = c.text,
                            fontSize = 13.5.sp,
                            lineHeight = 20.sp,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                is MdBlock.Quote -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(c.surfaceHigh)
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .width(3.dp)
                                .heightIn(min = 18.dp)
                                .clip(CircleShape)
                                .background(c.primary)
                        )
                        Text(
                            text = parseInlineMarkdown(block.text, c.primary, c.surfaceHighest),
                            color = c.textMuted,
                            fontSize = 13.sp,
                            lineHeight = 19.sp,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                is MdBlock.CodeBlock -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(c.surfaceHighest)
                            .border(0.7.dp, c.borderStrong, RoundedCornerShape(14.dp))
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(c.surfaceHigh)
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = block.lang.ifBlank { "code" },
                                color = c.textMuted,
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "Copy",
                                color = c.primary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .boxviPressClickable { onCopyCode(block.code) }
                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                                .padding(12.dp)
                        ) {
                            Text(
                                text = block.code,
                                color = c.text,
                                fontSize = 12.sp,
                                fontFamily = FontFamily.Monospace,
                                lineHeight = 17.sp
                            )
                        }
                    }
                }

                is MdBlock.Table -> {
                    // Clean horizontally scrollable Markdown table card — fixes scrambled "| ID | Type |" output!
                    val colCount = maxOf(block.headers.size, block.rows.maxOfOrNull { it.size } ?: 0)
                    val colWidths = remember(block) {
                        List(colCount) { ci ->
                            val maxChars = maxOf(
                                block.headers.getOrNull(ci)?.length ?: 0,
                                block.rows.maxOfOrNull { r -> r.getOrNull(ci)?.length ?: 0 } ?: 0
                            )
                            (maxChars * 7.6f + 26f).coerceIn(72f, 230f).dp
                        }
                    }
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = c.surfaceHigh,
                        border = BorderStroke(0.8.dp, c.borderStrong),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                        ) {
                            Column {
                                // Header row
                                Row(
                                    modifier = Modifier
                                        .background(c.surfaceHighest)
                                        .padding(vertical = 8.dp, horizontal = 6.dp)
                                ) {
                                    for (ci in 0 until colCount) {
                                        Text(
                                            text = parseInlineMarkdown(
                                                block.headers.getOrNull(ci).orEmpty(),
                                                c.primary,
                                                c.surface
                                            ),
                                            color = c.text,
                                            fontSize = 11.5.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            modifier = Modifier
                                                .width(colWidths[ci])
                                                .padding(horizontal = 8.dp)
                                        )
                                    }
                                }
                                // Body rows
                                block.rows.forEachIndexed { rIdx, row ->
                                    HorizontalDivider(thickness = 0.6.dp, color = c.border)
                                    Row(
                                        modifier = Modifier
                                            .background(if (rIdx % 2 == 0) c.surface else c.surfaceHigh)
                                            .padding(vertical = 8.dp, horizontal = 6.dp)
                                    ) {
                                        for (ci in 0 until colCount) {
                                            Text(
                                                text = parseInlineMarkdown(
                                                    row.getOrNull(ci).orEmpty(),
                                                    c.primary,
                                                    c.surfaceHighest
                                                ),
                                                color = c.text,
                                                fontSize = 12.sp,
                                                lineHeight = 17.sp,
                                                modifier = Modifier
                                                    .width(colWidths[ci])
                                                    .padding(horizontal = 8.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                MdBlock.Divider -> BoxviHairline(modifier = Modifier.padding(vertical = 2.dp))
            }
        }
    }
}

private fun parseMarkdownBlocks(raw: String): List<MdBlock> {
    val lines = raw.replace("\r\n", "\n").lines()
    val out = mutableListOf<MdBlock>()
    var i = 0
    val paraBuf = StringBuilder()

    fun flushPara() {
        val text = paraBuf.toString().trim()
        if (text.isNotEmpty()) out.add(MdBlock.Paragraph(text))
        paraBuf.clear()
    }

    fun splitTableRow(line: String): List<String> =
        line.trim()
            .removePrefix("|")
            .removeSuffix("|")
            .split("|")
            .map { it.trim() }

    fun isTableSeparator(line: String): Boolean {
        val t = line.trim()
        if (!t.contains("|") && !t.contains("-")) return false
        val cells = splitTableRow(t)
        return cells.isNotEmpty() && cells.all { cell ->
            val stripped = cell.replace(":", "").replace("-", "").trim()
            cell.contains("-") && stripped.isEmpty()
        }
    }

    while (i < lines.size) {
        val line = lines[i]
        val trimmed = line.trim()

        // Blank line
        if (trimmed.isEmpty()) {
            flushPara()
            i++
            continue
        }

        // Fenced code block
        if (trimmed.startsWith("```")) {
            flushPara()
            val lang = trimmed.removePrefix("```").trim()
            val codeBuf = StringBuilder()
            i++
            while (i < lines.size && !lines[i].trim().startsWith("```")) {
                if (codeBuf.isNotEmpty()) codeBuf.append('\n')
                codeBuf.append(lines[i])
                i++
            }
            if (i < lines.size) i++ // skip closing fence
            out.add(MdBlock.CodeBlock(lang, codeBuf.toString()))
            continue
        }

        // Markdown Table: header line with pipes followed by separator line `|---|---|`
        if (trimmed.contains("|") && i + 1 < lines.size && isTableSeparator(lines[i + 1])) {
            flushPara()
            val headers = splitTableRow(trimmed)
            i += 2
            val rows = mutableListOf<List<String>>()
            while (i < lines.size && lines[i].trim().contains("|") && lines[i].trim().isNotEmpty()) {
                rows.add(splitTableRow(lines[i]))
                i++
            }
            out.add(MdBlock.Table(headers, rows))
            continue
        }

        // Horizontal rule
        if (trimmed == "---" || trimmed == "***" || trimmed == "___") {
            flushPara()
            out.add(MdBlock.Divider)
            i++
            continue
        }

        // Headings
        val headingMatch = Regex("^(#{1,4})\\s+(.+)$").find(trimmed)
        if (headingMatch != null) {
            flushPara()
            out.add(MdBlock.Heading(headingMatch.groupValues[1].length, headingMatch.groupValues[2].trim()))
            i++
            continue
        }

        // Blockquote
        if (trimmed.startsWith("> ")) {
            flushPara()
            out.add(MdBlock.Quote(trimmed.removePrefix("> ").trim()))
            i++
            continue
        }

        // Unordered list
        val ulMatch = Regex("^[-*•]\\s+(.+)$").find(trimmed)
        if (ulMatch != null) {
            flushPara()
            out.add(MdBlock.BulletItem("•", ulMatch.groupValues[1].trim()))
            i++
            continue
        }

        // Ordered list
        val olMatch = Regex("^(\\d+\\.)\\s+(.+)$").find(trimmed)
        if (olMatch != null) {
            flushPara()
            out.add(MdBlock.BulletItem(olMatch.groupValues[1], olMatch.groupValues[2].trim()))
            i++
            continue
        }

        // Normal paragraph text
        if (paraBuf.isNotEmpty()) paraBuf.append('\n')
        paraBuf.append(trimmed)
        i++
    }

    flushPara()
    return out
}

private fun parseInlineMarkdown(
    text: String,
    accentColor: Color,
    codeBg: Color
): AnnotatedString = buildAnnotatedString {
    var i = 0
    val n = text.length
    while (i < n) {
        // Bold **text**
        if (i + 1 < n && text[i] == '*' && text[i + 1] == '*') {
            val end = text.indexOf("**", i + 2)
            if (end > i + 2) {
                pushStyle(SpanStyle(fontWeight = FontWeight.ExtraBold))
                append(text.substring(i + 2, end))
                pop()
                i = end + 2
                continue
            }
        }
        // Inline code `text`
        if (text[i] == '`') {
            val end = text.indexOf('`', i + 1)
            if (end > i + 1) {
                pushStyle(
                    SpanStyle(
                        fontFamily = FontFamily.Monospace,
                        background = codeBg,
                        color = accentColor,
                        fontSize = 12.sp
                    )
                )
                append(" ${text.substring(i + 1, end)} ")
                pop()
                i = end + 1
                continue
            }
        }
        // Italic *text*
        if (text[i] == '*' && (i + 1 < n && text[i + 1] != ' ')) {
            val end = text.indexOf('*', i + 1)
            if (end > i + 1) {
                pushStyle(SpanStyle(fontStyle = FontStyle.Italic))
                append(text.substring(i + 1, end))
                pop()
                i = end + 1
                continue
            }
        }
        // Markdown link [label](url) -> render clean accented label
        if (text[i] == '[') {
            val closeBracket = text.indexOf(']', i + 1)
            if (closeBracket > i + 1 && closeBracket + 1 < n && text[closeBracket + 1] == '(') {
                val closeParen = text.indexOf(')', closeBracket + 2)
                if (closeParen > closeBracket + 2) {
                    pushStyle(SpanStyle(color = accentColor, fontWeight = FontWeight.SemiBold))
                    append(text.substring(i + 1, closeBracket))
                    pop()
                    i = closeParen + 1
                    continue
                }
            }
        }
        append(text[i])
        i++
    }
}

private fun prettifyToolName(raw: String): String =
    raw.replace("_", " ")
        .trim()
        .replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.US) else it.toString() }

private fun formatResetTimeLabel(iso: String?): String? {
    if (iso.isNullOrBlank()) return null
    return runCatching {
        val instant = Instant.parse(iso)
        val mins = java.time.Duration.between(Instant.now(), instant).toMinutes()
        when {
            mins <= 0 -> "Resets soon"
            mins < 60 -> "Resets in ${mins}m"
            else -> {
                val h = mins / 60
                val m = mins % 60
                if (m > 0) "Resets in ${h}h ${m}m" else "Resets in ${h}h"
            }
        }
    }.getOrNull()
}
