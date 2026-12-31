package com.wifihires.audio.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wifihires.audio.model.AppRole

private val LineOrange = Color(0xFFFF7A2F)
private val LineOrangeSoft = Color(0x99FF7A2F)
private val LineOrangeDim = Color(0x55FF7A2F)
private val DiagramBg = Color(0xFF101012)
private val DiagramBorder = Color(0x38FF7A2F)

/**
 * Full-width, compact orange line-art signal-flow schematic clearly showing
 * whether THIS device is currently acting as Sender (MÁY PHÁT) or Receiver (MÁY NHẬN DAC).
 *
 * Height is intentionally compact (78dp) — smaller than the USB DAC Direct Bento tile (126-144dp).
 */
@Composable
fun RoleLineArtDiagram(
    role: AppRole,
    isActive: Boolean,
    modifier: Modifier = Modifier
) {
    val infiniteTransition = rememberInfiniteTransition(label = "roleLineFlow")
    val pulse by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = if (isActive) 1500 else 2800, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "pulsePos"
    )

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(78.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(DiagramBg)
            .border(1.dp, DiagramBorder, RoundedCornerShape(18.dp))
            .padding(horizontal = 16.dp, vertical = 8.dp)
    ) {
        AnimatedContent(
            targetState = role,
            transitionSpec = { fadeIn(tween(240)) togetherWith fadeOut(tween(180)) },
            label = "roleDiagramTransition"
        ) { currentRole ->
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                ) {
                    val cy = size.height * 0.52f
                    val w = size.width
                    val strokeMain = 2.0.dp.toPx()
                    val strokeSub = 1.5.dp.toPx()
                    val dashEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx()), 0f)

                    if (currentRole == AppRole.SENDER) {
                        // Horizontal centers across full width
                        val xSource = w * 0.08f
                        val xSender = w * 0.34f
                        val xWifi = w * 0.61f
                        val xDac = w * 0.80f
                        val xSpeaker = w * 0.93f

                        // Connecting flow lines
                        drawLine(
                            color = LineOrangeSoft,
                            start = Offset(xSource + 20.dp.toPx(), cy),
                            end = Offset(xSender - 30.dp.toPx(), cy),
                            strokeWidth = strokeSub,
                            cap = StrokeCap.Round
                        )
                        drawLine(
                            color = LineOrange,
                            start = Offset(xSender + 30.dp.toPx(), cy),
                            end = Offset(xWifi - 20.dp.toPx(), cy),
                            strokeWidth = strokeSub,
                            pathEffect = dashEffect,
                            cap = StrokeCap.Round
                        )
                        drawLine(
                            color = LineOrangeSoft,
                            start = Offset(xWifi + 20.dp.toPx(), cy),
                            end = Offset(xDac - 20.dp.toPx(), cy),
                            strokeWidth = strokeSub,
                            pathEffect = dashEffect,
                            cap = StrokeCap.Round
                        )
                        drawLine(
                            color = LineOrangeDim,
                            start = Offset(xDac + 20.dp.toPx(), cy),
                            end = Offset(xSpeaker - 16.dp.toPx(), cy),
                            strokeWidth = strokeSub,
                            cap = StrokeCap.Round
                        )

                        // Animated traveling audio pulse dot along the whole path
                        val px = xSource + (xSpeaker - xSource) * pulse
                        drawCircle(
                            color = LineOrange.copy(alpha = 0.28f),
                            radius = 7.dp.toPx(),
                            center = Offset(px, cy)
                        )
                        drawCircle(
                            color = LineOrange,
                            radius = 3.dp.toPx(),
                            center = Offset(px, cy)
                        )

                        // Node 1: Music Note / App Source
                        drawMusicNoteIcon(Offset(xSource, cy), LineOrangeSoft, strokeSub)

                        // Node 2: THIS DEVICE (Highlighted active Sender!)
                        drawDeviceBox(
                            center = Offset(xSender, cy),
                            boxW = 50.dp.toPx(),
                            boxH = 30.dp.toPx(),
                            color = LineOrange,
                            strokeWidth = strokeMain,
                            highlighted = true,
                            withEqBars = true
                        )

                        // Node 3: Wi-Fi waves icon
                        drawWifiArcs(Offset(xWifi, cy + 5.dp.toPx()), LineOrange, strokeSub, pulse)

                        // Node 4: Remote USB DAC box (subtle line art)
                        drawDacBox(
                            center = Offset(xDac, cy),
                            boxW = 32.dp.toPx(),
                            boxH = 22.dp.toPx(),
                            color = LineOrangeSoft,
                            strokeWidth = strokeSub,
                            highlighted = false
                        )

                        // Node 5: Remote Speaker
                        drawSpeakerIcon(Offset(xSpeaker, cy), LineOrangeDim, strokeSub, withWaves = true)
                    } else {
                        // RECEIVER MODE: Remote Sender -> Wi-Fi -> [THIS DEVICE · ACTIVE] -> USB -> DAC -> Speaker
                        val xRemote = w * 0.08f
                        val xWifi = w * 0.28f
                        val xHub = w * 0.50f
                        val xDac = w * 0.74f
                        val xSpeaker = w * 0.93f

                        // Connecting flow lines
                        drawLine(
                            color = LineOrangeDim,
                            start = Offset(xRemote + 22.dp.toPx(), cy),
                            end = Offset(xWifi - 20.dp.toPx(), cy),
                            strokeWidth = strokeSub,
                            pathEffect = dashEffect,
                            cap = StrokeCap.Round
                        )
                        drawLine(
                            color = LineOrangeSoft,
                            start = Offset(xWifi + 20.dp.toPx(), cy),
                            end = Offset(xHub - 30.dp.toPx(), cy),
                            strokeWidth = strokeSub,
                            pathEffect = dashEffect,
                            cap = StrokeCap.Round
                        )
                        drawLine(
                            color = LineOrange,
                            start = Offset(xHub + 30.dp.toPx(), cy),
                            end = Offset(xDac - 22.dp.toPx(), cy),
                            strokeWidth = strokeMain,
                            cap = StrokeCap.Round
                        )
                        drawLine(
                            color = LineOrange,
                            start = Offset(xDac + 22.dp.toPx(), cy),
                            end = Offset(xSpeaker - 16.dp.toPx(), cy),
                            strokeWidth = strokeMain,
                            cap = StrokeCap.Round
                        )

                        // Animated traveling audio pulse dot along the whole path
                        val px = xRemote + (xSpeaker - xRemote) * pulse
                        drawCircle(
                            color = LineOrange.copy(alpha = 0.28f),
                            radius = 7.dp.toPx(),
                            center = Offset(px, cy)
                        )
                        drawCircle(
                            color = LineOrange,
                            radius = 3.dp.toPx(),
                            center = Offset(px, cy)
                        )

                        // Node 1: Remote Sender device
                        drawDeviceBox(
                            center = Offset(xRemote, cy),
                            boxW = 34.dp.toPx(),
                            boxH = 24.dp.toPx(),
                            color = LineOrangeDim,
                            strokeWidth = strokeSub,
                            highlighted = false,
                            withEqBars = false
                        )

                        // Node 2: Wi-Fi arcs
                        drawWifiArcs(Offset(xWifi, cy + 5.dp.toPx()), LineOrangeSoft, strokeSub, pulse)

                        // Node 3: THIS DEVICE (Highlighted active Receiver Hub!)
                        drawReceiverHubBox(
                            center = Offset(xHub, cy),
                            boxW = 50.dp.toPx(),
                            boxH = 28.dp.toPx(),
                            color = LineOrange,
                            strokeWidth = strokeMain
                        )

                        // Node 4: USB DAC box (solid active orange!)
                        drawDacBox(
                            center = Offset(xDac, cy),
                            boxW = 36.dp.toPx(),
                            boxH = 24.dp.toPx(),
                            color = LineOrange,
                            strokeWidth = strokeMain,
                            highlighted = true
                        )

                        // Node 5: Speaker + active sound waves
                        drawSpeakerIcon(Offset(xSpeaker, cy), LineOrange, strokeMain, withWaves = true)
                    }
                }

                // Ultra-compact label strip underneath the schematic
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (currentRole == AppRole.SENDER) {
                        DiagramCaption("NGUỒN NHẠC", active = false, modifier = Modifier.weight(0.95f))
                        DiagramCaption("● THIẾT BỊ NÀY · MÁY PHÁT", active = true, modifier = Modifier.weight(1.75f))
                        DiagramCaption("WI-FI HI-RES", active = false, modifier = Modifier.weight(1.1f))
                        DiagramCaption("DAC / LOA", active = false, modifier = Modifier.weight(1.1f))
                    } else {
                        DiagramCaption("MÁY PHÁT", active = false, modifier = Modifier.weight(0.9f))
                        DiagramCaption("WI-FI", active = false, modifier = Modifier.weight(0.8f))
                        DiagramCaption("● THIẾT BỊ NÀY · MÁY NHẬN DAC", active = true, modifier = Modifier.weight(1.85f))
                        DiagramCaption("USB DAC → LOA", active = false, modifier = Modifier.weight(1.25f))
                    }
                }
            }
        }
    }
}

