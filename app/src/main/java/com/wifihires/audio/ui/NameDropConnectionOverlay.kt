package com.wifihires.audio.ui

import android.os.Build
import android.view.HapticFeedbackConstants
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Usb
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wifihires.audio.model.AppRole
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlin.math.hypot
import kotlin.math.pow

data class ConnectionFxEvent(
    val id: Long,
    val peerName: String,
    val subtitle: String,
    val peerIsDac: Boolean
)

object ConnectionFxController {
    private val _previewEvent = MutableStateFlow<ConnectionFxEvent?>(null)
    val previewEvent: StateFlow<ConnectionFxEvent?> = _previewEvent.asStateFlow()

    fun triggerPreview(
        peerName: String = "HTC 5G Hub",
        subtitle: String = "Đã kết nối · Music Video · 48ms",
        peerIsDac: Boolean = true
    ) {
        _previewEvent.value = ConnectionFxEvent(
            id = System.nanoTime(),
            peerName = peerName,
            subtitle = subtitle,
            peerIsDac = peerIsDac
        )
    }

    fun clearPreview() {
        _previewEvent.value = null
    }
}

/**
 * Apple NameDrop-inspired connection animation overlay:
 *  1. Top-center pearlescent glow ignites while the dashboard softly blurs & gently pinches inward.
 *  2. A luminous radial shockwave ring (white -> champagne -> Daybase tangerine -> rose) ripples out.
 *  3. A floating pure-black Dynamic Island pill springs down showing the connected device name & mode.
 *  4. After holding cleanly so the user reads it, the pill collapses smoothly back into the top edge.
 *
 * Designed for both Portrait phones and Landscape TV/Hubs, Android 8.0–15.
 */
