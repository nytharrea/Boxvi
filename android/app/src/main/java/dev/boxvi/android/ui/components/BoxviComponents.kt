package dev.boxvi.android.ui.components

import android.provider.Settings
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.material3.pulltorefresh.PullToRefreshState
import androidx.compose.material3.pulltorefresh.pullToRefresh
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import dev.boxvi.android.core.ItemKind
import dev.boxvi.android.ui.theme.LocalBoxviColors
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

/**
 * Global haptic toggle fed from AppPrefs.hapticsEnabled in MainActivity.
 */
val LocalBoxviHapticsEnabled = staticCompositionLocalOf { true }

/**
 * Tactile M3 Expressive press modifier: bounded Material 3 ripple + spring scale dip + luminance feedback + haptics.
 */
fun Modifier.boxviPressClickable(
    enabled: Boolean = true,
    haptic: Boolean = true,
    pressedScale: Float = 0.955f,
    clipShape: Shape? = null,
    onClick: () -> Unit
): Modifier = composed {
    val c = LocalBoxviColors.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) pressedScale else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "pressScale"
    )
    val pressAlpha by animateFloatAsState(
        targetValue = if (pressed && enabled) 0.86f else 1f,
        animationSpec = tween(durationMillis = 80),
        label = "pressAlpha"
    )
    val hapticsOn = LocalBoxviHapticsEnabled.current
    val hapticFeedback = LocalHapticFeedback.current
    val rippleCol = if (c.isLight) Color(0xFF0F172A) else Color.White
    this
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
            alpha = pressAlpha
        }
        .then(if (clipShape != null) Modifier.clip(clipShape) else Modifier)
        .clickable(
            interactionSource = interaction,
            indication = ripple(bounded = true, color = rippleCol),
            enabled = enabled
        ) {
            if (haptic && hapticsOn) {
                hapticFeedback.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            }
            onClick()
        }
}

/**
 * Reusable pill button with crisp 1.2s `✓ Copied` confirmation transition.
 */
@Composable
fun BoxviCopyPill(
    label: String,
    copiedLabel: String = "Copied",
    icon: ImageVector = Icons.Rounded.ContentCopy,
    modifier: Modifier = Modifier,
    onCopy: () -> Unit
) {
    val c = LocalBoxviColors.current
    var copied by remember { mutableStateOf(false) }
    LaunchedEffect(copied) {
        if (copied) {
            delay(1250)
            copied = false
        }
    }
    val bg by animateColorAsState(
        targetValue = if (copied) c.accentGreen.copy(alpha = 0.18f) else c.surfaceHigh,
        animationSpec = tween(160),
        label = "copyPillBg"
    )
    val border by animateColorAsState(
        targetValue = if (copied) c.accentGreen.copy(alpha = 0.45f) else c.border,
        animationSpec = tween(160),
        label = "copyPillBorder"
    )
    val fg by animateColorAsState(
        targetValue = if (copied) c.accentGreen else c.text,
        animationSpec = tween(160),
        label = "copyPillFg"
    )
    Row(
        modifier = modifier
            .clip(CircleShape)
            .background(bg)
            .border(0.8.dp, border, CircleShape)
            .boxviPressClickable(clipShape = CircleShape) {
                copied = true
                onCopy()
            }
            .padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Icon(
            imageVector = if (copied) Icons.Rounded.Check else icon,
            contentDescription = label,
            tint = fg,
            modifier = Modifier.size(14.dp)
        )
        Text(
            text = if (copied) copiedLabel else label,
            color = fg,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1
        )
    }
}

/**
 * Ultra-crisp 0.6dp glass hairline (replaces heavy 1dp Material HorizontalDivider on high-DPI phones).
 */
@Composable
fun BoxviHairline(
    color: Color? = null,
    modifier: Modifier = Modifier
) {
    val c = LocalBoxviColors.current
    HorizontalDivider(
        modifier = modifier,
        thickness = 0.6.dp,
        color = color ?: c.border
    )
}

/**
 * True neon glowing status dot with soft radial bloom halo & gentle breathing pulse (Live, Cached, Online).
 */
@Composable
fun GlowingStatusDot(
    color: Color,
    size: Dp = 7.dp,
    pulse: Boolean = false
) {
    val inf = rememberInfiniteTransition(label = "dotPulse")
    val glowAlpha by if (pulse) {
        inf.animateFloat(
            initialValue = 0.28f,
            targetValue = 0.62f,
            animationSpec = infiniteRepeatable(
                animation = tween(1400, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "dotGlowAlpha"
        )
    } else {
        remember { androidx.compose.runtime.mutableFloatStateOf(0.42f) }
    }

    Canvas(modifier = Modifier.size(size * 2.1f)) {
        val center = Offset(this.size.width / 2f, this.size.height / 2f)
        val dotR = size.toPx() / 2f
        // Radial neon bloom
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(color.copy(alpha = glowAlpha), Color.Transparent),
                center = center,
                radius = dotR * 2.25f
            ),
            radius = dotR * 2.25f,
            center = center
        )
        // Luminous core
        drawCircle(
            color = color,
            radius = dotR,
            center = center
        )
    }
}

/**
 * Process-cold-start anchor coordinator connecting Android 12-16's SplashScreen handoff
 * directly to the live [BoxviLogoMark] in HomeScreen (32dp) or LoginScreen (64dp).
 * State changes are read only inside DrawScope / graphicsLayer to keep 120 Hz flight at zero recompositions.
 */
@Stable
class BoxviSplashAnchorState {
    var centerX by mutableFloatStateOf(0f)
        private set
    var centerY by mutableFloatStateOf(0f)
        private set
    var sizePx by mutableFloatStateOf(0f)
        private set
    var hasMeasured by mutableStateOf(false)
        private set
    var hideAnchor by mutableStateOf(false)
    var revealProgress by mutableFloatStateOf(1f)

    fun report(cx: Float, cy: Float, widthPx: Float) {
        if (widthPx > 1f) {
            centerX = cx
            centerY = cy
            sizePx = widthPx
            hasMeasured = true
        }
    }
}

val LocalBoxviSplashAnchor = staticCompositionLocalOf<BoxviSplashAnchorState?> { null }

/**
 * Shared vector Ticket Mark geometry used by [BoxviLogoMark] and [TicketFlightSplashOverlay]
 * (pixel-matched 1:1 with res/drawable/ic_splash_ticket.xml).
 * Uses boolean Path cutouts so semicircular notches, carved Play emblem, and barcode ticks remain
 * genuinely transparent while flying over live content.
 */
private fun DrawScope.drawTicketMarkGlyph(
    topLeft: Offset,
    boxSizePx: Float,
    bodyCol: Color,
    stubStartCol: Color,
    stubEndCol: Color,
    alpha: Float = 1f
) {
    if (boxSizePx <= 1f || alpha <= 0.005f) return
    val s = boxSizePx / 108f
    val ox = topLeft.x
    val oy = topLeft.y
    val tx = ox + 14f * s
    val ty = oy + 26f * s
    val tw = 80f * s
    val th = 56f * s
    val rx = 14f * s
    val perfX = ox + 66.5f * s
    val seamHalf = 1.2f * s
    val notchR = 8.4f * s
    val midY = oy + 54f * s

    val leftBase = Path().apply {
        addRoundRect(
            RoundRect(
                left = tx,
                top = ty,
                right = perfX - seamHalf,
                bottom = ty + th,
                topLeftCornerRadius = CornerRadius(rx, rx),
                bottomLeftCornerRadius = CornerRadius(rx, rx)
            )
        )
    }
    val leftCutouts = Path().apply {
        addOval(
            Rect(
                left = tx - notchR,
                top = midY - notchR,
                right = tx + notchR,
                bottom = midY + notchR
            )
        )
        moveTo(ox + 35.5f * s, oy + 43.5f * s)
        lineTo(ox + 55.5f * s, oy + 54f * s)
        lineTo(ox + 35.5f * s, oy + 64.5f * s)
        close()
    }
    val leftFinal = Path.combine(PathOperation.Difference, leftBase, leftCutouts)
    drawPath(path = leftFinal, color = bodyCol, alpha = alpha)

    val rightBase = Path().apply {
        addRoundRect(
            RoundRect(
                left = perfX + seamHalf,
                top = ty,
                right = tx + tw,
                bottom = ty + th,
                topRightCornerRadius = CornerRadius(rx, rx),
                bottomRightCornerRadius = CornerRadius(rx, rx)
            )
        )
    }
    val rightCutouts = Path().apply {
        addOval(
            Rect(
                left = tx + tw - notchR,
                top = midY - notchR,
                right = tx + tw + notchR,
                bottom = midY + notchR
            )
        )
        addRoundRect(
            RoundRect(
                left = ox + 73.5f * s,
                top = oy + 39.5f * s,
                right = ox + 76.3f * s,
                bottom = oy + 68.5f * s,
                cornerRadius = CornerRadius(1.4f * s, 1.4f * s)
            )
        )
        addRoundRect(
            RoundRect(
                left = ox + 79.2f * s,
                top = oy + 42.5f * s,
                right = ox + 83.2f * s,
                bottom = oy + 65.5f * s,
                cornerRadius = CornerRadius(1.6f * s, 1.6f * s)
            )
        )
    }
    val rightFinal = Path.combine(PathOperation.Difference, rightBase, rightCutouts)
    val stubBrush = Brush.linearGradient(
        colors = listOf(stubStartCol, stubEndCol),
        start = Offset(perfX + seamHalf, ty),
        end = Offset(tx + tw, ty + th)
    )
    drawPath(path = rightFinal, brush = stubBrush, alpha = alpha)
}