@Composable
private fun DiagramCaption(
    text: String,
    active: Boolean,
    modifier: Modifier = Modifier
) {
    Text(
        text = text,
        color = if (active) LineOrange else LineOrange.copy(alpha = 0.58f),
        fontSize = 9.5.sp,
        fontWeight = if (active) FontWeight.ExtraBold else FontWeight.SemiBold,
        letterSpacing = 0.6.sp,
        textAlign = TextAlign.Center,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier
    )
}

private fun DrawScope.drawMusicNoteIcon(center: Offset, color: Color, strokeWidth: Float) {
    val r = 4.dp.toPx()
    drawCircle(
        color = color,
        radius = r,
        center = Offset(center.x - 4.dp.toPx(), center.y + 6.dp.toPx()),
        style = Stroke(width = strokeWidth)
    )
    drawCircle(
        color = color,
        radius = r,
        center = Offset(center.x + 6.dp.toPx(), center.y + 3.dp.toPx()),
        style = Stroke(width = strokeWidth)
    )
    val path = Path().apply {
        moveTo(center.x - 4.dp.toPx() + r, center.y + 6.dp.toPx())
        lineTo(center.x - 4.dp.toPx() + r, center.y - 8.dp.toPx())
        lineTo(center.x + 6.dp.toPx() + r, center.y - 11.dp.toPx())
        lineTo(center.x + 6.dp.toPx() + r, center.y + 3.dp.toPx())
    }
    drawPath(path, color = color, style = Stroke(width = strokeWidth, cap = StrokeCap.Round, join = StrokeJoin.Round))
}

