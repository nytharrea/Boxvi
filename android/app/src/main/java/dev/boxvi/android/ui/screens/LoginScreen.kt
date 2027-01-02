package dev.boxvi.android.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.boxvi.android.ui.components.*
import dev.boxvi.android.ui.theme.LocalBoxviColors
import dev.boxvi.android.util.copyToClipboard
import dev.boxvi.android.util.generateQrBitmap
import dev.boxvi.android.util.openCustomTab
import dev.boxvi.android.util.readClipboardText
import dev.boxvi.android.viewmodel.BoxviUiState
import dev.boxvi.android.viewmodel.BoxviViewModel
import java.util.Locale

/**
 * Approved Login screen (Design A — 1:1 with boxvi_interactive_demo.html):
 * - Exact BoxviLogoMark geometric badge + zero hero clutter badges
 * - API Key FIRST & DEFAULT | Quick Sign-In SECOND (M3E Morphing Segmented Bar)
 * - Slim custom API key input with eye + Paste pill + 3-step "Where to find it?" guide
 * - Official TorBox 6-digit Device Auth code cells (3–3 grouped) + MM:SS countdown + Connected Copy/QR/New bar
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LoginScreen(
    ui: BoxviUiState,
    vm: BoxviViewModel
) {
    val c = LocalBoxviColors.current
    val ctx = LocalContext.current
    var modeIndex by remember { mutableIntStateOf(0) } // 0 = API Key (default), 1 = Quick Sign-In
    var keyInput by remember { mutableStateOf("") }
    var showKey by remember { mutableStateOf(false) }
    var showQr by remember { mutableStateOf(false) }
    var showFindGuide by remember { mutableStateOf(false) }

    LaunchedEffect(modeIndex) {
        if (modeIndex == 1 && ui.deviceAuth == null) {
            vm.startQuickSignIn()
        } else if (modeIndex == 0) {
            vm.stopDeviceAuth()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(c.bg)
            .statusBarsPadding()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(Modifier.height(22.dp))

        BoxviLogoMark(size = 64.dp, isSplashAnchor = true)

        Spacer(Modifier.height(18.dp))

        Text(
            text = "Welcome to Boxvi",
            color = c.text,
            fontSize = 25.sp,
            fontWeight = FontWeight.ExtraBold
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = "Connect your TorBox account to get started.",
            color = c.textMuted,
            fontSize = 13.5.sp,
            textAlign = TextAlign.Center
        )

        Spacer(Modifier.height(26.dp))

        BoxviCard(
            radius = 26.dp,
            ambientGlow = c.accentCyan
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp)
            ) {
                // Exact M3E Morphing Segmented Toggle: API Key FIRST & DEFAULT | Quick Sign-In SECOND
                MorphingSegmentedBar(
                    options = listOf("API Key", "Quick Sign-In"),
                    selectedIndex = modeIndex,
                    onSelect = { modeIndex = it }
                )

                AnimatedContent(
                    targetState = modeIndex,
                    transitionSpec = { fadeIn() togetherWith fadeOut() },
                    label = "loginMode"
                ) { tab ->
                    if (tab == 0) {
                        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("TorBox API Key", color = c.textMuted, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .boxviPressClickable { showFindGuide = true }
                                        .padding(horizontal = 8.dp, vertical = 4.dp)
                                ) {
                                    Icon(Icons.Rounded.HelpOutline, null, tint = c.primary, modifier = Modifier.size(14.dp))
                                    Text(
                                        text = "Where to find it?",
                                        color = c.primary,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }

                            // Slim custom API Key input with eye toggle + Paste pill (matches demo lines 3361-3367)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(c.surfaceHigh)
                                    .border(
                                        width = 1.dp,
                                        color = if (!ui.loginError.isNullOrBlank()) c.danger else c.borderStrong,
                                        shape = RoundedCornerShape(16.dp)
                                    )
                                    .padding(start = 14.dp, end = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                                    if (keyInput.isEmpty()) {
                                        Text(
                                            text = "Paste your TorBox API key",
                                            color = c.textMuted.copy(alpha = 0.78f),
                                            fontSize = 13.sp,
                                            maxLines = 1
                                        )
                                    }
                                    BasicTextField(
                                        value = keyInput,
                                        onValueChange = { keyInput = it },
                                        singleLine = true,
                                        textStyle = TextStyle(
                                            color = c.text,
                                            fontSize = 13.5.sp,
                                            fontFamily = if (showKey) FontFamily.Monospace else FontFamily.Default,
                                            fontWeight = FontWeight.Medium
                                        ),
                                        visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
                                        cursorBrush = SolidColor(c.primary),
                                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                                        keyboardActions = KeyboardActions(onDone = { vm.signInWithApiKey(keyInput) }),
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .size(32.dp)
                                        .clip(CircleShape)
                                        .boxviPressClickable { showKey = !showKey },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = if (showKey) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                        contentDescription = "Toggle visibility",
                                        tint = c.textMuted,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .height(30.dp)
                                        .clip(CircleShape)
                                        .background(c.pillActive)
                                        .boxviPressClickable {
                                            readClipboardText(ctx)?.let { pasted ->
                                                keyInput = pasted
                                                vm.showToast("Pasted from clipboard")
                                            } ?: vm.showToast("Clipboard is empty")
                                        }
                                        .padding(horizontal = 12.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "Paste",
                                        color = c.onPillActive,
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.ExtraBold
                                    )
                                }
                            }

                            if (!ui.loginError.isNullOrBlank()) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(c.dangerBg)
                                        .border(0.85.dp, c.danger.copy(alpha = 0.36f), RoundedCornerShape(14.dp))
                                        .padding(11.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(Icons.Rounded.ErrorOutline, null, tint = c.danger, modifier = Modifier.size(17.dp))
                                    Text(ui.loginError, color = c.danger, fontSize = 12.sp)
                                }
                            }

                            Button(
                                onClick = { vm.signInWithApiKey(keyInput) },
                                enabled = !ui.loginBusy && keyInput.isNotBlank(),
                                modifier = Modifier.fillMaxWidth().height(48.dp),
                                shape = CircleShape,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = c.pillActive,
                                    contentColor = c.onPillActive
                                )
                            ) {
                                if (ui.loginBusy) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(17.dp),
                                        strokeWidth = 2.dp,
                                        color = c.onPillActive
                                    )
                                    Spacer(Modifier.width(10.dp))
                                    Text("Verifying…", fontWeight = FontWeight.ExtraBold)
                                } else {
                                    Text("Continue", fontSize = 14.sp, fontWeight = FontWeight.ExtraBold)
                                    Spacer(Modifier.width(6.dp))
                                    Icon(Icons.AutoMirrored.Rounded.ArrowForward, null, modifier = Modifier.size(17.dp))
                                }
                            }
                        }
                    } else {
                        // TAB 1: QUICK SIGN-IN (Official TorBox 6-digit Device Auth, exact demo lines 3373-3386)
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            val da = ui.deviceAuth
                            if (ui.loginBusy && da == null) {
                                Box(Modifier.padding(vertical = 18.dp), contentAlignment = Alignment.Center) {
                                    CircularProgressIndicator(color = c.primary)
                                }
                                Text("Requesting sign-in code…", color = c.textMuted, fontSize = 12.5.sp)
                            } else if (da != null) {
                                val mins = ui.deviceAuthSecondsLeft / 60
                                val secs = ui.deviceAuthSecondsLeft % 60
                                Text(
                                    text = "Approve Boxvi on ${da.shortUrl} with the 6-digit code below.",
                                    color = c.textMuted,
                                    fontSize = 12.5.sp,
                                    textAlign = TextAlign.Center,
                                    lineHeight = 18.sp
                                )

                                // Code/QR dark inset container (exact demo line 3375)
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(18.dp))
                                        .background(c.surfaceHigh)
                                        .border(0.8.dp, c.border, RoundedCornerShape(18.dp))
                                        .padding(14.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    if (showQr) {
                                        val qrBmp = remember(da.verificationUrl) {
                                            generateQrBitmap(da.verificationUrl, 440)
                                        }
                                        if (qrBmp != null) {
                                            Box(
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(16.dp))
                                                    .background(Color.White)
                                                    .padding(10.dp)
                                            ) {
                                                Image(
                                                    bitmap = qrBmp.asImageBitmap(),
                                                    contentDescription = "Sign-in QR Code",
                                                    modifier = Modifier.size(168.dp)
                                                )
                                            }
                                        }
                                    } else {
                                        val chars = da.userCode.filter { !it.isWhitespace() && it != '-' }
                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            if (chars.length == 6) {
                                                chars.take(3).forEach { ch -> CodeDigitCell(ch) }
                                                Text(
                                                    text = "–",
                                                    color = c.textMuted,
                                                    fontSize = 18.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    modifier = Modifier.padding(horizontal = 2.dp)
                                                )
                                                chars.drop(3).forEach { ch -> CodeDigitCell(ch) }
                                            } else {
                                                da.userCode.forEach { ch -> CodeDigitCell(ch) }
                                            }
                                        }
                                    }

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                                        ) {
                                            GlowingStatusDot(color = c.accentCyan, size = 6.dp, pulse = true)
                                            Text("Waiting for approval…", color = c.textMuted, fontSize = 11.5.sp)
                                        }
                                        Text(
                                            text = String.format(Locale.US, "%02d:%02d", mins, secs),
                                            color = c.text,
                                            fontSize = 12.sp,
                                            fontFamily = FontFamily.Monospace,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }

                                // 3-Segment M3E Connected Action Strip: Copy · QR · New (exact demo lines 3379-3383)
                                ConnectedButtonBar(
                                    items = listOf(
                                        ConnectedActionItem(
                                            label = "Copy",
                                            icon = Icons.Rounded.ContentCopy,
                                            onClick = {
                                                copyToClipboard(ctx, "TorBox Code", da.userCode)
                                                vm.showCopyToast("Code copied: ${da.userCode}")
                                            }
                                        ),
                                        ConnectedActionItem(
                                            label = if (showQr) "Code" else "QR",
                                            icon = Icons.Rounded.QrCode2,
                                            onClick = { showQr = !showQr }
                                        ),
                                        ConnectedActionItem(
                                            label = "New",
                                            icon = Icons.Rounded.Refresh,
                                            onClick = { vm.startQuickSignIn() }
                                        )
                                    )
                                )

                                Button(
                                    onClick = { openCustomTab(ctx, da.verificationUrl) },
                                    modifier = Modifier.fillMaxWidth().height(46.dp),
                                    shape = CircleShape,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = c.pillActive,
                                        contentColor = c.onPillActive
                                    )
                                ) {
                                    Icon(Icons.Rounded.OpenInBrowser, null, modifier = Modifier.size(17.dp))
                                    Spacer(Modifier.width(7.dp))
                                    Text("Open ${da.shortUrl}", fontWeight = FontWeight.ExtraBold)
                                }
                            } else {
                                Text(
                                    text = ui.loginError ?: "Could not load sign-in code.",
                                    color = c.danger,
                                    fontSize = 12.5.sp,
                                    textAlign = TextAlign.Center
                                )
                                Button(
                                    onClick = { vm.startQuickSignIn() },
                                    shape = CircleShape,
                                    colors = ButtonDefaults.buttonColors(containerColor = c.pillActive, contentColor = c.onPillActive)
                                ) {
                                    Text("Try Again", fontWeight = FontWeight.ExtraBold)
                                }
                            }
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(20.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text("New to TorBox?", color = c.textMuted, fontSize = 12.5.sp)
            Text(
                text = "Create an account",
                color = c.primary,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .clip(CircleShape)
                    .boxviPressClickable { openCustomTab(ctx, "https://torbox.app/subscription") }
                    .padding(horizontal = 4.dp, vertical = 2.dp)
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = "Independent GPL-3.0 app · Not affiliated with TorBox.app",
            color = c.textMuted.copy(alpha = 0.72f),
            fontSize = 11.sp,
            textAlign = TextAlign.Center
        )
    }

    if (showFindGuide) {
        ModalBottomSheet(
            onDismissRequest = { showFindGuide = false },
            containerColor = c.surface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("Where to find your API Key", color = c.text, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold)
                GuideStepRow(1, "Open torbox.app/settings and sign in to your account.")
                GuideStepRow(2, "Scroll to the API section and tap Copy API Key.")
                GuideStepRow(3, "Return to Boxvi and tap the Paste button.")
                Spacer(Modifier.height(4.dp))
                Button(
                    onClick = {
                        showFindGuide = false
                        openCustomTab(ctx, "https://torbox.app/settings")
                    },
                    modifier = Modifier.fillMaxWidth().height(46.dp),
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(containerColor = c.pillActive, contentColor = c.onPillActive)
                ) {
                    Text("Open torbox.app/settings", fontWeight = FontWeight.ExtraBold)
                }
            }
        }
    }
}

@Composable
private fun CodeDigitCell(ch: Char) {
    val c = LocalBoxviColors.current
    Box(
        modifier = Modifier
            .size(width = 38.dp, height = 46.dp)
            .clip(RoundedCornerShape(13.dp))
            .background(c.surface)
            .border(0.9.dp, c.borderStrong, RoundedCornerShape(13.dp)),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = ch.toString(),
            color = c.text,
            fontSize = 19.sp,
            fontWeight = FontWeight.ExtraBold,
            fontFamily = FontFamily.Monospace
        )
    }
}

@Composable
fun GuideStepRow(number: Int, text: String) {
    val c = LocalBoxviColors.current
    Row(
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Box(
            modifier = Modifier
                .size(24.dp)
                .clip(CircleShape)
                .background(c.primary.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center
        ) {
            Text(number.toString(), color = c.primary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        }
        Text(text, color = c.text, fontSize = 13.sp, lineHeight = 19.sp, modifier = Modifier.weight(1f))
    }
}
