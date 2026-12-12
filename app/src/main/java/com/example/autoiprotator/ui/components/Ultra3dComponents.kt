package com.example.autoiprotator.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ListAlt
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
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
import com.example.autoiprotator.model.formatTotalUsage
import com.example.autoiprotator.ui.theme.JetBrainsMonoFontFamily
import com.example.autoiprotator.ui.theme.SpaceGroteskFontFamily
import com.example.autoiprotator.ui.theme.Ultra3dThemeColors
import com.example.autoiprotator.ui.theme.UltraPalette
import kotlin.math.hypot

/**
 * Full-screen 3D soft-red <-> soft-green atmospheric backdrop with a radial energy wave
 * originating directly from the central 3D shield CONNECT button.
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
    val waveActive = remember { androidx.compose.runtime.mutableStateOf(false) }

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
        initialValue = 0.75f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2600, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "ambientGlow"
    )

    Canvas(modifier = modifier.fillMaxSize()) {
        // Full-screen soft crimson or emerald 3D depth backdrop
        drawRect(
            brush = Brush.verticalGradient(
                colors = listOf(colors.bgTop, colors.bgMiddle, colors.bgBottom)
            )
        )

        val origin = if (shieldCenterRoot.x > 0f && shieldCenterRoot.y > 0f) {
            shieldCenterRoot
        } else {
            Offset(size.width * 0.5f, size.height * 0.42f)
        }

        // Volumetric soft lighting behind the central shield
        val glowFactor = if (animationsEnabled) ambientGlowPhase else 0.85f
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    colors.accent.copy(alpha = 0.24f * glowFactor),
                    colors.accentDim.copy(alpha = 0.14f),
                    Color.Transparent
                ),
                center = origin,
                radius = size.maxDimension * 0.62f
            ),
            radius = size.maxDimension * 0.62f,
            center = origin
        )

        // Subtle perspective 3D hacker grid lines
        val step = 44.dp.toPx()
        val gridAlpha = 0.06f
        var x = 0f
        while (x < size.width) {
            drawLine(
                color = colors.borderGlow.copy(alpha = gridAlpha),
                start = Offset(x, 0f),
                end = Offset(x, size.height),
                strokeWidth = 1f
            )
            x += step
        }
        var y = 0f
        while (y < size.height) {
            drawLine(
                color = colors.borderGlow.copy(alpha = gridAlpha),
                start = Offset(0f, y),
                end = Offset(size.width, y),
                strokeWidth = 1f
            )
            y += step
        }

        // Expanding radial wave across the entire screen on Connect / Disconnect
        if (waveActive.value) {
            val p = waveProgress.value
            val maxR = hypot(size.width, size.height)
            val currentR = maxR * p
            val waveColor = if (waveTargetConnected) {
                UltraPalette.GreenTheme.accent
            } else {
                UltraPalette.RedTheme.accent
            }
            val waveDim = if (waveTargetConnected) {
                UltraPalette.GreenTheme.bgMiddle
            } else {
                UltraPalette.RedTheme.bgMiddle
            }

            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        waveDim.copy(alpha = 0.22f * (1f - p)),
                        waveColor.copy(alpha = 0.35f * (1f - p)),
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
 * Metallic 3D panel with beveled top specular highlight, dark depth shadow, and neon border.
 */
@Composable
fun Metallic3dPanel(
    colors: Ultra3dThemeColors,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 16.dp,
    highlighted: Boolean = false,
    content: @Composable BoxScope.() -> Unit
) {
    val shape = RoundedCornerShape(cornerRadius)
    val borderBrush = Brush.verticalGradient(
        colors = listOf(
            if (highlighted) colors.accentGlow else colors.panelHighlight.copy(alpha = 0.55f),
            colors.accent.copy(alpha = if (highlighted) 0.85f else 0.32f),
            colors.panelShadow
        )
    )
    Box(
        modifier = modifier
            .shadow(
                elevation = if (highlighted) 14.dp else 8.dp,
                shape = shape,
                ambientColor = colors.accent,
                spotColor = colors.accent
            )
            .clip(shape)
            .background(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        if (highlighted) colors.accentDim.copy(alpha = 0.92f) else colors.panelTop,
                        colors.panelBottom
                    )
                )
            )
            .border(width = if (highlighted) 1.5.dp else 1.dp, brush = borderBrush, shape = shape),
        content = content
    )
}