/**
 * Boxvi signature Ticket Mark brand badge (matches ic_launcher_foreground.xml & ic_splash_ticket.xml):
 * AMOLED deep card with perforated Ticket Mark, carved Play emblem, and Cyan -> Violet stub.
 * Automatically adapts to crisp Black & White under Monochrome themes.
 */
@Composable
fun BoxviLogoMark(
    size: Dp = 32.dp,
    isSplashAnchor: Boolean = false
) {
    val c = LocalBoxviColors.current
    val anchor = if (isSplashAnchor) LocalBoxviSplashAnchor.current else null
    val isMonoLight = c.id == "mono-light"
    val isMonoDark = c.id == "mono-dark"
    val shape = RoundedCornerShape(size * 0.32f)
    val bgBrush = when {
        isMonoLight -> Brush.linearGradient(listOf(Color(0xFFFFFFFF), Color(0xFFF1F3F7)))
        isMonoDark -> Brush.linearGradient(listOf(Color(0xFF0A0A0C), Color(0xFF16161A)))
        else -> Brush.linearGradient(listOf(Color(0xFF060912), Color(0xFF11192A)))
    }
    val bodyCol = if (isMonoLight) Color(0xFF0B0D12) else Color(0xFFF8FAFC)
    val stubStartCol = when {
        isMonoLight -> Color(0xFF3F3F46)
        isMonoDark -> Color(0xFFD4D4D8)
        else -> Color(0xFF38BDF8)
    }
    val stubEndCol = when {
        isMonoLight -> Color(0xFF18181B)
        isMonoDark -> Color(0xFFA1A1AA)
        else -> Color(0xFFA855F7)
    }
    val borderCol = if (isMonoLight) Color(0x28000000) else Color(0x36FFFFFF)

    Box(
        modifier = Modifier
            .size(size)
            .then(
                if (isSplashAnchor && anchor != null) {
                    Modifier
                        .onGloballyPositioned { coords ->
                            val b = coords.boundsInRoot()
                            anchor.report(b.center.x, b.center.y, b.width)
                        }
                        .graphicsLayer {
                            alpha = if (anchor.hideAnchor) 0f else 1f
                        }
                } else {
                    Modifier
                }
            )
            .clip(shape)
            .background(bgBrush)
            .border(0.75.dp, borderCol, shape),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawTicketMarkGlyph(
                topLeft = Offset.Zero,
                boxSizePx = this.size.minDimension,
                bodyCol = bodyCol,
                stubStartCol = stubStartCol,
                stubEndCol = stubEndCol
            )
        }
    }
}

/**
 * Cold-start "Ticket Flight" launch animation (440 ms, 120 Hz):
 * Receives the centered 118.8dp Ticket Mark from Android 12-16's SplashScreen API with zero jump
 * and flies it on a spring-eased curved arc directly into the active [BoxviLogoMark] anchor.
 * Respects system ANIMATOR_DURATION_SCALE == 0 with a 160 ms fade.
 */
@Composable
fun TicketFlightSplashOverlay(
    readyToFly: Boolean,
    anchor: BoxviSplashAnchorState,
    onFinished: () -> Unit,
    modifier: Modifier = Modifier
) {
    val c = LocalBoxviColors.current
    val context = LocalContext.current
    val isReducedMotion = remember(context) {
        runCatching {
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f
            ) <= 0.01f
        }.getOrDefault(false)
    }

    var overlayOriginX by remember { mutableFloatStateOf(0f) }
    var overlayOriginY by remember { mutableFloatStateOf(0f) }
    var phaseT by remember { mutableFloatStateOf(0f) }

    DisposableEffect(anchor) {
        anchor.hideAnchor = !isReducedMotion
        anchor.revealProgress = 0f
        onDispose {
            anchor.hideAnchor = false
            anchor.revealProgress = 1f
        }
    }

    LaunchedEffect(readyToFly, isReducedMotion) {
        if (!readyToFly) {
            phaseT = 0f
            anchor.hideAnchor = !isReducedMotion
            anchor.revealProgress = 0f
            return@LaunchedEffect
        }

        // Wait up to 120ms (typically 1 frame) for HomeScreen / LoginScreen BoxviLogoMark to report its exact coordinates
        if (!isReducedMotion && !anchor.hasMeasured) {
            var waitStartNs = 0L
            while (!anchor.hasMeasured) {
                val nowNs = withFrameNanos { it }
                if (waitStartNs == 0L) waitStartNs = nowNs
                if ((nowNs - waitStartNs) / 1_000_000L >= 120L) break
            }
        }

        val totalMs = if (isReducedMotion) 160f else 440f
        if (isReducedMotion) {
            anchor.hideAnchor = false
        }
        var startNs = 0L
        while (true) {
            val frameNs = withFrameNanos { it }
            if (startNs == 0L) startNs = frameNs
            val elapsedMs = (frameNs - startNs) / 1_000_000f
            val t = (elapsedMs / totalMs).coerceIn(0f, 1f)
            phaseT = t
            if (isReducedMotion) {
                anchor.revealProgress = 1f - (1f - t).pow(3)
            } else {
                anchor.hideAnchor = t < 0.85f
                val revRaw = ((t - 0.26f) / 0.74f).coerceIn(0f, 1f)
                anchor.revealProgress = 1f - (1f - revRaw).pow(3)
            }
            if (t >= 1f) break
        }
        anchor.hideAnchor = false
        anchor.revealProgress = 1f
        onFinished()
    }

    val isMonoLight = c.id == "mono-light"
    val isMonoDark = c.id == "mono-dark"
    val targetBodyCol = if (isMonoLight) Color(0xFF0B0D12) else Color(0xFFF8FAFC)
    val targetStubStart = when {
        isMonoLight -> Color(0xFF3F3F46)
        isMonoDark -> Color(0xFFD4D4D8)
        else -> Color(0xFF38BDF8)
    }
    val targetStubEnd = when {
        isMonoLight -> Color(0xFF18181B)
        isMonoDark -> Color(0xFFA1A1AA)
        else -> Color(0xFFA855F7)
    }
    val badgeBgStart = when {
        isMonoLight -> Color(0xFFFFFFFF)
        isMonoDark -> Color(0xFF0A0A0C)
        else -> Color(0xFF060912)
    }
    val badgeBgEnd = when {
        isMonoLight -> Color(0xFFF1F3F7)
        isMonoDark -> Color(0xFF16161A)
        else -> Color(0xFF11192A)
    }
    val badgeBorderCol = if (isMonoLight) Color(0x28000000) else Color(0x36FFFFFF)

    Canvas(
        modifier = modifier
            .fillMaxSize()
            .onGloballyPositioned { coords ->
                val pos = coords.positionInRoot()
                overlayOriginX = pos.x
                overlayOriginY = pos.y
            }
    ) {
        val w = size.width
        val h = size.height
        val cx = w / 2f
        val cy = h / 2f
        val startSizePx = 118.8.dp.toPx()
        val t = phaseT

        if (isReducedMotion) {
            val fadeOut = (1f - t).pow(3)
            if (fadeOut > 0.005f) {
                drawRect(color = Color.Black, alpha = fadeOut)
                val topLeft = Offset(cx - startSizePx / 2f, cy - startSizePx / 2f)
                drawTicketMarkGlyph(
                    topLeft = topLeft,
                    boxSizePx = startSizePx,
                    bodyCol = Color(0xFFF8FAFC),
                    stubStartCol = Color(0xFF38BDF8),
                    stubEndCol = Color(0xFFA855F7),
                    alpha = fadeOut
                )
            }
            return@Canvas
        }

        val flyRaw = ((t - 0.08f) / 0.78f).coerceIn(0f, 1f)
        val flyP = 1f - (1f - flyRaw).pow(4) // easeOutQuart spring deceleration
        val bgRaw = ((t - 0.18f) / 0.50f).coerceIn(0f, 1f)
        val bgFade = (1f - bgRaw).pow(3)

        if (bgFade > 0.005f) {
            drawRect(color = Color.Black, alpha = bgFade)
        }

        if (t < 0.94f) {
            val targetX = if (anchor.hasMeasured) anchor.centerX - overlayOriginX else 32.dp.toPx()
            val targetY = if (anchor.hasMeasured) anchor.centerY - overlayOriginY else 64.dp.toPx()
            val targetSizePx = if (anchor.hasMeasured && anchor.sizePx > 1f) anchor.sizePx else 32.dp.toPx()

            val horizDir = ((cx - targetX) / (w * 0.35f).coerceAtLeast(1f)).coerceIn(-1f, 1f)
            val arcOffset = sin(flyP * PI).toFloat() * (-24.dp.toPx()) * horizDir
            val curX = cx + (targetX - cx) * flyP + arcOffset
            val curY = cy + (targetY - cy) * flyP
            val curSize = startSizePx + (targetSizePx - startSizePx) * flyP
            val topLeft = Offset(curX - curSize / 2f, curY - curSize / 2f)

            val badgeFade = ((flyP - 0.15f) / 0.55f).coerceIn(0f, 1f)
            val finalCrossfade = 1f - ((t - 0.85f) / 0.08f).coerceIn(0f, 1f)

            if (badgeFade > 0.005f && finalCrossfade > 0.005f) {
                val badgeAlpha = badgeFade * finalCrossfade
                val cr = curSize * 0.32f
                val badgeBgBrush = Brush.linearGradient(
                    colors = listOf(badgeBgStart, badgeBgEnd),
                    start = topLeft,
                    end = Offset(topLeft.x + curSize, topLeft.y + curSize)
                )
                drawRoundRect(
                    brush = badgeBgBrush,
                    topLeft = topLeft,
                    size = Size(curSize, curSize),
                    cornerRadius = CornerRadius(cr, cr),
                    alpha = badgeAlpha
                )
                drawRoundRect(
                    color = badgeBorderCol,
                    topLeft = topLeft,
                    size = Size(curSize, curSize),
                    cornerRadius = CornerRadius(cr, cr),
                    style = Stroke(width = 0.75.dp.toPx()),
                    alpha = badgeAlpha
                )
            }

            if (finalCrossfade > 0.005f) {
                val curBody = lerp(Color(0xFFF8FAFC), targetBodyCol, flyP)
                val curStubStart = lerp(Color(0xFF38BDF8), targetStubStart, flyP)
                val curStubEnd = lerp(Color(0xFFA855F7), targetStubEnd, flyP)
                drawTicketMarkGlyph(
                    topLeft = topLeft,
                    boxSizePx = curSize,
                    bodyCol = curBody,
                    stubStartCol = curStubStart,
                    stubEndCol = curStubEnd,
                    alpha = finalCrossfade
                )
            }
        }
    }
}