private fun DrawScope.drawDeviceBox(
    center: Offset,
    boxW: Float,
    boxH: Float,
    color: Color,
    strokeWidth: Float,
    highlighted: Boolean,
    withEqBars: Boolean
) {
    val topLeft = Offset(center.x - boxW / 2f, center.y - boxH / 2f)
    if (highlighted) {
        // Subtle outer glow frame
        drawRoundRect(
            color = color.copy(alpha = 0.14f),
            topLeft = Offset(topLeft.x - 4.dp.toPx(), topLeft.y - 4.dp.toPx()),
            size = Size(boxW + 8.dp.toPx(), boxH + 8.dp.toPx()),
            cornerRadius = CornerRadius(10.dp.toPx())
        )
        drawRoundRect(
            color = color.copy(alpha = 0.12f),
            topLeft = topLeft,
            size = Size(boxW, boxH),
            cornerRadius = CornerRadius(7.dp.toPx())
        )
    }
    drawRoundRect(
        color = color,
        topLeft = topLeft,
        size = Size(boxW, boxH),
        cornerRadius = CornerRadius(7.dp.toPx()),
        style = Stroke(width = strokeWidth)
    )
    if (withEqBars) {
        val heights = floatArrayOf(0.28f, 0.56f, 0.40f, 0.64f, 0.32f)
        val spacing = boxW / (heights.size + 2)
        val startX = topLeft.x + spacing * 1.5f
        heights.forEachIndexed { idx, frac ->
            val halfH = (boxH * frac) / 2f
            val bx = startX + idx * spacing
            drawLine(
                color = color,
                start = Offset(bx, center.y - halfH),
                end = Offset(bx, center.y + halfH),
                strokeWidth = 2.dp.toPx(),
                cap = StrokeCap.Round
            )
        }
    } else {
        drawLine(
            color = color,
            start = Offset(center.x - 6.dp.toPx(), center.y + boxH / 2f + 4.dp.toPx()),
            end = Offset(center.x + 6.dp.toPx(), center.y + boxH / 2f + 4.dp.toPx()),
            strokeWidth = strokeWidth,
            cap = StrokeCap.Round
        )
    }
}