/**
 * THE ONE AND ONLY CENTRAL 3D SHIELD CONNECT BUTTON.
 * Continuously animated outer energy rings, 3D metallic shield medallion, and exact state label.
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

    val ringColor by animateColorAsState(
        targetValue = when {
            isWarning -> colors.warningAmber
            isError -> UltraPalette.RedTheme.accentGlow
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
            animation = tween(durationMillis = if (isBusy) 1600 else 6800, easing = LinearEasing)
        ),
        label = "outerRot"
    )
    val innerRotation by infiniteTransition.animateFloat(
        initialValue = 360f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = if (isBusy) 2200 else 9400, easing = LinearEasing)
        ),
        label = "innerRot"
    )
    val pulse by infiniteTransition.animateFloat(
        initialValue = 0.96f,
        targetValue = if (isConnected || isBusy) 1.06f else 1.02f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "shieldPulse"
    )

    val labelText = when (tunnelStatus) {
        TunnelStatus.DISCONNECTED -> "CONNECT"
        TunnelStatus.AUTO_SELECTING,
        TunnelStatus.CONNECTING -> "CONNECTING"
        TunnelStatus.CONNECTED,
        TunnelStatus.CONNECTED_NO_INTERNET -> "DISCONNECT"
        TunnelStatus.DISCONNECTING -> "DISCONNECTING"
        TunnelStatus.ERROR -> "CONNECTION FAILED"
    }

    val subLabel = when (tunnelStatus) {
        TunnelStatus.CONNECTED_NO_INTERNET -> "NO INTERNET"
        TunnelStatus.CONNECTED -> "SECURED"
        TunnelStatus.ERROR -> "TAP TO RETRY"
        TunnelStatus.DISCONNECTED -> "TAP SHIELD"
        else -> "PLEASE WAIT"
    }

    val effectivePulse = if (animationsEnabled) pulse else 1f
    val rotA = if (animationsEnabled) outerRotation else 0f
    val rotB = if (animationsEnabled) innerRotation else 0f

    Box(
        modifier = modifier
            .size(220.dp)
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
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val center = Offset(size.width / 2f, size.height / 2f)
            val baseRadius = size.minDimension * 0.45f * effectivePulse

            // Soft outer aura
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        ringColor.copy(alpha = if (isConnected) 0.40f else 0.30f),
                        ringColor.copy(alpha = 0.10f),
                        Color.Transparent
                    ),
                    center = center,
                    radius = baseRadius * 1.18f
                ),
                radius = baseRadius * 1.18f,
                center = center
            )

            // Outer rotating segmented neon energy arcs
            rotate(degrees = rotA, pivot = center) {
                val arcSize = androidx.compose.ui.geometry.Size(baseRadius * 2f, baseRadius * 2f)
                val topLeft = Offset(center.x - baseRadius, center.y - baseRadius)
                for (i in 0 until 4) {
                    drawArc(
                        color = ringColor.copy(alpha = 0.90f),
                        startAngle = i * 90f + 10f,
                        sweepAngle = 56f,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = Stroke(width = 4.dp.toPx(), cap = StrokeCap.Round)
                    )
                }
            }

            // Counter-rotating inner orbital ring
            rotate(degrees = rotB, pivot = center) {
                val r2 = baseRadius * 0.85f
                val arcSize2 = androidx.compose.ui.geometry.Size(r2 * 2f, r2 * 2f)
                val topLeft2 = Offset(center.x - r2, center.y - r2)
                for (i in 0 until 6) {
                    drawArc(
                        color = colors.panelHighlight.copy(alpha = 0.72f),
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

        // Central 3D Metallic Circular Shield Core
        val coreShape = CircleShape
        Box(
            modifier = Modifier
                .size(148.dp)
                .shadow(
                    elevation = 22.dp,
                    shape = coreShape,
                    ambientColor = ringColor,
                    spotColor = ringColor
                )
                .clip(coreShape)
                .background(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            colors.panelTop,
                            colors.accentDim,
                            colors.panelShadow
                        )
                    )
                )
                .border(
                    width = 2.5.dp,
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            colors.panelHighlight,
                            ringColor,
                            colors.panelShadow
                        )
                    ),
                    shape = coreShape
                ),
            contentAlignment = Alignment.Center
        ) {
            // Subtle inner 3D shield outline drawn behind text
            Canvas(modifier = Modifier.size(110.dp)) {
                val w = size.width
                val h = size.height
                val shieldPath = Path().apply {
                    moveTo(w * 0.5f, h * 0.08f)
                    lineTo(w * 0.86f, h * 0.22f)
                    lineTo(w * 0.84f, h * 0.54f)
                    cubicTo(w * 0.80f, h * 0.76f, w * 0.62f, h * 0.89f, w * 0.5f, h * 0.94f)
                    cubicTo(w * 0.38f, h * 0.89f, w * 0.20f, h * 0.76f, w * 0.16f, h * 0.54f)
                    lineTo(w * 0.14f, h * 0.22f)
                    close()
                }
                drawPath(
                    path = shieldPath,
                    color = ringColor.copy(alpha = 0.16f)
                )
                drawPath(
                    path = shieldPath,
                    color = ringColor.copy(alpha = 0.55f),
                    style = Stroke(width = 1.8.dp.toPx())
                )
            }

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
                modifier = Modifier.padding(horizontal = 10.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.Shield,
                    contentDescription = "ULTRA VPN Shield",
                    tint = ringColor,
                    modifier = Modifier.size(30.dp)
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = labelText,
                    fontFamily = SpaceGroteskFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = if (labelText.length > 11) 11.sp else 14.sp,
                    letterSpacing = 0.8.sp,
                    color = colors.textPrimary,
                    textAlign = TextAlign.Center,
                    maxLines = 2
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = subLabel,
                    fontFamily = JetBrainsMonoFontFamily,
                    fontSize = 9.sp,
                    letterSpacing = 1.0.sp,
                    color = ringColor
                )
            }
        }
    }
}

/**
 * Strictly 3-column Data Usage Panel below the central 3D shield:
 * UPLOAD | DOWNLOAD | USED (MB/GB) — NO connection timer, NO country display.
 */