/**
 * Exact slim single-line search bar from boxvi_interactive_demo.html (42dp height, zero OutlinedTextField bloat!).
 */
@Composable
fun BoxviSearchBar(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    shape: Shape = CircleShape,
    bgColor: Color? = null,
    modifier: Modifier = Modifier
) {
    val c = LocalBoxviColors.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(42.dp)
            .clip(shape)
            .background(bgColor ?: c.surfaceHigh)
            .border(0.8.dp, c.borderStrong.copy(alpha = 0.72f), shape)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(9.dp)
    ) {
        Icon(
            imageVector = Icons.Rounded.Search,
            contentDescription = null,
            tint = c.textMuted.copy(alpha = 0.76f),
            modifier = Modifier.size(17.dp)
        )
        Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            if (value.isEmpty()) {
                Text(
                    text = placeholder,
                    color = c.textMuted.copy(alpha = 0.80f),
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                textStyle = TextStyle(
                    color = c.text,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium
                ),
                cursorBrush = SolidColor(c.primary),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions.Default,
                modifier = Modifier.fillMaxWidth()
            )
        }
        if (value.isNotEmpty()) {
            Box(
                modifier = Modifier
                    .size(22.dp)
                    .clip(CircleShape)
                    .background(c.surfaceHighest)
                    .boxviPressClickable { onValueChange("") },
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Rounded.Close, "Clear", tint = c.textMuted, modifier = Modifier.size(13.dp))
            }
        }
    }
}

/**
 * OLED-calibrated dual radial-glow Hero surface matching boxvi_interactive_demo.html:
 * rich top-right cyan spotlight + bottom-left pink-purple aura + delicate top specular glass rim!
 */
@Composable
fun RadialHeroCard(
    borderColor: Color,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    content: @Composable () -> Unit
) {
    val c = LocalBoxviColors.current
    val isMono = c.id == "mono-dark" || c.id == "mono-light"
    val shape = RoundedCornerShape(26.dp)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .then(if (onClick != null) Modifier.boxviPressClickable(pressedScale = 0.985f, onClick = onClick) else Modifier)
            .background(c.surface)
            .drawBehind {
                if (!isMono) {
                    drawRect(
                        brush = Brush.radialGradient(
                            colorStops = arrayOf(
                                0.0f to c.accentCyan.copy(alpha = 0.25f),
                                0.45f to c.accentCyan.copy(alpha = 0.09f),
                                1.0f to Color.Transparent
                            ),
                            center = Offset(size.width * 0.88f, size.height * 0.16f),
                            radius = size.width * 0.72f
                        )
                    )
                    drawRect(
                        brush = Brush.radialGradient(
                            colorStops = arrayOf(
                                0.0f to c.accentPink.copy(alpha = 0.19f),
                                0.48f to c.accentPurple.copy(alpha = 0.07f),
                                1.0f to Color.Transparent
                            ),
                            center = Offset(size.width * 0.12f, size.height * 0.88f),
                            radius = size.width * 0.70f
                        )
                    )
                }
                // Delicate top glass specular rim
                drawLine(
                    brush = Brush.horizontalGradient(
                        listOf(
                            Color.Transparent,
                            Color.White.copy(alpha = if (c.isLight) 0.35f else 0.15f),
                            Color.Transparent
                        )
                    ),
                    start = Offset(size.width * 0.12f, 1f),
                    end = Offset(size.width * 0.88f, 1f),
                    strokeWidth = 1.dp.toPx()
                )
            }
            .border(1.dp, if (isMono) c.borderStrong else borderColor, shape)
    ) {
        content()
    }
}

/**
 * Exact compact side-by-side Bézier speed waveform (144dp x 58dp) matching renderSpeedGraph() in demo:
 * 3-stop horizontal gradient stroke (#38BDF8 -> #818CF8 -> #E879F9), dashed subtle gridlines,
 * neon glow stroke, layered area fill, and live breathing motion even at 0.0 MB/s!
 */
@Composable
fun CompactSpeedGraph(
    downHistory: List<Float>,
    upHistory: List<Float> = emptyList(),
    downColor: Color = Color(0xFF38BDF8),
    upColor: Color = Color(0xFF34D399),
    modifier: Modifier = Modifier
) {
    val c = LocalBoxviColors.current
    val isMono = c.id == "mono-dark" || c.id == "mono-light"

    Canvas(modifier = modifier.width(142.dp).height(56.dp)) {
        val w = size.width
        val h = size.height
        val padY = 6.dp.toPx()

        val dash = PathEffect.dashPathEffect(floatArrayOf(6f, 6f), 0f)
        drawLine(
            color = c.border,
            start = Offset(0f, h * 0.32f),
            end = Offset(w, h * 0.32f),
            strokeWidth = 0.8.dp.toPx(),
            pathEffect = dash
        )
        drawLine(
            color = c.border,
            start = Offset(0f, h * 0.68f),
            end = Offset(w, h * 0.68f),
            strokeWidth = 0.8.dp.toPx(),
            pathEffect = dash
        )

        val maxVal = (downHistory + upHistory).maxOrNull()?.coerceAtLeast(1f) ?: 1f

        val dnStrokeBrush = if (isMono) {
            Brush.horizontalGradient(listOf(c.primary, c.primary.copy(alpha = 0.7f)))
        } else {
            Brush.horizontalGradient(listOf(Color(0xFF38BDF8), Color(0xFF818CF8), Color(0xFFE879F9)))
        }
        val upStrokeBrush = if (isMono) {
            Brush.horizontalGradient(listOf(c.textMuted, c.textMuted))
        } else {
            Brush.horizontalGradient(listOf(Color(0xFF10B981), Color(0xFF2DD4BF)))
        }

        fun drawCurve(
            values: List<Float>,
            strokeBrush: Brush,
            glowCol: Color,
            areaTopAlpha: Float,
            yTop: Float,
            yBottom: Float
        ) {
            if (values.size < 2) return
            val seriesZero = values.all { it <= 0.01f }
            if (seriesZero) {
                // Static flat baseline when idle (zero movement when speed is 0.0 MB/s)
                val baseY = yBottom - 2.dp.toPx()
                drawLine(
                    color = glowCol.copy(alpha = 0.30f),
                    start = Offset(0f, baseY),
                    end = Offset(w, baseY),
                    strokeWidth = 1.6.dp.toPx(),
                    cap = StrokeCap.Round
                )
                return
            }

            val stepX = w / (values.size - 1)
            val pts = values.mapIndexed { idx, v ->
                val x = idx * stepX
                val y = yBottom - ((v.coerceAtLeast(0f) / maxVal) * (yBottom - yTop))
                Offset(x, y)
            }
            val line = Path().apply {
                moveTo(pts.first().x, pts.first().y)
                for (i in 1 until pts.size) {
                    val prev = pts[i - 1]
                    val curr = pts[i]
                    val midX = (prev.x + curr.x) / 2f
                    cubicTo(midX, prev.y, midX, curr.y, curr.x, curr.y)
                }
            }
            val area = Path().apply {
                addPath(line)
                lineTo(pts.last().x, h)
                lineTo(pts.first().x, h)
                close()
            }
            drawPath(
                path = area,
                brush = Brush.verticalGradient(
                    colorStops = arrayOf(
                        0.0f to glowCol.copy(alpha = areaTopAlpha),
                        0.6f to glowCol.copy(alpha = areaTopAlpha * 0.35f),
                        1.0f to Color.Transparent
                    ),
                    startY = yTop,
                    endY = h
                )
            )
            // Soft neon glow stroke
            drawPath(
                path = line,
                color = glowCol.copy(alpha = 0.32f),
                style = Stroke(width = 5.5.dp.toPx(), cap = StrokeCap.Round)
            )
            // Sharp luminous foreground stroke
            drawPath(
                path = line,
                brush = strokeBrush,
                style = Stroke(width = 2.3.dp.toPx(), cap = StrokeCap.Round)
            )
        }

        if (upHistory.size >= 2) {
            drawCurve(upHistory, upStrokeBrush, upColor, 0.28f, h * 0.52f, h - 3.dp.toPx())
            drawCurve(downHistory, dnStrokeBrush, downColor, 0.42f, padY, h * 0.68f)
        } else {
            drawCurve(downHistory, dnStrokeBrush, downColor, 0.42f, padY, h - 4.dp.toPx())
        }
    }
}

