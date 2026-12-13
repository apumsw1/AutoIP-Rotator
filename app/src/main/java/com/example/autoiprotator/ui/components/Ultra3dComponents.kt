package com.example.autoiprotator.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ListAlt
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.autoiprotator.model.MainNavTab
import com.example.autoiprotator.model.TrafficMetrics
import com.example.autoiprotator.model.TunnelStatus
import com.example.autoiprotator.model.formatBytesPerSec
import com.example.autoiprotator.model.formatDurationHms
import com.example.autoiprotator.model.formatTotalUsage
import com.example.autoiprotator.ui.theme.JetBrainsMonoFontFamily
import com.example.autoiprotator.ui.theme.SpaceGroteskFontFamily
import com.example.autoiprotator.ui.theme.Ultra3dThemeColors
import kotlin.math.hypot

/**
 * Full-screen deep crimson / obsidian-red 3D perspective floor + volumetric lighting backdrop
 * with radial energy wave expanding from the central 3D Connect dome.
 */
@Composable
fun Ultra3dWaveBackdrop(
    colors: Ultra3dThemeColors,
    waveSeq: Long,
    waveTargetConnected: Boolean,
    shieldCenterRoot: Offset,
    animationsEnabled: Boolean,
    modifier: Modifier = Modifier
) {
    val waveProgress = remember { Animatable(0f) }
    val waveActive = remember { mutableStateOf(false) }

    LaunchedEffect(waveSeq) {
        if (waveSeq > 0L && animationsEnabled) {
            waveActive.value = true
            waveProgress.snapTo(0f)
            waveProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 820, easing = FastOutSlowInEasing)
            )
            waveActive.value = false
        }
    }

    val infiniteTransition = rememberInfiniteTransition(label = "bgPulse")
    val ambientGlowPhase by infiniteTransition.animateFloat(
        initialValue = 0.78f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2400, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "ambientGlow"
    )

    Canvas(modifier = modifier.fillMaxSize()) {
        drawRect(
            brush = Brush.verticalGradient(
                colors = listOf(colors.bgTop, colors.bgMiddle, colors.bgBottom)
            )
        )

        val origin = if (shieldCenterRoot.x > 0f && shieldCenterRoot.y > 0f) {
            shieldCenterRoot
        } else {
            Offset(size.width * 0.5f, size.height * 0.34f)
        }

        val glowFactor = if (animationsEnabled) ambientGlowPhase else 0.88f
        val connectedBoost = 0.16f * colors.connectedGlowStrength
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    colors.accent.copy(alpha = (0.28f + connectedBoost) * glowFactor),
                    colors.accentDim.copy(alpha = 0.20f),
                    Color.Transparent
                ),
                center = origin,
                radius = size.maxDimension * 0.68f
            ),
            radius = size.maxDimension * 0.68f,
            center = origin
        )

        // 3D perspective receding horizon grid
        val horizonY = size.height * 0.28f
        val vanishX = size.width * 0.5f
        val gridAlpha = 0.08f + (0.04f * colors.connectedGlowStrength)

        for (i in -6..6) {
            val topX = vanishX + i * (size.width * 0.06f)
            val botX = vanishX + i * (size.width * 0.22f)
            drawLine(
                color = colors.borderGlow.copy(alpha = gridAlpha),
                start = Offset(topX, horizonY),
                end = Offset(botX, size.height),
                strokeWidth = 1.2f
            )
        }
        var rowStep = 14f
        var yPos = horizonY
        while (yPos < size.height) {
            drawLine(
                color = colors.borderGlow.copy(alpha = gridAlpha * 0.85f),
                start = Offset(0f, yPos),
                end = Offset(size.width, yPos),
                strokeWidth = 1f
            )
            yPos += rowStep
            rowStep *= 1.22f
        }

        if (waveActive.value) {
            val p = waveProgress.value
            val maxR = hypot(size.width, size.height)
            val currentR = maxR * p
            val waveColor = if (waveTargetConnected) colors.accentGlow else colors.accent
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        colors.accentDim.copy(alpha = 0.25f * (1f - p)),
                        waveColor.copy(alpha = 0.42f * (1f - p)),
                        Color.Transparent
                    ),
                    center = origin,
                    radius = currentR.coerceAtLeast(1f)
                ),
                radius = currentR.coerceAtLeast(1f),
                center = origin
            )
            drawCircle(
                color = waveColor.copy(alpha = (1f - p) * 0.85f),
                radius = currentR,
                center = origin,
                style = Stroke(width = (10f * (1f - p)).coerceAtLeast(2f))
            )
        }
    }
}