@Composable
fun ThreeColumnDataPanel(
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
                .padding(vertical = 12.dp, horizontal = 10.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            DataMetricColumn(
                value = formatBytesPerSec(metrics.uploadBytesPerSec),
                label = "UPLOAD",
                colors = colors,
                modifier = Modifier.weight(1f)
            )
            Box(
                modifier = Modifier
                    .width(1.dp)
                    .height(34.dp)
                    .background(colors.borderGlow.copy(alpha = 0.35f))
            )
            DataMetricColumn(
                value = formatBytesPerSec(metrics.downloadBytesPerSec),
                label = "DOWNLOAD",
                colors = colors,
                modifier = Modifier.weight(1f)
            )
            Box(
                modifier = Modifier
                    .width(1.dp)
                    .height(34.dp)
                    .background(colors.borderGlow.copy(alpha = 0.35f))
            )
            DataMetricColumn(
                value = formatTotalUsage(metrics.totalUsedBytes),
                label = "USED",
                colors = colors,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun DataMetricColumn(
    value: String,
    label: String,
    colors: Ultra3dThemeColors,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = value,
            fontFamily = JetBrainsMonoFontFamily,
            fontWeight = FontWeight.Medium,
            fontSize = 14.sp,
            color = colors.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = label,
            fontFamily = JetBrainsMonoFontFamily,
            fontWeight = FontWeight.Medium,
            fontSize = 10.sp,
            letterSpacing = 1.0.sp,
            color = colors.accentGlow,
            maxLines = 1
        )
    }
}

/**
 * 3D Bottom Navigation Bar: Logs | Info | Ultra VPN | About | More.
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
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 12.dp, vertical = 8.dp)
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
                    MainNavTab.ABOUT -> Icons.Filled.Info
                    MainNavTab.MORE -> Icons.Filled.MoreHoriz
                }
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(
                            if (isSelected) colors.accent.copy(alpha = 0.18f) else Color.Transparent
                        )
                        .border(
                            width = if (isSelected) 1.dp else 0.dp,
                            color = if (isSelected) colors.borderGlow.copy(alpha = 0.7f) else Color.Transparent,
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