/**
 * Exact 24-segment glowing color-shifting LED progress bar:
 * 0% #FB923C orange -> 25% #FACC15 amber -> 50% #00C6FF cyan -> 78% #2DD4BF teal -> 100% #22C55E emerald.
 */
fun ledProgressColor(progress01: Float, isPaused: Boolean): Color {
    if (isPaused) return Color(0xFF64748B)
    val p = progress01.coerceIn(0f, 1f)
    val c0 = Color(0xFFFB923C)
    val c25 = Color(0xFFFACC15)
    val c50 = Color(0xFF00C6FF)
    val c78 = Color(0xFF2DD4BF)
    val c100 = Color(0xFF22C55E)
    return when {
        p < 0.25f -> lerp(c0, c25, p / 0.25f)
        p < 0.50f -> lerp(c25, c50, (p - 0.25f) / 0.25f)
        p < 0.78f -> lerp(c50, c78, (p - 0.50f) / 0.28f)
        else -> lerp(c78, c100, (p - 0.78f) / 0.22f)
    }
}

@Composable
fun LedProgressBar(
    progress: Float,
    isPaused: Boolean = false,
    modifier: Modifier = Modifier
) {
    val c = LocalBoxviColors.current
    val p = progress.coerceIn(0f, 1f)
    val activeColor = ledProgressColor(p, isPaused)
    val segCount = 24
    val litCount = (p * segCount).toInt().coerceIn(if (p > 0.01f) 1 else 0, segCount)

    val inf = rememberInfiniteTransition(label = "ledTipPulse")
    val tipPulse by inf.animateFloat(
        initialValue = 0.72f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(820, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "tipPulse"
    )

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(15.dp)
    ) {
        val barTop = 1.dp.toPx()
        val barH = size.height - 2.dp.toPx()
        val gap = 3.5.dp.toPx()
        val totalGap = gap * (segCount - 1)
        val segW = ((size.width - totalGap) / segCount).coerceAtLeast(2.5f)
        val radius = CornerRadius(4.dp.toPx(), 4.dp.toPx())

        for (i in 0 until segCount) {
            val left = i * (segW + gap)
            val isLit = i < litCount
            val isTip = !isPaused && isLit && i == litCount - 1 && p < 0.995f
            if (isLit) {
                if (!isPaused) {
                    // Outer soft neon bloom (matches CSS box-shadow: 0 0 8px)
                    drawRoundRect(
                        color = activeColor.copy(alpha = if (isTip) 0.28f * tipPulse else 0.16f),
                        topLeft = Offset(left - 2.5.dp.toPx(), barTop - 2.5.dp.toPx()),
                        size = Size(segW + 5.dp.toPx(), barH + 5.dp.toPx()),
                        cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx())
                    )
                    // Inner vivid halo
                    drawRoundRect(
                        color = activeColor.copy(alpha = if (isTip) 0.50f * tipPulse else 0.30f),
                        topLeft = Offset(left - 1.dp.toPx(), barTop - 1.dp.toPx()),
                        size = Size(segW + 2.dp.toPx(), barH + 2.dp.toPx()),
                        cornerRadius = CornerRadius(5.dp.toPx(), 5.dp.toPx())
                    )
                }
                drawRoundRect(
                    color = if (isTip) lerp(activeColor, Color.White, 0.22f * tipPulse) else activeColor,
                    topLeft = Offset(left, barTop),
                    size = Size(segW, barH),
                    cornerRadius = radius
                )
            } else {
                drawRoundRect(
                    color = c.ledInactive,
                    topLeft = Offset(left, barTop),
                    size = Size(segW, barH),
                    cornerRadius = radius
                )
            }
        }
    }
}

/**
 * Rich opaque jewel-tone multi-stop gradient squircle matching Screenshot 1 (Demo) 1:1!
 */
@Composable
fun SourceSquircleIcon(
    kind: ItemKind,
    isRss: Boolean = false,
    size: Dp = 44.dp
) {
    val c = LocalBoxviColors.current
    val isMono = c.id == "mono-dark" || c.id == "mono-light"
    val (bgBrush, iconTint, icon) = when {
        isRss -> Triple(
            Brush.linearGradient(listOf(Color(0xFFB45309), Color(0xFF78350F), Color(0xFF451A03))),
            Color(0xFFFEF3C7),
            Icons.Rounded.RssFeed
        )
        kind == ItemKind.USENET -> Triple(
            Brush.linearGradient(listOf(Color(0xFF4F46E5), Color(0xFF3730A3), Color(0xFF1E1B4B))),
            Color.White,
            Icons.Rounded.Bolt
        )
        kind == ItemKind.TORRENT -> Triple(
            Brush.linearGradient(listOf(Color(0xFF0F766E), Color(0xFF115E59), Color(0xFF042F2E))),
            Color.White,
            Icons.Rounded.Hub
        )
        else -> Triple(
            Brush.linearGradient(listOf(Color(0xFF0284C7), Color(0xFF075985), Color(0xFF082F49))),
            Color.White,
            Icons.Rounded.CloudDownload
        )
    }
    val shape = RoundedCornerShape(14.dp)
    Box(
        modifier = Modifier
            .size(size)
            .clip(shape)
            .background(if (isMono) Brush.linearGradient(listOf(c.surfaceHigh, c.surfaceHighest)) else bgBrush)
            .border(1.dp, if (isMono) c.borderStrong else Color(0x2BFFFFFF), shape),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (isMono) c.text else iconTint,
            modifier = Modifier.size(20.dp)
        )
    }
}

/**
 * Color-coded vibrant media badges so Ready cards stay luminous & scannable (auto-monochrome in B&W themes!).
 */
@Composable
fun MediaBadgePill(label: String) {
    val c = LocalBoxviColors.current
    val isMono = c.id == "mono-dark" || c.id == "mono-light"
    val low = label.lowercase()
    val (fg, bg, rim) = if (isMono) {
        Triple(c.text.copy(alpha = 0.85f), c.surfaceHigh, c.borderStrong)
    } else when {
        low.contains("4k") || low.contains("2160") ->
            Triple(Color(0xFF38BDF8), Color(0x2238BDF8), Color(0x4538BDF8))
        low.contains("dolby vision") || low == "dv" || low.contains("hdr") ->
            Triple(Color(0xFFFBBF24), Color(0x22F59E0B), Color(0x45FBBF24))
        low.contains("atmos") || low.contains("truehd") || low.contains("dts") ->
            Triple(Color(0xFFD8B4FE), Color(0x22C084FC), Color(0x42C084FC))
        low.contains("1080") || low.contains("720") ->
            Triple(Color(0xFF7DD3FC), Color(0x1C38BDF8), Color(0x3638BDF8))
        low.contains("web-dl") || low.contains("webrip") || low.contains("bluray") || low.contains("remux") || low.contains("imax") ->
            Triple(Color(0xFFC7D2FE), Color(0x20818CF8), Color(0x3A818CF8))
        else ->
            Triple(c.text.copy(alpha = 0.80f), c.surfaceHigh, c.borderStrong.copy(alpha = 0.6f))
    }
    Box(
        modifier = Modifier
            .clip(CircleShape)
            .background(bg)
            .border(0.6.dp, rim, CircleShape)
            .padding(horizontal = 8.5.dp, vertical = 3.dp)
    ) {
        Text(
            text = label,
            color = fg,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1
        )
    }
}

enum class MainTab(val id: String, val label: String, val icon: ImageVector, val baseWeight: Float) {
    HOME("home", "Home", Icons.Rounded.Home, 0.86f),
    DOWNLOADS("downloads", "Downloads", Icons.Rounded.Download, 1.28f),
    WATCH("watch", "Watch", Icons.Rounded.PlayArrow, 0.90f),
    SETTINGS("settings", "Settings", Icons.Rounded.Settings, 1.14f)
}

/**
 * Exact Material 3 Expressive Connected-Pill Floating Bottom Dock:
 * Proportional natural weights (ZERO truncation), top specular glass highlight, spring press bounce + haptics!
 */