@Composable
fun NameDropConnectionHost(
    event: ConnectionFxEvent?,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val view = LocalView.current
    val density = LocalDensity.current

    // Animation channels
    val timeline = remember { Animatable(0f) }        // 0 -> 1 over ~4.0s
    val blurDpAnim = remember { Animatable(0f) }      // 0 -> 16dp (Android 12+)
    val dimAlphaAnim = remember { Animatable(0f) }    // 0 -> 0.38f soft backdrop tint
    val bgScaleAnim = remember { Animatable(1f) }     // 1.0 -> 0.968 -> 1.0 tactile push
    val pillExpandAnim = remember { Animatable(0f) }  // Spring 0 -> 1 -> 0
    var activeEvent by remember { mutableStateOf<ConnectionFxEvent?>(null) }
    var lastPlayedId by remember { mutableLongStateOf(-1L) }

    // Keep displayed text fresh if peerName updates mid-animation (e.g. IP -> real device name)
    LaunchedEffect(event?.peerName, event?.subtitle) {
        if (event != null && activeEvent != null && activeEvent?.id == event.id) {
            activeEvent = event
        }
    }

    LaunchedEffect(event?.id) {
        if (event == null || event.id == lastPlayedId) return@LaunchedEffect
        lastPlayedId = event.id
        activeEvent = event

        // Reset channels cleanly
        timeline.snapTo(0f)
        blurDpAnim.snapTo(0f)
        dimAlphaAnim.snapTo(0f)
        bgScaleAnim.snapTo(1f)
        pillExpandAnim.snapTo(0f)

        // Phase 1 (0 -> 0.65s): Soft depth blur + subtle pinch inward + top orb buildup
        val blurJob = launch {
            blurDpAnim.animateTo(16f, tween(520, easing = FastOutSlowInEasing))
            delay(2250)
            blurDpAnim.animateTo(0f, tween(700, easing = FastOutSlowInEasing))
        }
        val dimJob = launch {
            dimAlphaAnim.animateTo(0.42f, tween(450, easing = FastOutSlowInEasing))
            delay(2300)
            dimAlphaAnim.animateTo(0f, tween(700, easing = FastOutSlowInEasing))
        }
        val scaleJob = launch {
            bgScaleAnim.animateTo(0.965f, tween(480, easing = FastOutSlowInEasing))
            bgScaleAnim.animateTo(
                1f,
                spring(dampingRatio = 0.68f, stiffness = Spring.StiffnessLow)
            )
        }
        // Subtle tactile pulse right as the shockwave bursts
        val hapticJob = launch {
            delay(480)
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
                } else {
                    view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                }
            } catch (_: Exception) {}
        }
        // Phase 2+3: Continuous luminous wave timeline (0 -> 1 over 1850ms)
        val waveJob = launch {
            timeline.animateTo(1f, tween(1850, easing = LinearEasing))
        }
        // Phase 4 (1.28s -> 3.35s): Dynamic Island pill springs out, holds, then retracts
        val pillJob = launch {
            delay(1280)
            pillExpandAnim.animateTo(
                1f,
                spring(
                    dampingRatio = Spring.DampingRatioMediumBouncy,
                    stiffness = Spring.StiffnessMediumLow
                )
            )
            delay(1650)
            pillExpandAnim.animateTo(
                0f,
                tween(460, easing = FastOutSlowInEasing)
            )
        }

        blurJob.join()
        dimJob.join()
        scaleJob.join()
        hapticJob.join()
        waveJob.join()
        pillJob.join()

        activeEvent = null
        onDismiss()
    }

    val isPlaying = activeEvent != null
    val currentBlur = blurDpAnim.value
    val currentDim = dimAlphaAnim.value
    val currentScale = bgScaleAnim.value
    val waveT = timeline.value
    val pillP = pillExpandAnim.value.coerceIn(0f, 1.12f)

    Box(modifier = modifier.fillMaxSize()) {
        // Underlying dashboard with real GPU blur (Android 12+) & gentle physical push scale
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = currentScale
                    scaleY = currentScale
                }
                .let { mod ->
                    if (isPlaying && currentBlur > 0.2f && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        mod.blur(currentBlur.dp)
                    } else {
                        mod
                    }
                }
        ) {
            content()
        }

        // Visual FX overlay (never steals touches once pill disappears)
        if (isPlaying && activeEvent != null) {
            val showingEvent = activeEvent!!

            // Soft darkened backdrop scrim (enhances contrast & gives Android 8–11 the same silky depth feel)
            if (currentDim > 0.005f) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = currentDim))
                )
            }

            // Luminous pearlescent + tangerine + rose-tint shockwave canvas (origin: top center edge)
            if (waveT < 0.995f) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val origin = Offset(size.width / 2f, with(density) { 4.dp.toPx() })
                    val maxRadius = hypot(size.width, size.height) * 1.05f

                    // Stage A: Intense pearlescent orb bloom right at the top notch edge (0 -> 0.55)
                    val orbAlpha = when {
                        waveT < 0.24f -> (waveT / 0.24f).pow(0.75f)
                        waveT < 0.62f -> 1f - ((waveT - 0.24f) / 0.38f)
                        else -> 0f
                    }.coerceIn(0f, 1f)

                    if (orbAlpha > 0.01f) {
                        val orbR = size.width * (0.42f + waveT * 0.65f)
                        // Outer warm rose-tangerine aura
                        drawCircle(
                            brush = Brush.radialGradient(
                                colorStops = arrayOf(
                                    0.00f to Color.White.copy(alpha = 0.96f * orbAlpha),
                                    0.22f to Color(0xFFFFD6B0).copy(alpha = 0.85f * orbAlpha),
                                    0.46f to Color(0xFFFF7A2F).copy(alpha = 0.62f * orbAlpha),
                                    0.72f to Color(0xFFFF3D77).copy(alpha = 0.28f * orbAlpha),
                                    1.00f to Color.Transparent
                                ),
                                center = origin,
                                radius = orbR
                            ),
                            center = origin,
                            radius = orbR
                        )
                    }

                    // Stage B: Sweeping luminous circular shockwave ring (0.20 -> 0.96)
                    if (waveT in 0.18f..0.98f) {
                        val ringT = ((waveT - 0.18f) / 0.80f).coerceIn(0f, 1f)
                        val eased = 1f - (1f - ringT).pow(2.4f)
                        val ringR = eased * maxRadius
                        val ringFade = (1f - ringT).pow(1.25f) * (ringT / 0.10f).coerceAtMost(1f)
                        val thick = with(density) { (110.dp.toPx() * (0.65f + 0.5f * ringT)) }

                        // Broad soft chromatic glow ring
                        if (ringR > 8f) {
                            drawCircle(
                                brush = Brush.radialGradient(
                                    colorStops = arrayOf(
                                        ((ringR - thick) / (ringR + thick)).coerceIn(0f, 0.90f) to Color.Transparent,
                                        ((ringR - thick * 0.30f) / (ringR + thick)).coerceIn(0f, 0.94f) to Color(0xFFFF3D77).copy(alpha = 0.34f * ringFade),
                                        (ringR / (ringR + thick)).coerceIn(0f, 0.96f) to Color(0xFFFF7A2F).copy(alpha = 0.58f * ringFade),
                                        ((ringR + thick * 0.18f) / (ringR + thick)).coerceIn(0f, 0.98f) to Color.White.copy(alpha = 0.88f * ringFade),
                                        1.00f to Color.Transparent
                                    ),
                                    center = origin,
                                    radius = ringR + thick
                                ),
                                center = origin,
                                radius = ringR + thick
                            )

                            // Crisp bright inner shockwave crest line
                            drawCircle(
                                color = Color.White.copy(alpha = 0.72f * ringFade),
                                center = origin,
                                radius = ringR,
                                style = Stroke(width = with(density) { (16.dp.toPx() * (1f - ringT * 0.5f)).coerceAtLeast(2f) })
                            )
                        }
                    }

                    // Stage C: Top specular horizontal edge gleam
                    val edgeGlowAlpha = (1f - (waveT / 0.70f)).coerceIn(0f, 1f) * (waveT / 0.15f).coerceAtMost(1f)
                    if (edgeGlowAlpha > 0.01f) {
                        val edgeR = size.width * 0.58f
                        drawCircle(
                            brush = Brush.radialGradient(
                                colorStops = arrayOf(
                                    0.0f to Color.White.copy(alpha = 0.80f * edgeGlowAlpha),
                                    0.5f to Color(0xFFFF9A5A).copy(alpha = 0.30f * edgeGlowAlpha),
                                    1.0f to Color.Transparent
                                ),
                                center = Offset(size.width / 2f, 0f),
                                radius = edgeR
                            ),
                            center = Offset(size.width / 2f, 0f),
                            radius = edgeR
                        )
                    }
                }
            }

            // Stage D: Floating Dynamic Island Pill announcing the connected peer!
            if (pillP > 0.01f) {
                val pClamped = pillP.coerceIn(0f, 1f)
                BoxWithConstraints(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 18.dp),
                    contentAlignment = Alignment.TopCenter
                ) {
                    val targetW = (maxWidth - 32.dp).coerceIn(248.dp, 400.dp)
                    val curW = 54.dp + (targetW - 54.dp) * pillP.coerceIn(0f, 1.04f)
                    val curH = 34.dp + (74.dp - 34.dp) * pillP.coerceIn(0f, 1.04f)
                    val yOffset = (-26).dp + (28.dp * pClamped)
                    val contentAlpha = ((pClamped - 0.32f) / 0.45f).coerceIn(0f, 1f)

                    Box(
                        modifier = Modifier
                            .offset(y = yOffset)
                            .width(curW)
                            .height(curH)
                            .alpha((pClamped * 1.6f).coerceIn(0f, 1f))
                            .clip(RoundedCornerShape(50))
                            .background(Color(0xFF0A0A0C))
                            .border(
                                width = 1.2.dp,
                                brush = Brush.linearGradient(
                                    listOf(
                                        Color.White.copy(alpha = 0.55f),
                                        Color(0xFFFF7A2F).copy(alpha = 0.85f),
                                        Color(0xFFFF3D77).copy(alpha = 0.45f)
                                    )
                                ),
                                shape = RoundedCornerShape(50)
                            )
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null
                            ) {
                                // Tap pill to dismiss cleanly early
                                activeEvent = null
                                onDismiss()
                            }
                            .padding(horizontal = 14.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .alpha(contentAlpha),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            // Left circular glowing device badge
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(CircleShape)
                                    .background(
                                        Brush.linearGradient(
                                            listOf(Color(0xFFFF8F4C), Color(0xFFFF5E1A))
                                        )
                                    )
                                    .border(1.5.dp, Color.White.copy(alpha = 0.35f), CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = if (showingEvent.peerIsDac) Icons.Default.Usb else Icons.Default.Wifi,
                                    contentDescription = null,
                                    tint = Color(0xFF140B04),
                                    modifier = Modifier.size(22.dp)
                                )
                            }

                            Spacer(Modifier.width(12.dp))

                            // Center bold peer name + Connected subtitle
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = showingEvent.peerName,
                                    color = Color(0xFFF5F5F7),
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = showingEvent.subtitle,
                                    color = Color(0xFFA1A1A6),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            Spacer(Modifier.width(10.dp))

                            // Right circular Connected checkmark badge
                            Box(
                                modifier = Modifier
                                    .size(30.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xFF232327))
                                    .border(1.dp, Color.White.copy(alpha = 0.22f), CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Check,
                                    contentDescription = "Connected",
                                    tint = Color(0xFFFF7A2F),
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Helper to watch Sender & Receiver connection state and emit a [ConnectionFxEvent]
 * strictly on `false -> true` transitions (or when [ConnectionFxController.triggerPreview] is called).
 */
@Composable
fun rememberConnectionFxState(
    role: AppRole,
    senderConnected: Boolean,
    senderTargetName: String,
    senderRemoteDacName: String?,
    receiverSenderConnected: Boolean,
    receiverSenderName: String,
    receiverSenderIp: String,
    activeProfileLabel: String,
    previewEvent: ConnectionFxEvent?
): Pair<ConnectionFxEvent?, () -> Unit> {
    var activeFx by remember { mutableStateOf<ConnectionFxEvent?>(null) }
    var prevSenderConn by remember { mutableStateOf(senderConnected) }
    var prevReceiverConn by remember { mutableStateOf(receiverSenderConnected) }

    LaunchedEffect(role, senderConnected) {
        if (role == AppRole.SENDER && !prevSenderConn && senderConnected) {
            activeFx = ConnectionFxEvent(
                id = System.nanoTime(),
                peerName = senderTargetName.ifBlank { "Máy nhận DAC" },
                subtitle = "Connected · ${senderRemoteDacName?.takeIf { it.isNotBlank() } ?: activeProfileLabel}",
                peerIsDac = true
            )
        }
        prevSenderConn = senderConnected
    }

    LaunchedEffect(role, receiverSenderConnected) {
        if (role == AppRole.RECEIVER && !prevReceiverConn && receiverSenderConnected) {
            activeFx = ConnectionFxEvent(
                id = System.nanoTime(),
                peerName = receiverSenderName.ifBlank { receiverSenderIp.ifBlank { "Thiết bị phát" } },
                subtitle = "Connected · $activeProfileLabel",
                peerIsDac = false
            )
        }
        prevReceiverConn = receiverSenderConnected
    }

    // Smoothly upgrade Receiver pill text once real senderName arrives inside STREAM_HEADER
    LaunchedEffect(receiverSenderName) {
        val cur = activeFx
        if (role == AppRole.RECEIVER && cur != null && !cur.peerIsDac && receiverSenderName.isNotBlank()) {
            activeFx = cur.copy(peerName = receiverSenderName)
        }
    }

    // Smoothly upgrade Sender pill subtitle once real DAC name arrives inside RECEIVER_STATUS
    LaunchedEffect(senderRemoteDacName) {
        val cur = activeFx
        if (role == AppRole.SENDER && cur != null && cur.peerIsDac && !senderRemoteDacName.isNullOrBlank()) {
            activeFx = cur.copy(subtitle = "Connected · $senderRemoteDacName · $activeProfileLabel")
        }
    }

    val current = previewEvent ?: activeFx
    val clear: () -> Unit = {
        if (previewEvent != null) ConnectionFxController.clearPreview()
        activeFx = null
    }
    return current to clear
}