/**
 * True extruded 3D metallic crimson panel:
 * Renders a solid 3D extruded lower edge slab + top specular highlight bevel + deep drop shadow.
 */
@Composable
fun Metallic3dPanel(
    colors: Ultra3dThemeColors,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 16.dp,
    highlighted: Boolean = false,
    extrudeDepth: Dp = 5.dp,
    content: @Composable BoxScope.() -> Unit
) {
    val shape = RoundedCornerShape(cornerRadius)
    val borderBrush = Brush.verticalGradient(
        colors = listOf(
            if (highlighted) colors.panelHighlight else colors.panelHighlight.copy(alpha = 0.65f),
            colors.accent.copy(alpha = if (highlighted) 0.92f else 0.36f),
            colors.panelShadow
        )
    )

    Box(
        modifier = modifier
            .padding(bottom = extrudeDepth)
    ) {
        // 3D Extruded Bottom Lip / Depth Slab
        Box(
            modifier = Modifier
                .matchParentSize()
                .offset(y = extrudeDepth)
                .shadow(
                    elevation = if (highlighted) 16.dp else 10.dp,
                    shape = shape,
                    ambientColor = colors.accent,
                    spotColor = colors.accent
                )
                .clip(shape)
                .background(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            colors.accentDim.copy(alpha = 0.95f),
                            colors.panelShadow
                        )
                    )
                )
                .border(1.dp, colors.panelShadow, shape)
        )

        // Elevated Top Metallic Face
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            if (highlighted) colors.accentDim.copy(alpha = 0.96f) else colors.panelTop,
                            colors.panelBottom
                        )
                    )
                )
                .border(width = if (highlighted) 1.6.dp else 1.1.dp, brush = borderBrush, shape = shape),
            content = content
        )
    }
}

/**
 * True 3D Glossy Crimson Dome & Tilted Orbital Gyro Rings Connect Medallion:
 * - Physical 3D bottom extrusion cylinder & soft ground shadow
 * - Dual tilted 3D elliptical orbital rings
 * - Off-center radial dome specular shine
 * - Physical Z-press compression on tap
 */