@Composable
fun BoxviConnectedBottomDock(
    tabs: List<MainTab>,
    activeTab: MainTab,
    hasActiveDownloads: Boolean,
    onSelect: (MainTab) -> Unit,
    modifier: Modifier = Modifier
) {
    val c = LocalBoxviColors.current
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 10.dp),
        shape = CircleShape,
        color = c.dockBg,
        border = BorderStroke(0.9.dp, c.borderStrong),
        shadowElevation = 18.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .drawBehind {
                    // Subtle frosted top specular sheen (matches CSS inset 0 1px 0 rgba(255,255,255,0.08))
                    drawLine(
                        brush = Brush.horizontalGradient(
                            listOf(
                                Color.Transparent,
                                Color.White.copy(alpha = if (c.isLight) 0.55f else 0.14f),
                                Color.Transparent
                            )
                        ),
                        start = Offset(size.width * 0.08f, 1f),
                        end = Offset(size.width * 0.92f, 1f),
                        strokeWidth = 0.9.dp.toPx()
                    )
                }
                .padding(6.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            tabs.forEachIndexed { idx, tab ->
                val selected = tab == activeTab
                val isFirst = idx == 0
                val isLast = idx == tabs.lastIndex
                val startRadius by animateDpAsState(
                    targetValue = if (selected || isFirst) 24.dp else 13.dp,
                    animationSpec = spring(dampingRatio = 0.68f, stiffness = Spring.StiffnessMediumLow),
                    label = "dockStartR"
                )
                val endRadius by animateDpAsState(
                    targetValue = if (selected || isLast) 24.dp else 13.dp,
                    animationSpec = spring(dampingRatio = 0.68f, stiffness = Spring.StiffnessMediumLow),
                    label = "dockEndR"
                )
                val bgColor by animateColorAsState(
                    targetValue = if (selected) c.pillActive else c.dockInactiveBg,
                    animationSpec = tween(220),
                    label = "dockBg"
                )
                val fgColor by animateColorAsState(
                    targetValue = if (selected) c.onPillActive else c.text,
                    animationSpec = tween(180),
                    label = "dockFg"
                )
                val shape = RoundedCornerShape(
                    topStart = startRadius,
                    bottomStart = startRadius,
                    topEnd = endRadius,
                    bottomEnd = endRadius
                )
                val weight = tab.baseWeight + if (selected) 0.08f else 0f
                Box(
                    modifier = Modifier
                        .weight(weight)
                        .height(46.dp)
                        .clip(shape)
                        .boxviPressClickable(pressedScale = 0.95f) { onSelect(tab) }
                        .background(bgColor)
                        .padding(horizontal = 4.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Box {
                            Icon(
                                imageVector = tab.icon,
                                contentDescription = tab.label,
                                tint = fgColor,
                                modifier = Modifier.size(15.dp)
                            )
                            if (tab == MainTab.DOWNLOADS && hasActiveDownloads && !selected) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .size(5.5.dp)
                                        .clip(CircleShape)
                                        .background(c.accentCyan)
                                )
                            }
                        }
                        Text(
                            text = tab.label,
                            color = fgColor,
                            fontSize = 11.5.sp,
                            letterSpacing = (-0.25).sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Clip
                        )
                    }
                }
            }
        }
    }
}

/**
 * Exact `.m3-seg` compact connected segmented toggle group with bouncy spring morph + haptics.
 */