private fun DrawScope.drawReceiverHubBox(
    center: Offset,
    boxW: Float,
    boxH: Float,
    color: Color,
    strokeWidth: Float
) {
    val topLeft = Offset(center.x - boxW / 2f, center.y - boxH / 2f)
    // Soft tangerine glow halo
    drawRoundRect(
        color = color.copy(alpha = 0.14f),
        topLeft = Offset(topLeft.x - 4.dp.toPx(), topLeft.y - 4.dp.toPx()),
        size = Size(boxW + 8.dp.toPx(), boxH + 8.dp.toPx()),
        cornerRadius = CornerRadius(10.dp.toPx())
    )
    drawRoundRect(
        color = color.copy(alpha = 0.12f),
        topLeft = topLeft,
        size = Size(boxW, boxH),
        cornerRadius = CornerRadius(7.dp.toPx())
    )
    drawRoundRect(
        color = color,
        topLeft = topLeft,
        size = Size(boxW, boxH),
        cornerRadius = CornerRadius(7.dp.toPx()),
        style = Stroke(width = strokeWidth)
    )
    // Center audio wave line inside receiver hub
    val p = Path().apply {
        moveTo(topLeft.x + 8.dp.toPx(), center.y)
        lineTo(center.x - 8.dp.toPx(), center.y)
        lineTo(center.x - 4.dp.toPx(), center.y - 6.dp.toPx())
        lineTo(center.x + 1.dp.toPx(), center.y + 6.dp.toPx())
        lineTo(center.x + 5.dp.toPx(), center.y - 3.dp.toPx())
        lineTo(center.x + 9.dp.toPx(), center.y)
        lineTo(topLeft.x + boxW - 8.dp.toPx(), center.y)
    }
    drawPath(p, color = color, style = Stroke(width = 1.8.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
    // Tiny top status dot
    drawCircle(
        color = color,
        radius = 2.dp.toPx(),
        center = Offset(topLeft.x + 7.dp.toPx(), topLeft.y + 6.dp.toPx())
    )
}

private fun DrawScope.drawWifiArcs(
    base: Offset,
    color: Color,
    strokeWidth: Float,
    pulse: Float
) {
    val radii = listOf(6.dp.toPx(), 11.dp.toPx(), 16.dp.toPx())
    radii.forEachIndexed { idx, r ->
        val waveGlow = (1f - kotlin.math.abs(((pulse * 3f) % 3f) - idx)).coerceIn(0f, 1f)
        drawArc(
            color = color.copy(alpha = (0.45f + 0.55f * waveGlow).coerceIn(0f, 1f)),
            startAngle = -140f,
            sweepAngle = 100f,
            useCenter = false,
            topLeft = Offset(base.x - r, base.y - r),
            size = Size(r * 2f, r * 2f),
            style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
        )
    }
    drawCircle(color = color, radius = 2.dp.toPx(), center = base)
}

private fun DrawScope.drawDacBox(
    center: Offset,
    boxW: Float,
    boxH: Float,
    color: Color,
    strokeWidth: Float,
    highlighted: Boolean
) {
    val topLeft = Offset(center.x - boxW / 2f, center.y - boxH / 2f)
    if (highlighted) {
        drawRoundRect(
            color = color.copy(alpha = 0.14f),
            topLeft = topLeft,
            size = Size(boxW, boxH),
            cornerRadius = CornerRadius(5.dp.toPx())
        )
    }
    drawRoundRect(
        color = color,
        topLeft = topLeft,
        size = Size(boxW, boxH),
        cornerRadius = CornerRadius(5.dp.toPx()),
        style = Stroke(width = strokeWidth)
    )
    // USB plug prongs on left edge
    drawLine(
        color = color,
        start = Offset(topLeft.x - 4.dp.toPx(), center.y - 4.dp.toPx()),
        end = Offset(topLeft.x, center.y - 4.dp.toPx()),
        strokeWidth = strokeWidth,
        cap = StrokeCap.Round
    )
    drawLine(
        color = color,
        start = Offset(topLeft.x - 4.dp.toPx(), center.y + 4.dp.toPx()),
        end = Offset(topLeft.x, center.y + 4.dp.toPx()),
        strokeWidth = strokeWidth,
        cap = StrokeCap.Round
    )
    // Tiny inner chip square
    val chip = 8.dp.toPx()
    drawRoundRect(
        color = color,
        topLeft = Offset(center.x - chip / 2f, center.y - chip / 2f),
        size = Size(chip, chip),
        cornerRadius = CornerRadius(2.dp.toPx()),
        style = Stroke(width = 1.4.dp.toPx())
    )
}

private fun DrawScope.drawSpeakerIcon(
    center: Offset,
    color: Color,
    strokeWidth: Float,
    withWaves: Boolean
) {
    val path = Path().apply {
        moveTo(center.x - 10.dp.toPx(), center.y - 4.dp.toPx())
        lineTo(center.x - 5.dp.toPx(), center.y - 4.dp.toPx())
        lineTo(center.x + 1.dp.toPx(), center.y - 9.dp.toPx())
        lineTo(center.x + 1.dp.toPx(), center.y + 9.dp.toPx())
        lineTo(center.x - 5.dp.toPx(), center.y + 4.dp.toPx())
        lineTo(center.x - 10.dp.toPx(), center.y + 4.dp.toPx())
        close()
    }
    drawPath(path, color = color, style = Stroke(width = strokeWidth, cap = StrokeCap.Round, join = StrokeJoin.Round))
    if (withWaves) {
        val r1 = 6.dp.toPx()
        val r2 = 11.dp.toPx()
        drawArc(
            color = color,
            startAngle = -55f,
            sweepAngle = 110f,
            useCenter = false,
            topLeft = Offset(center.x + 1.dp.toPx() - r1, center.y - r1),
            size = Size(r1 * 2f, r1 * 2f),
            style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
        )
        drawArc(
            color = color.copy(alpha = 0.72f),
            startAngle = -55f,
            sweepAngle = 110f,
            useCenter = false,
            topLeft = Offset(center.x + 1.dp.toPx() - r2, center.y - r2),
            size = Size(r2 * 2f, r2 * 2f),
            style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
        )
    }
}