@Composable
fun CentralShieldConnectButton(
    tunnelStatus: TunnelStatus,
    colors: Ultra3dThemeColors,
    animationsEnabled: Boolean,
    onShieldCenterMeasured: (Offset) -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isBusy = tunnelStatus == TunnelStatus.CONNECTING ||
        tunnelStatus == TunnelStatus.AUTO_SELECTING ||
        tunnelStatus == TunnelStatus.DISCONNECTING
    val isConnected = tunnelStatus.isConnectedAny
    val isWarning = tunnelStatus == TunnelStatus.CONNECTED_NO_INTERNET
    val isError = tunnelStatus == TunnelStatus.ERROR

    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (isPressed) 0.94f else 1f,
        animationSpec = tween(durationMillis = 120),
        label = "pressScale"
    )
    val pressSinkY by animateDpAsState(
        targetValue = if (isPressed) 5.dp else 0.dp,
        animationSpec = tween(durationMillis = 120),
        label = "pressSinkY"
    )

    val ringColor by animateColorAsState(
        targetValue = when {
            isWarning -> colors.warningAmber
            isError -> colors.accent
            isConnected -> colors.accentGlow
            isBusy -> colors.accentGlow
            else -> colors.accent
        },
        animationSpec = tween(350),
        label = "shieldRingColor"
    )

    val infiniteTransition = rememberInfiniteTransition(label = "shieldEnergy")
    val outerRotation by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = if (isBusy) 1400 else 6500, easing = LinearEasing)
        ),
        label = "outerRot"
    )
    val innerRotation by infiniteTransition.animateFloat(
        initialValue = 360f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = if (isBusy) 2000 else 9000, easing = LinearEasing)
        ),
        label = "innerRot"
    )
    val pulse by infiniteTransition.animateFloat(
        initialValue = 0.97f,
        targetValue = if (isConnected || isBusy) 1.07f else 1.02f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1150, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "shieldPulse"
    )

    val labelText = when (tunnelStatus) {
        TunnelStatus.DISCONNECTED -> "CONNECT"
        TunnelStatus.AUTO_SELECTING,
        TunnelStatus.CONNECTING -> "CONNECTING"
        TunnelStatus.CONNECTED,
        TunnelStatus.CONNECTED_NO_INTERNET -> "CONNECTED"
        TunnelStatus.DISCONNECTING -> "DISCONNECTING"
        TunnelStatus.ERROR -> "ERROR"
    }

    val subLabel = when (tunnelStatus) {
        TunnelStatus.DISCONNECTED -> "TAP TO CONNECT"
        TunnelStatus.CONNECTED -> "TAP TO DISCONNECT"
        TunnelStatus.CONNECTED_NO_INTERNET -> "NO INTERNET"
        TunnelStatus.ERROR -> "TAP TO RETRY"
        else -> "PLEASE WAIT"
    }

    val effectivePulse = if (animationsEnabled) pulse else 1f
    val rotA = if (animationsEnabled) outerRotation else 0f
    val rotB = if (animationsEnabled) innerRotation else 0f

    Box(
        modifier = modifier
            .size(226.dp)
            .scale(pressScale)
            .onGloballyPositioned { coords ->
                val pos = coords.positionInRoot()
                onShieldCenterMeasured(
                    Offset(
                        pos.x + coords.size.width / 2f,
                        pos.y + coords.size.height / 2f
                    )
                )
            }
            .clickable(
                enabled = !isBusy,
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val center = Offset(size.width / 2f, size.height / 2f)
            val baseRadius = size.minDimension * 0.44f * effectivePulse

            // Volumetric external aura
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        ringColor.copy(alpha = if (isConnected) 0.58f else 0.32f),
                        colors.accent.copy(alpha = if (isConnected) 0.24f else 0.10f),
                        Color.Transparent
                    ),
                    center = center,
                    radius = baseRadius * 1.28f
                ),
                radius = baseRadius * 1.28f,
                center = center
            )

            // Elliptical 3D ground shadow cast under the hovering shield sphere
            drawOval(
                brush = Brush.radialGradient(
                    colors = listOf(Color.Black.copy(alpha = 0.72f), Color.Transparent),
                    center = Offset(center.x, center.y + baseRadius * 0.95f),
                    radius = baseRadius * 0.85f
                ),
                topLeft = Offset(center.x - baseRadius * 0.78f, center.y + baseRadius * 0.76f),
                size = Size(baseRadius * 1.56f, baseRadius * 0.34f)
            )

            // Outer rotating segmented 3D orbital energy ring
            rotate(degrees = rotA, pivot = center) {
                val arcSize = Size(baseRadius * 2f, baseRadius * 2f)
                val topLeft = Offset(center.x - baseRadius, center.y - baseRadius)
                for (i in 0 until 4) {
                    drawArc(
                        color = ringColor.copy(alpha = if (isConnected) 1.0f else 0.88f),
                        startAngle = i * 90f + 10f,
                        sweepAngle = 58f,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = Stroke(width = 4.4.dp.toPx(), cap = StrokeCap.Round)
                    )
                }
            }

            // 3D Tilted Gyroscope Orbit Ring (3D perspective foreshortened ellipse)
            rotate(degrees = 24f + rotB * 0.25f, pivot = center) {
                val rx = baseRadius * 1.04f
                val ry = baseRadius * 0.52f
                drawOval(
                    color = colors.panelHighlight.copy(alpha = if (isConnected) 0.55f else 0.32f),
                    topLeft = Offset(center.x - rx, center.y - ry),
                    size = Size(rx * 2f, ry * 2f),
                    style = Stroke(width = 2.dp.toPx())
                )
            }

            // Counter-rotating inner orbital ring
            rotate(degrees = rotB, pivot = center) {
                val r2 = baseRadius * 0.84f
                val arcSize2 = Size(r2 * 2f, r2 * 2f)
                val topLeft2 = Offset(center.x - r2, center.y - r2)
                for (i in 0 until 6) {
                    drawArc(
                        color = colors.panelHighlight.copy(alpha = if (isConnected) 0.92f else 0.70f),
                        startAngle = i * 60f + 8f,
                        sweepAngle = 32f,
                        useCenter = false,
                        topLeft = topLeft2,
                        size = arcSize2,
                        style = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round)
                    )
                }
            }
        }

        if (isBusy) {
            CircularProgressIndicator(
                modifier = Modifier.size(168.dp),
                color = colors.accentGlow,
                trackColor = colors.accentDim.copy(alpha = 0.4f),
                strokeWidth = 3.5.dp
            )
        }

        // Physical 3D Extruded Base Pedestal Ring under the Dome
        Box(
            modifier = Modifier
                .offset(y = 8.dp)
                .size(152.dp)
                .clip(CircleShape)
                .background(
                    Brush.verticalGradient(
                        colors = listOf(colors.accentDim, Color(0xFF190206), Color.Black)
                    )
                )
                .border(1.5.dp, colors.panelShadow, CircleShape)
        )

        // Elevated Glossy RED 3D Spherical Dome Button Face
        Box(
            modifier = Modifier
                .offset(y = pressSinkY)
                .size(150.dp)
                .graphicsLayer {
                    shadowElevation = if (isConnected) 34f else 22f
                    shape = CircleShape
                    clip = true
                }
                .background(
                    brush = Brush.radialGradient(
                        colors = if (isConnected) {
                            listOf(
                                Color(0xFFFF859B),
                                Color(0xFFE01637),
                                Color(0xFF700618),
                                Color(0xFF2B0209)
                            )
                        } else {
                            listOf(
                                Color(0xFF6B1424),
                                Color(0xFF3E0A14),
                                Color(0xFF210409),
                                Color(0xFF0E0104)
                            )
                        },
                        center = Offset(115f, 95f),
                        radius = 290f
                    )
                )
                .border(
                    width = if (isConnected) 3.dp else 2.5.dp,
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            colors.panelHighlight,
                            ringColor,
                            colors.panelShadow
                        )
                    ),
                    shape = CircleShape
                ),
            contentAlignment = Alignment.Center
        ) {
            // Specular 3D lens highlight + embossed shield crest
            Canvas(modifier = Modifier.fillMaxSize()) {
                drawOval(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            Color.White.copy(alpha = if (isConnected) 0.38f else 0.24f),
                            Color.Transparent
                        )
                    ),
                    topLeft = Offset(size.width * 0.20f, size.height * 0.06f),
                    size = Size(size.width * 0.60f, size.height * 0.34f)
                )

                val w = size.width * 0.72f
                val h = size.height * 0.72f
                val ox = (size.width - w) / 2f
                val oy = (size.height - h) / 2f
                val shieldPath = Path().apply {
                    moveTo(ox + w * 0.5f, oy + h * 0.08f)
                    lineTo(ox + w * 0.86f, oy + h * 0.22f)
                    lineTo(ox + w * 0.84f, oy + h * 0.54f)
                    cubicTo(ox + w * 0.80f, oy + h * 0.76f, ox + w * 0.62f, oy + h * 0.89f, ox + w * 0.5f, oy + h * 0.94f)
                    cubicTo(ox + w * 0.38f, oy + h * 0.89f, ox + w * 0.20f, oy + h * 0.76f, ox + w * 0.16f, oy + h * 0.54f)
                    lineTo(ox + w * 0.14f, oy + h * 0.22f)
                    close()
                }
                drawPath(path = shieldPath, color = ringColor.copy(alpha = 0.20f))
                drawPath(path = shieldPath, color = ringColor.copy(alpha = 0.72f), style = Stroke(width = 1.9.dp.toPx()))
            }

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
                modifier = Modifier.padding(horizontal = 10.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.Shield,
                    contentDescription = "ULTRA VPN Connect",
                    tint = if (isConnected) Color.White else ringColor,
                    modifier = Modifier.size(30.dp)
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = labelText,
                    fontFamily = SpaceGroteskFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = if (labelText.length > 10) 11.5.sp else 14.5.sp,
                    letterSpacing = 0.9.sp,
                    color = colors.textPrimary,
                    textAlign = TextAlign.Center,
                    maxLines = 1
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = subLabel,
                    fontFamily = JetBrainsMonoFontFamily,
                    fontSize = 8.5.sp,
                    letterSpacing = 0.8.sp,
                    color = if (isConnected) Color(0xFFFFD6DF) else ringColor,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

/**
 * 4-Metric Telemetry 3D Panel: DURATION | UPLOAD | DOWNLOAD | USED
 */
@Composable
fun LiveTelemetry3dPanel(
    durationSec: Long,
    metrics: TrafficMetrics,
    colors: Ultra3dThemeColors,
    modifier: Modifier = Modifier
) {
    Metallic3dPanel(
        colors = colors,
        cornerRadius = 16.dp,
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 12.dp, horizontal = 8.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            MetricColumn(
                value = formatDurationHms(durationSec),
                label = "DURATION",
                colors = colors,
                modifier = Modifier.weight(1f)
            )
            VerticalDividerLine(colors)
            MetricColumn(
                value = formatBytesPerSec(metrics.uploadBytesPerSec),
                label = "UPLOAD",
                colors = colors,
                modifier = Modifier.weight(1f)
            )
            VerticalDividerLine(colors)
            MetricColumn(
                value = formatBytesPerSec(metrics.downloadBytesPerSec),
                label = "DOWNLOAD",
                colors = colors,
                modifier = Modifier.weight(1f)
            )
            VerticalDividerLine(colors)
            MetricColumn(
                value = formatTotalUsage(metrics.totalUsedBytes),
                label = "USED",
                colors = colors,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun VerticalDividerLine(colors: Ultra3dThemeColors) {
    Box(
        modifier = Modifier
            .width(1.dp)
            .height(34.dp)
            .background(colors.borderGlow.copy(alpha = 0.35f))
    )
}

@Composable
private fun MetricColumn(
    value: String,
    label: String,
    colors: Ultra3dThemeColors,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.padding(horizontal = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = value,
            fontFamily = JetBrainsMonoFontFamily,
            fontWeight = FontWeight.Medium,
            fontSize = 12.sp,
            color = colors.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = label,
            fontFamily = JetBrainsMonoFontFamily,
            fontWeight = FontWeight.Medium,
            fontSize = 9.sp,
            letterSpacing = 0.8.sp,
            color = colors.accentGlow,
            maxLines = 1
        )
    }
}

/**
 * 3D Bottom Navigation Bar: Logs | Info | Dashboard | Servers | More
 */
@Composable
fun UltraBottomNavBar(
    selectedTab: MainNavTab,
    colors: Ultra3dThemeColors,
    onSelectTab: (MainNavTab) -> Unit,
    modifier: Modifier = Modifier
) {
    Metallic3dPanel(
        colors = colors,
        cornerRadius = 20.dp,
        extrudeDepth = 4.dp,
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 12.dp, vertical = 6.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            MainNavTab.entries.forEach { tab ->
                val isSelected = tab == selectedTab
                val icon = when (tab) {
                    MainNavTab.LOGS -> Icons.AutoMirrored.Filled.ListAlt
                    MainNavTab.INFO -> Icons.Filled.Dns
                    MainNavTab.ULTRA_VPN -> Icons.Filled.Shield
                    MainNavTab.SERVERS -> Icons.Filled.Public
                    MainNavTab.MORE -> Icons.Filled.MoreHoriz
                }
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(
                            if (isSelected) colors.accent.copy(alpha = 0.24f) else Color.Transparent
                        )
                        .border(
                            width = if (isSelected) 1.dp else 0.dp,
                            color = if (isSelected) colors.borderGlow.copy(alpha = 0.82f) else Color.Transparent,
                            shape = RoundedCornerShape(12.dp)
                        )
                        .clickable { onSelectTab(tab) }
                        .padding(vertical = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = tab.label,
                        tint = if (isSelected) colors.accentGlow else colors.textSecondary,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = tab.label,
                        style = MaterialTheme.typography.labelSmall,
                        fontSize = 9.5.sp,
                        color = if (isSelected) colors.textPrimary else colors.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}