@Composable
fun MorphingSegmentedBar(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val c = LocalBoxviColors.current
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        options.forEachIndexed { idx, label ->
            val selected = idx == selectedIndex
            val isFirst = idx == 0
            val isLast = idx == options.lastIndex
            val startR by animateDpAsState(
                targetValue = if (selected || isFirst) 22.dp else 11.dp,
                animationSpec = spring(dampingRatio = 0.7f, stiffness = Spring.StiffnessMediumLow),
                label = "segStart"
            )
            val endR by animateDpAsState(
                targetValue = if (selected || isLast) 22.dp else 11.dp,
                animationSpec = spring(dampingRatio = 0.7f, stiffness = Spring.StiffnessMediumLow),
                label = "segEnd"
            )
            val bg by animateColorAsState(
                targetValue = if (selected) c.pillActive else c.dockInactiveBg,
                animationSpec = tween(200),
                label = "segBg"
            )
            val fg by animateColorAsState(
                targetValue = if (selected) c.onPillActive else c.text,
                animationSpec = tween(180),
                label = "segFg"
            )
            val shape = RoundedCornerShape(
                topStart = startR,
                bottomStart = startR,
                topEnd = endR,
                bottomEnd = endR
            )
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(38.dp)
                    .clip(shape)
                    .boxviPressClickable(pressedScale = 0.96f) { onSelect(idx) }
                    .background(bg)
                    .padding(horizontal = 8.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = label,
                    color = fg,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

data class ConnectedActionItem(
    val label: String,
    val icon: ImageVector? = null,
    val iconTint: Color? = null,
    val dotColor: Color? = null,
    val active: Boolean = false,
    val onClick: () -> Unit
)

/**
 * Exact `.m3e-conn-group` connected button strip with spring press bounce + haptics.
 */
@Composable
fun ConnectedButtonBar(
    items: List<ConnectedActionItem>,
    modifier: Modifier = Modifier
) {
    val c = LocalBoxviColors.current
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        items.forEachIndexed { idx, item ->
            val isFirst = idx == 0
            val isLast = idx == items.lastIndex
            val startR by animateDpAsState(
                targetValue = if (item.active || isFirst) 20.dp else 10.dp,
                animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMediumLow),
                label = "connStart"
            )
            val endR by animateDpAsState(
                targetValue = if (item.active || isLast) 20.dp else 10.dp,
                animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMediumLow),
                label = "connEnd"
            )
            val bg by animateColorAsState(
                targetValue = if (item.active) c.pillActive else c.surfaceHigh,
                animationSpec = tween(200),
                label = "connBg"
            )
            val fg by animateColorAsState(
                targetValue = if (item.active) c.onPillActive else c.text,
                animationSpec = tween(180),
                label = "connFg"
            )
            val shape = RoundedCornerShape(
                topStart = startR,
                bottomStart = startR,
                topEnd = endR,
                bottomEnd = endR
            )
            Row(
                modifier = Modifier
                    .weight(1f)
                    .height(38.dp)
                    .clip(shape)
                    .boxviPressClickable(pressedScale = 0.96f) { item.onClick() }
                    .background(bg)
                    .border(if (item.active) 0.dp else 0.75.dp, if (item.active) Color.Transparent else c.border, shape)
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                if (item.dotColor != null) {
                    GlowingStatusDot(color = item.dotColor, size = 6.dp, pulse = false)
                    Spacer(Modifier.width(3.dp))
                } else if (item.icon != null) {
                    Icon(
                        imageVector = item.icon,
                        contentDescription = null,
                        tint = item.iconTint ?: fg,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                }
                Text(
                    text = item.label,
                    color = fg,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/**
 * Elevated glass-rim BoxviCard with optional ambient radial spotlight & tactile press bounce.
 */
@Composable
fun BoxviCard(
    modifier: Modifier = Modifier,
    borderColor: Color? = null,
    bgColor: Color? = null,
    ambientGlow: Color? = null,
    radius: Dp = 22.dp,
    onClick: (() -> Unit)? = null,
    content: @Composable () -> Unit
) {
    val c = LocalBoxviColors.current
    val isMono = c.id == "mono-dark" || c.id == "mono-light"
    val shape = RoundedCornerShape(radius)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .then(if (onClick != null) Modifier.boxviPressClickable(pressedScale = 0.985f, onClick = onClick) else Modifier)
            .background(bgColor ?: c.surface)
            .drawBehind {
                if (ambientGlow != null && !isMono) {
                    drawRect(
                        brush = Brush.radialGradient(
                            colorStops = arrayOf(
                                0.0f to ambientGlow.copy(alpha = 0.14f),
                                0.55f to ambientGlow.copy(alpha = 0.04f),
                                1.0f to Color.Transparent
                            ),
                            center = Offset(size.width * 0.92f, size.height * 0.12f),
                            radius = size.width * 0.65f
                        )
                    )
                }
                if (!c.isLight) {
                    drawLine(
                        brush = Brush.horizontalGradient(
                            listOf(Color.Transparent, Color.White.copy(alpha = 0.08f), Color.Transparent)
                        ),
                        start = Offset(size.width * 0.14f, 0.8f),
                        end = Offset(size.width * 0.86f, 0.8f),
                        strokeWidth = 0.75.dp.toPx()
                    )
                }
            }
            .border(0.85.dp, borderColor ?: c.border, shape)
    ) {
        content()
    }
}

@Composable
fun BoxviBadge(
    text: String,
    color: Color,
    bg: Color? = null,
    icon: ImageVector? = null
) {
    Row(
        modifier = Modifier
            .clip(CircleShape)
            .background(bg ?: color.copy(alpha = 0.18f))
            .border(0.6.dp, color.copy(alpha = 0.28f), CircleShape)
            .padding(horizontal = 8.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        if (icon != null) {
            Icon(icon, null, tint = color, modifier = Modifier.size(12.dp))
        }
        Text(
            text = text,
            color = color,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1
        )
    }
}

@Composable
fun BoxviSubTopBar(
    title: String,
    subtitle: String? = null,
    onBack: () -> Unit,
    actions: @Composable RowScope.() -> Unit = {}
) {
    val c = LocalBoxviColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
                .boxviPressClickable { onBack() }
                .background(c.surfaceHigh)
                .border(0.6.dp, c.border, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                contentDescription = "Back",
                tint = c.text,
                modifier = Modifier.size(19.dp)
            )
        }
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                color = c.text,
                fontSize = 17.sp,
                fontWeight = FontWeight.ExtraBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    color = c.textMuted,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        actions()
    }
}

@Composable
fun SectionLabel(
    text: String,
    accentColor: Color? = null,
    modifier: Modifier = Modifier
) {
    val c = LocalBoxviColors.current
    Text(
        text = text.uppercase(),
        color = accentColor ?: c.textMuted,
        fontSize = 11.5.sp,
        fontWeight = FontWeight.ExtraBold,
        letterSpacing = 0.7.sp,
        modifier = modifier.padding(horizontal = 4.dp, vertical = 2.dp)
    )
}

/**
 * Exact `.s-row` compact grouped settings row with single-line subtitle & crisp squircle icon tile.
 */
@Composable
fun BoxviSettingsRow(
    icon: ImageVector,
    iconTint: Color,
    title: String,
    subtitle: String? = null,
    danger: Boolean = false,
    trailing: (@Composable () -> Unit)? = null,
    onClick: (() -> Unit)? = null
) {
    val c = LocalBoxviColors.current
    val isMono = c.id == "mono-dark" || c.id == "mono-light"
    val tint = when {
        danger -> c.danger
        isMono -> c.text
        else -> iconTint
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.boxviPressClickable(pressedScale = 0.985f, onClick = onClick) else Modifier)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(RoundedCornerShape(13.dp))
                .background(
                    when {
                        danger -> c.dangerBg
                        isMono -> c.surfaceHigh
                        else -> tint.copy(alpha = 0.16f)
                    }
                )
                .border(
                    0.85.dp,
                    when {
                        danger -> c.danger.copy(alpha = 0.34f)
                        isMono -> c.borderStrong
                        else -> tint.copy(alpha = 0.30f)
                    },
                    RoundedCornerShape(13.dp)
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(18.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(
                text = title,
                color = if (danger) c.danger else c.text,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    color = c.textMuted,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Spacer(Modifier.width(8.dp))
        if (trailing != null) {
            trailing()
        } else if (onClick != null) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = null,
                tint = c.textMuted,
                modifier = Modifier.size(19.dp)
            )
        }
    }
}

// =============================================================================
// MATERIAL 3 EXPRESSIVE LOADERS & BESPOKE BOXVI PULL-TO-REFRESH
// =============================================================================

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
val BOXVI_EXPRESSIVE_POLYGONS = listOf(
    MaterialShapes.SoftBurst,
    MaterialShapes.Cookie9Sided,
    MaterialShapes.Clover4Leaf,
    MaterialShapes.Sunny,
    MaterialShapes.Gem,
    MaterialShapes.Pill
)

/**
 * Material 3 Expressive shape-morphing contained loader matching the active Boxvi palette.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun BoxviExpressiveLoader(
    modifier: Modifier = Modifier,
    size: Dp = 48.dp
) {
    val c = LocalBoxviColors.current
    val isMono = c.id == "mono-dark" || c.id == "mono-light"
    ContainedLoadingIndicator(
        modifier = modifier.size(size),
        containerColor = if (isMono) c.surfaceHighest else c.primaryContainer,
        indicatorColor = if (isMono) c.text else c.primary,
        polygons = BOXVI_EXPRESSIVE_POLYGONS
    )
}

/**
 * Boxvi-exclusive "Bilet x Tarama Hibrit" Pull-to-Refresh container:
 * - Phase 1 (Pull): Slides a serrated Boxvi tonal ticket out of a recessed top printer slot with
 *   finger-tilted physics and a live-printing precision barcode.
 * - Phase 2 (Sync): Fires an optical Tarama laser beam downward from the ticket's barcode across
 * Boxvi Pure Saf Bilet + Ultra Sade Pull-to-Refresh (Material 3 Expressive):
 * - Pure thermal ticket emerging cleanly from a recessed top printer slot (NO scan beam, NO context tags).
 * - Ultra Sade left body: progressive barcode only during pull/sync; concise real outcome on completion.
 * - Right stub: directional pull arrow -> live parallel sync % -> -12° angled ink stamp (✓ / +N / ERR)
 *   with tear-drop settle, semicircular perforation notches, 3 chasing slot LEDs, and stepped haptics.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BoxviPullToRefreshBox(
    isRefreshing: Boolean,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
    refreshProgress: Float = 0f,
    refreshCycleId: Int = 0,
    lastRefreshDelta: Int = 0,
    lastRefreshError: Boolean = false,
    headerHeightDp: Dp = 90.dp,
    content: @Composable BoxScope.() -> Unit
) {
    val c = LocalBoxviColors.current
    val ctx = LocalContext.current
    val density = LocalDensity.current
    val hapticsOn = LocalBoxviHapticsEnabled.current
    val haptic = LocalHapticFeedback.current
    val ptrState = rememberPullToRefreshState()

    val reducedMotion = remember(ctx) {
        runCatching {
            Settings.Global.getFloat(ctx.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
        }.getOrDefault(false)
    }

    var fingerX by remember { mutableFloatStateOf(0.5f) }
    var isDoneHold by remember { mutableStateOf(false) }
    var hadActiveRefresh by remember { mutableStateOf(false) }
    var syncElapsedSec by remember { mutableFloatStateOf(0f) }
    var doneElapsedSec by remember { mutableFloatStateOf(0f) }
    var prevThreshold by remember { mutableStateOf(false) }
    var lastNotchStep by remember { mutableIntStateOf(0) }

    // Completion transition (isRefreshing: true -> false) holds briefly for angled stamp & tear drop
    LaunchedEffect(isRefreshing, refreshCycleId) {
        if (isRefreshing) {
            hadActiveRefresh = true
            isDoneHold = false
            doneElapsedSec = 0f
        } else if (hadActiveRefresh) {
            hadActiveRefresh = false
            isDoneHold = true
            doneElapsedSec = 0f
            if (hapticsOn) {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            }
            delay(820)
            isDoneHold = false
            fingerX = 0.5f
            lastNotchStep = 0
        }
    }

    // Frame clock active ONLY during sync or done-hold (zero idle overhead)
    LaunchedEffect(isRefreshing, isDoneHold) {
        if (!isRefreshing && !isDoneHold) {
            syncElapsedSec = 0f
            doneElapsedSec = 0f
            return@LaunchedEffect
        }
        var lastNs = 0L
        while (true) {
            withFrameNanos { frameNs ->
                if (lastNs != 0L) {
                    val dt = ((frameNs - lastNs) / 1_000_000_000f).coerceIn(0f, 0.05f)
                    if (isRefreshing) {
                        syncElapsedSec += dt
                    } else if (isDoneHold) {
                        doneElapsedSec += dt
                    }
                }
                lastNs = frameNs
            }
        }
    }

    val effectiveRefreshing = isRefreshing || isDoneHold
    val rawFraction = ptrState.distanceFraction.coerceAtLeast(0f)
    val reachedThreshold = rawFraction >= 1f

    // Stepped tactile ticks as thermal ticket emerges + crisp snap at release threshold
    val currentNotchStep = if (!effectiveRefreshing && rawFraction in 0.14f..0.98f) {
        (rawFraction * 7f).toInt()
    } else 0
    LaunchedEffect(currentNotchStep, effectiveRefreshing) {
        if (!effectiveRefreshing && currentNotchStep > lastNotchStep && hapticsOn) {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
        lastNotchStep = if (rawFraction <= 0.05f) 0 else currentNotchStep
    }

    LaunchedEffect(reachedThreshold, effectiveRefreshing) {
        if (!effectiveRefreshing && reachedThreshold && !prevThreshold && hapticsOn) {
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        }
        prevThreshold = reachedThreshold
    }

    // Smooth non-linear rubber-band resistance past 1.0
    val easedDist = when {
        effectiveRefreshing -> 1f
        rawFraction <= 1f -> rawFraction
        else -> (1f + 0.34f * (1f - exp(-(rawFraction - 1f) * 1.2f))).coerceAtMost(1.32f)
    }

    val animatedDist by animateFloatAsState(
        targetValue = easedDist,
        animationSpec = if (!effectiveRefreshing && rawFraction > 0.005f) {
            snap()
        } else {
            spring(
                dampingRatio = Spring.DampingRatioNoBouncy,
                stiffness = Spring.StiffnessMedium
            )
        },
        label = "safBiletDist"
    )

    val shiftPx = if (reducedMotion) {
        0f
    } else {
        with(density) { (headerHeightDp.toPx() * animatedDist.coerceIn(0f, 1.26f)) }
    }

    val overlayVisible = effectiveRefreshing || animatedDist > 0.01f

    Box(
        modifier = modifier
            .clipToBounds()
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val ev = awaitPointerEvent(PointerEventPass.Initial)
                        val pos = ev.changes.firstOrNull { it.pressed }?.position
                        if (pos != null && size.width > 0) {
                            fingerX = (pos.x / size.width.toFloat()).coerceIn(0.12f, 0.88f)
                        }
                    }
                }
            }
            .pullToRefresh(
                isRefreshing = effectiveRefreshing,
                state = ptrState,
                threshold = 86.dp,
                onRefresh = onRefresh
            )
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    translationY = shiftPx
                }
        ) {
            content()
        }

        if (overlayVisible) {
            if (reducedMotion) {
                val pillLabel = when {
                    isDoneHold && lastRefreshError -> "Sync failed"
                    isDoneHold && lastRefreshDelta > 0 -> "+$lastRefreshDelta new synced"
                    isDoneHold -> "Up to date"
                    isRefreshing -> "Syncing ${(refreshProgress * 100f).toInt().coerceIn(5, 99)}%…"
                    reachedThreshold -> "Release to sync"
                    else -> "Pull to sync"
                }
                Surface(
                    shape = CircleShape,
                    color = c.surfaceHighest,
                    border = BorderStroke(1.dp, if (isDoneHold && lastRefreshError) c.danger else c.borderStrong),
                    shadowElevation = 8.dp,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 10.dp)
                        .zIndex(20f)
                ) {
                    Text(
                        text = pillLabel,
                        color = if (isDoneHold && lastRefreshError) c.danger else c.text,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 7.dp)
                    )
                }
            } else {
                SafBiletCanvas(
                    dist = animatedDist,
                    shiftPx = shiftPx,
                    fingerX = fingerX,
                    isSyncing = isRefreshing,
                    isDone = isDoneHold,
                    syncSec = syncElapsedSec,
                    doneSec = doneElapsedSec,
                    refreshProgress = refreshProgress,
                    deltaCount = lastRefreshDelta,
                    isError = lastRefreshError,
                    modifier = Modifier
                        .fillMaxSize()
                        .zIndex(20f)
                )
            }
        }
    }
}

@Composable
private fun SafBiletCanvas(
    dist: Float,
    shiftPx: Float,
    fingerX: Float,
    isSyncing: Boolean,
    isDone: Boolean,
    syncSec: Float,
    doneSec: Float,
    refreshProgress: Float,
    deltaCount: Int,
    isError: Boolean,
    modifier: Modifier = Modifier
) {
    val c = LocalBoxviColors.current
    val textMeasurer = rememberTextMeasurer()

    val isMonoDark = c.id == "mono-dark"
    val isAmoled = c.id == "amoled"

    // High-contrast thermal ticket palette tailored cleanly to every Boxvi theme
    val ticketTopCol = when {
        c.isLight -> Color(0xFFFFFFFF)
        isMonoDark -> Color(0xFFF4F4F5)
        isAmoled -> Color(0xFF1D2434)
        else -> c.surfaceHighest
    }
    val ticketBotCol = when {
        c.isLight -> Color(0xFFEEF2F9)
        isMonoDark -> Color(0xFFE4E4E7)
        isAmoled -> Color(0xFF141925)
        else -> c.surfaceHigh
    }
    val ticketRimCol = when {
        c.isLight -> Color(0x380F172A)
        isMonoDark -> Color(0x70FFFFFF)
        else -> Color(0x3DFFFFFF)
    }
    val bodyTextCol = when {
        isError -> c.danger
        c.isLight || isMonoDark -> Color(0xFF0B0D12)
        else -> c.text
    }
    val barPrimaryCol = when {
        c.isLight || isMonoDark -> Color(0xFF111318)
        else -> c.text.copy(alpha = 0.88f)
    }
    val barAccentCol = when {
        isMonoDark -> Color(0xFF52525B)
        else -> c.primary
    }
    val stubPullBg = when {
        isMonoDark -> Color(0xFF141416)
        c.isLight -> Color(0xFFE2ECF8)
        else -> c.primaryContainer
    }
    val stubPullFg = when {
        isMonoDark -> Color(0xFFFFFFFF)
        c.isLight -> Color(0xFF0C4A6E)
        else -> c.onPrimaryContainer
    }
    val stubDoneBg = when {
        isError -> c.danger
        isMonoDark -> Color(0xFF09090B)
        else -> c.pillActive
    }
    val stubDoneFg = when {
        isError -> Color.White
        isMonoDark -> Color(0xFFFFFFFF)
        else -> c.onPillActive
    }
    val perfLineCol = if (c.isLight || isMonoDark) Color(0x42000000) else c.borderStrong

    val doneMessage = remember(isDone, isError, deltaCount) {
        if (!isDone) null
        else when {
            isError -> "Sync failed"
            deltaCount > 0 -> "+$deltaCount new synced"
            else -> "Up to date"
        }
    }

    val doneMsgLayout = remember(doneMessage, bodyTextCol) {
        doneMessage?.let { msg ->
            textMeasurer.measure(
                text = msg,
                style = TextStyle(
                    color = bodyTextCol,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Bold
                ),
                maxLines = 1
            )
        }
    }

    val displayPct = remember(refreshProgress, syncSec, isSyncing) {
        if (!isSyncing) 0
        else {
            val timeFloor = (1f - exp(-syncSec * 1.65f)) * 0.72f
            (maxOf(refreshProgress, timeFloor) * 100f).toInt().coerceIn(8, 99)
        }
    }

    val pctStubLayout = remember(displayPct, stubPullFg, isSyncing) {
        if (!isSyncing) null
        else textMeasurer.measure(
            text = "$displayPct%",
            style = TextStyle(
                color = stubPullFg,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.ExtraBold,
                fontFamily = FontFamily.Monospace
            ),
            maxLines = 1
        )
    }

    val stampTextLayout = remember(isDone, isError, deltaCount, stubDoneFg) {
        if (!isDone) null
        else if (isError) {
            textMeasurer.measure(
                text = "ERR",
                style = TextStyle(
                    color = stubDoneFg,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Black,
                    fontFamily = FontFamily.Monospace
                ),
                maxLines = 1
            )
        } else if (deltaCount > 0) {
            textMeasurer.measure(
                text = "+$deltaCount",
                style = TextStyle(
                    color = stubDoneFg,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Black,
                    fontFamily = FontFamily.Monospace
                ),
                maxLines = 1
            )
        } else null
    }

    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas

        fun clamp01(v: Float) = v.coerceIn(0f, 1f)
        fun smooth(t: Float): Float {
            val x = clamp01(t)
            return x * x * (3f - 2f * x)
        }
        fun easeOutBack(t: Float): Float {
            val x = clamp01(t)
            val c1 = 1.70158f
            val c3 = c1 + 1f
            return 1f + c3 * (x - 1f).pow(3) + c1 * (x - 1f).pow(2)
        }

        val p = clamp01(dist)
        val u = isSyncing || isDone
        val overallAlpha = clamp01(p * 1.9f)
        if (overallAlpha <= 0.01f) return@Canvas

        val centerX = w / 2f
        val accent = if (isDone && isError) c.danger else if (isMonoDark) Color.White else c.primary
        val ticketW = min(w - 44.dp.toPx(), 274.dp.toPx())
        val halfW = ticketW / 2f
        val ticketH = 72.dp.toPx()
        val stubW = 70.dp.toPx()
        val perfX = halfW - stubW

        val tear = if (isDone) smooth(doneSec / 0.34f) else 0f
        val microVibe = if (isSyncing) sin(syncSec * 42f) * 0.42.dp.toPx() else 0f
        val tearDrop = tear * 6.5.dp.toPx()
        val settleBlend = if (u) smooth((if (isSyncing) syncSec else 1f) / 0.22f) else 0f
        val ticketCenterX = centerX + (fingerX - 0.5f) * 11.dp.toPx() * (1f - settleBlend)
        val ticketTopY = 6.dp.toPx() + min(0f, shiftPx - (ticketH + 12.dp.toPx())) + tearDrop + microVibe
        val tiltDeg = (fingerX - 0.5f) * 3.4f * (1f - settleBlend) - (1.5f * tear)

        // Clip cleanly beneath top recessed printer slot lip
        val slotClipPath = Path().apply {
            addRect(Rect(0f, 5.dp.toPx(), w, h))
        }
        clipPath(slotClipPath) {
            withTransform({
                translate(left = ticketCenterX, top = ticketTopY)
                rotate(degrees = tiltDeg, pivot = Offset.Zero)
            }) {
                // Serrated thermal paper silhouette
                val teeth = 34
                val toothStep = ticketW / teeth
                val toothDepth = 2.8.dp.toPx()
                val ticketPath = Path().apply {
                    moveTo(-halfW, 0f)
                    lineTo(halfW, 0f)
                    lineTo(halfW, ticketH)
                    for (i in 0 until teeth) {
                        val rx = halfW - toothStep * i
                        lineTo(rx - toothStep * 0.5f, ticketH - toothDepth)
                        lineTo(rx - toothStep, ticketH)
                    }
                    close()
                }

                // Thermal paper fill
                drawPath(
                    path = ticketPath,
                    brush = Brush.verticalGradient(
                        colors = listOf(ticketTopCol, ticketBotCol),
                        startY = 0f,
                        endY = ticketH
                    ),
                    alpha = overallAlpha
                )

                clipPath(ticketPath) {
                    // Subtle recessed top printer lip shadow
                    drawRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                Color.Black.copy(alpha = if (c.isLight || isMonoDark) 0.14f else 0.45f),
                                Color.Transparent
                            ),
                            startY = 0f,
                            endY = 12.dp.toPx()
                        ),
                        topLeft = Offset(-halfW, 0f),
                        size = Size(ticketW, 12.dp.toPx()),
                        alpha = overallAlpha
                    )

                    // Right stub container
                    val stubBg = if (isDone) stubDoneBg else stubPullBg
                    val stubFg = if (isDone) stubDoneFg else stubPullFg
                    drawRect(
                        color = stubBg.copy(alpha = overallAlpha),
                        topLeft = Offset(perfX, 0f),
                        size = Size(halfW - perfX + 1f, ticketH + 2f)
                    )

                    // Dashed vertical perforation seam
                    drawLine(
                        color = perfLineCol.copy(alpha = overallAlpha),
                        start = Offset(perfX, 5.dp.toPx()),
                        end = Offset(perfX, ticketH - 5.dp.toPx()),
                        strokeWidth = 1.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 3.2.dp.toPx()), 0f)
                    )

                    // Left body (Ultra Sade: pure barcode during pull/sync; concise result line on done)
                    val padLeft = -halfW + 13.dp.toPx()
                    val barcodeAvailW = (perfX - padLeft - 11.dp.toPx()).coerceAtLeast(80.dp.toPx())
                    val hasDoneMsg = doneMsgLayout != null

                    if (doneMsgLayout != null) {
                        drawText(
                            textLayoutResult = doneMsgLayout,
                            topLeft = Offset(padLeft, 11.dp.toPx()),
                            alpha = overallAlpha
                        )
                    }

                    val maxBars = 46
                    val barStep = barcodeAvailW / maxBars
                    val revealFrac = if (u) 1f else clamp01((p - 0.14f) * 1.24f)
                    val barsCount = (maxBars * revealFrac).toInt()
                    val barTop = if (hasDoneMsg) 30.dp.toPx() else 18.dp.toPx()
                    val barBaseH = if (hasDoneMsg) 22.dp.toPx() else 30.dp.toPx()
                    val barTallH = if (hasDoneMsg) 27.dp.toPx() else 36.dp.toPx()

                    for (k in 0 until barsCount) {
                        val bw = (1.05f + ((k * 7 + 3) % 4) * 0.42f).dp.toPx().coerceAtMost(barStep * 0.72f)
                        val bh = if (k % 5 == 0) barTallH else barBaseH
                        val col = if (k % 11 == 0) barAccentCol else barPrimaryCol
                        drawRoundRect(
                            color = col.copy(alpha = overallAlpha),
                            topLeft = Offset(padLeft + k * barStep, barTop),
                            size = Size(bw, bh),
                            cornerRadius = CornerRadius(0.7.dp.toPx(), 0.7.dp.toPx())
                        )
                    }

                    // Right stub: pull arrow -> live % -> -12° angled ink stamp
                    val stubCX = (perfX + halfW) / 2f
                    val stubCY = ticketH / 2f - 1.dp.toPx()

                    when {
                        isDone -> {
                            val pop = easeOutBack(doneSec / 0.22f)
                            withTransform({
                                translate(left = stubCX, top = stubCY)
                                rotate(degrees = -12f, pivot = Offset.Zero)
                                scale(pop, pop, pivot = Offset.Zero)
                            }) {
                                // Ink stamp rounded rectangular frame
                                val frameW = 42.dp.toPx()
                                val frameH = 26.dp.toPx()
                                drawRoundRect(
                                    color = stubFg,
                                    topLeft = Offset(-frameW / 2f, -frameH / 2f),
                                    size = Size(frameW, frameH),
                                    cornerRadius = CornerRadius(5.5.dp.toPx(), 5.5.dp.toPx()),
                                    style = Stroke(width = 1.8.dp.toPx())
                                )

                                if (stampTextLayout != null) {
                                    drawText(
                                        textLayoutResult = stampTextLayout,
                                        topLeft = Offset(
                                            -stampTextLayout.size.width / 2f,
                                            -stampTextLayout.size.height / 2f
                                        )
                                    )
                                } else {
                                    // Animated crisp checkmark inside the -12° stamp
                                    val chkP = clamp01(doneSec / 0.22f)
                                    val s = 12.dp.toPx()
                                    val x0 = -s * 0.48f
                                    val y0 = s * 0.04f
                                    val x1 = -s * 0.10f
                                    val y1 = s * 0.42f
                                    val x2 = s * 0.54f
                                    val y2 = -s * 0.36f
                                    val chkPath = Path().apply {
                                        moveTo(x0, y0)
                                        if (chkP <= 0.42f) {
                                            val k = chkP / 0.42f
                                            lineTo(x0 + (x1 - x0) * k, y0 + (y1 - y0) * k)
                                        } else {
                                            val k = (chkP - 0.42f) / 0.58f
                                            lineTo(x1, y1)
                                            lineTo(x1 + (x2 - x1) * k, y1 + (y2 - y1) * k)
                                        }
                                    }
                                    drawPath(
                                        path = chkPath,
                                        color = stubFg,
                                        style = Stroke(
                                            width = 2.2.dp.toPx(),
                                            cap = StrokeCap.Round,
                                            join = StrokeJoin.Round
                                        )
                                    )
                                }
                            }
                        }
                        isSyncing -> {
                            pctStubLayout?.let { layout ->
                                drawText(
                                    textLayoutResult = layout,
                                    topLeft = Offset(
                                        stubCX - layout.size.width / 2f,
                                        stubCY - layout.size.height / 2f
                                    ),
                                    alpha = overallAlpha
                                )
                            }
                        }
                        else -> {
                            val arrowRot = if (p >= 1f) 180f else smooth((p - 0.78f) / 0.22f) * 180f
                            val arrowCol = if (p >= 1f) accent else stubFg
                            withTransform({
                                translate(left = stubCX, top = stubCY)
                                rotate(degrees = arrowRot, pivot = Offset.Zero)
                            }) {
                                val ah = 6.5.dp.toPx()
                                val aw = 4.8.dp.toPx()
                                drawLine(arrowCol.copy(alpha = overallAlpha), Offset(0f, -ah), Offset(0f, ah), 2.1.dp.toPx(), StrokeCap.Round)
                                drawLine(arrowCol.copy(alpha = overallAlpha), Offset(-aw, 1.5.dp.toPx()), Offset(0f, ah), 2.1.dp.toPx(), StrokeCap.Round)
                                drawLine(arrowCol.copy(alpha = overallAlpha), Offset(aw, 1.5.dp.toPx()), Offset(0f, ah), 2.1.dp.toPx(), StrokeCap.Round)
                            }
                        }
                    }
                }

                // Crisp high-contrast ticket border
                drawPath(
                    path = ticketPath,
                    color = ticketRimCol.copy(alpha = overallAlpha),
                    style = Stroke(width = 1.15.dp.toPx())
                )

                // Semicircular perforation notches (top & bottom)
                val notchR = 5.dp.toPx()
                drawCircle(color = c.bg, radius = notchR, center = Offset(perfX, 0f))
                drawCircle(color = c.bg, radius = notchR + 0.3.dp.toPx(), center = Offset(perfX, ticketH))
                drawArc(
                    color = ticketRimCol.copy(alpha = overallAlpha),
                    startAngle = 0f,
                    sweepAngle = 180f,
                    useCenter = false,
                    topLeft = Offset(perfX - notchR, -notchR),
                    size = Size(notchR * 2f, notchR * 2f),
                    style = Stroke(width = 0.9.dp.toPx())
                )
                drawArc(
                    color = ticketRimCol.copy(alpha = overallAlpha),
                    startAngle = 180f,
                    sweepAngle = 180f,
                    useCenter = false,
                    topLeft = Offset(perfX - notchR, ticketH - notchR),
                    size = Size(notchR * 2f, notchR * 2f),
                    style = Stroke(width = 0.9.dp.toPx())
                )
            }
        }

        // Recessed top thermal printer slot + 3 status LEDs
        val slotW = min(w - 22.dp.toPx(), ticketW + 24.dp.toPx())
        val slotH = 9.dp.toPx()
        val slotLeft = centerX - slotW / 2f
        val slotTop = 1.dp.toPx()
        drawRoundRect(
            color = c.surfaceHighest.copy(alpha = overallAlpha),
            topLeft = Offset(slotLeft, slotTop),
            size = Size(slotW, slotH),
            cornerRadius = CornerRadius(4.5.dp.toPx(), 4.5.dp.toPx())
        )
        drawRoundRect(
            color = ticketRimCol.copy(alpha = overallAlpha * 0.75f),
            topLeft = Offset(slotLeft, slotTop),
            size = Size(slotW, slotH),
            cornerRadius = CornerRadius(4.5.dp.toPx(), 4.5.dp.toPx()),
            style = Stroke(width = 0.8.dp.toPx())
        )
        drawRoundRect(
            color = c.bg.copy(alpha = overallAlpha),
            topLeft = Offset(slotLeft + 8.dp.toPx(), slotTop + 2.8.dp.toPx()),
            size = Size(slotW - 16.dp.toPx(), 3.4.dp.toPx()),
            cornerRadius = CornerRadius(1.7.dp.toPx(), 1.7.dp.toPx())
        )

        // 3 micro status LEDs on the right edge of the printer slot
        val ledDoneCol = if (isMonoDark) Color.White else c.accentGreen
        for (i in 0 until 3) {
            val activeLed = when {
                isSyncing -> i == ((syncSec * 6.5f).toInt() % 3)
                isDone -> !isError
                else -> p >= 1f
            }
            val ledCol = when {
                isDone && isError -> c.danger
                isDone -> ledDoneCol
                activeLed -> accent
                else -> c.textMuted.copy(alpha = 0.30f)
            }
            drawCircle(
                color = ledCol.copy(alpha = overallAlpha),
                radius = 1.45.dp.toPx(),
                center = Offset(slotLeft + slotW - 21.dp.toPx() + i * 5.8.dp.toPx(), slotTop + slotH / 2f)
            )
        }
    }
}
