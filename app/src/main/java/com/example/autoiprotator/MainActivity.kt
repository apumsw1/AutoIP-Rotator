package com.example.autoiprotator

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.OpenableColumns
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.autoiprotator.model.MainNavTab
import com.example.autoiprotator.model.ServerSource
import com.example.autoiprotator.ui.InfoTabView
import com.example.autoiprotator.ui.LogsTabView
import com.example.autoiprotator.ui.MoreTabView
import com.example.autoiprotator.ui.QrScannerScreen
import com.example.autoiprotator.ui.ServersScreen
import com.example.autoiprotator.ui.SettingsScreen
import com.example.autoiprotator.ui.UltraVpnHomeScreen
import com.example.autoiprotator.ui.components.Ultra3dWaveBackdrop
import com.example.autoiprotator.ui.components.UltraBottomNavBar
import com.example.autoiprotator.ui.theme.UltraPalette
import com.example.autoiprotator.ui.theme.UltraVpnTheme
import com.example.autoiprotator.viewmodel.VpnViewModel

class MainActivity : ComponentActivity() {

    private val viewModel: VpnViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            UltraVpnTheme {
                val haptics = LocalHapticFeedback.current
                val settings by viewModel.settings.collectAsStateWithLifecycle()
                val tunnelStatus by viewModel.tunnelStatus.collectAsStateWithLifecycle()
                val activeProtocol by viewModel.activeProtocol.collectAsStateWithLifecycle()
                val statusHeadline by viewModel.statusHeadline.collectAsStateWithLifecycle()
                val statusDetail by viewModel.statusDetail.collectAsStateWithLifecycle()
                val activeServerLabel by viewModel.activeServerLabel.collectAsStateWithLifecycle()
                val activeServerLocation by viewModel.activeServerLocation.collectAsStateWithLifecycle()
                val errorMessage by viewModel.errorMessage.collectAsStateWithLifecycle()
                val originalIpBeforeConnect by viewModel.originalIpBeforeConnect.collectAsStateWithLifecycle()
                val currentPublicIp by viewModel.currentPublicIp.collectAsStateWithLifecycle()
                val newVpnIp by viewModel.newVpnIp.collectAsStateWithLifecycle()
                val sessionDurationSec by viewModel.sessionDurationSec.collectAsStateWithLifecycle()
                val isRotating by viewModel.isRotating.collectAsStateWithLifecycle()
                val rotationStatusText by viewModel.rotationStatusText.collectAsStateWithLifecycle()
                val nextRotationCountdownSec by viewModel.nextRotationCountdownSec.collectAsStateWithLifecycle()
                val rotationHistory by viewModel.rotationHistory.collectAsStateWithLifecycle()
                val trafficMetrics by viewModel.trafficMetrics.collectAsStateWithLifecycle()
                val selectedBottomTab by viewModel.selectedBottomTab.collectAsStateWithLifecycle()
                val selectedCategory by viewModel.selectedServerCategory.collectAsStateWithLifecycle()
                val selectedPublicMode by viewModel.selectedPublicMode.collectAsStateWithLifecycle()
                val selectedPublicServerId by viewModel.selectedPublicServerId.collectAsStateWithLifecycle()
                val torNodes by viewModel.torNodes.collectAsStateWithLifecycle()
                val wireGuardServers by viewModel.wireGuardServers.collectAsStateWithLifecycle()
                val openVpnProfiles by viewModel.openVpnProfiles.collectAsStateWithLifecycle()
                val credentialStatus by viewModel.credentialStatus.collectAsStateWithLifecycle()
                val isProbingPrivate by viewModel.isProbingPrivate.collectAsStateWithLifecycle()
                val isProbingPublic by viewModel.isProbingPublic.collectAsStateWithLifecycle()
                val isVerifyingIp by viewModel.isVerifyingIp.collectAsStateWithLifecycle()
                val lastIpVerification by viewModel.lastIpVerification.collectAsStateWithLifecycle()
                val manualIpInfo by viewModel.manualIpInfo.collectAsStateWithLifecycle()
                val logs by viewModel.logs.collectAsStateWithLifecycle()
                val waveSeq by viewModel.waveSeq.collectAsStateWithLifecycle()
                val waveTargetConnected by viewModel.waveTargetConnected.collectAsStateWithLifecycle()
                val showSettings by viewModel.showSettings.collectAsStateWithLifecycle()
                val showQrScanner by viewModel.showQrScanner.collectAsStateWithLifecycle()
                val uiNotice by viewModel.uiNotice.collectAsStateWithLifecycle()

                val snackbarHostState = remember { SnackbarHostState() }
                var shieldCenterRoot by remember { mutableStateOf(Offset.Zero) }

                val triggerHaptic = {
                    if (settings.hapticFeedbackEnabled) {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    }
                }

                // Pure RED 3D intensity transition when CONNECTED (never leaves the RED 3D visual identity)
                val activeRedGlowProgress by animateFloatAsState(
                    targetValue = if (tunnelStatus.isConnectedAny) 1f else 0f,
                    animationSpec = tween(
                        durationMillis = if (settings.animationsEnabled) 650 else 0,
                        easing = FastOutSlowInEasing
                    ),
                    label = "red3dActiveGlow"
                )
                val colors = UltraPalette.resolve(
                    connectedProgress = activeRedGlowProgress,
                    themeStyle = settings.themeStyle
                )

                val vpnPermissionLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.StartActivityForResult()
                ) { result ->
                    viewModel.onVpnPermissionResult(result.resultCode == RESULT_OK)
                }

                val notificationPermissionLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.RequestPermission()
                ) { /* Optional runtime permission handled gracefully */ }

                val ovpnPickerLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.OpenDocument()
                ) { uri ->
                    if (uri != null) {
                        val name = resolveDisplayName(uri) ?: "imported.ovpn"
                        val content = readTextFromUri(uri)
                        if (content != null) {
                            viewModel.importOpenVpnFile(name, content)
                        }
                    }
                }

                val credentialFileLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.OpenDocument()
                ) { uri ->
                    if (uri != null) {
                        val content = readTextFromUri(uri)
                        if (content != null) {
                            viewModel.importOpenVpnCredentialsText(content)
                        }
                    }
                }

                LaunchedEffect(Unit) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                        ContextCompat.checkSelfPermission(
                            this@MainActivity,
                            Manifest.permission.POST_NOTIFICATIONS
                        ) != PackageManager.PERMISSION_GRANTED
                    ) {
                        notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                }

                LaunchedEffect(uiNotice) {
                    val msg = uiNotice
                    if (!msg.isNullOrBlank()) {
                        snackbarHostState.showSnackbar(msg)
                        viewModel.clearNotice()
                    }
                }

                BackHandler(enabled = showSettings || showQrScanner) {
                    when {
                        showQrScanner -> viewModel.setShowQrScanner(false)
                        showSettings -> viewModel.setShowSettings(false)
                    }
                }

                Box(modifier = Modifier.fillMaxSize()) {
                    Ultra3dWaveBackdrop(
                        colors = colors,
                        waveSeq = waveSeq,
                        waveTargetConnected = waveTargetConnected,
                        shieldCenterRoot = shieldCenterRoot,
                        animationsEnabled = settings.animationsEnabled
                    )

                    Scaffold(
                        containerColor = Color.Transparent,
                        snackbarHost = { SnackbarHost(snackbarHostState) },
                        bottomBar = {
                            if (!showSettings && !showQrScanner) {
                                UltraBottomNavBar(
                                    selectedTab = selectedBottomTab,
                                    colors = colors,
                                    onSelectTab = { tab ->
                                        triggerHaptic()
                                        viewModel.selectBottomTab(tab)
                                    }
                                )
                            }
                        }
                    ) { innerPadding ->
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .statusBarsPadding()
                                .padding(innerPadding)
                        ) {
                            when {
                                showQrScanner -> QrScannerScreen(
                                    colors = colors,
                                    onBack = { viewModel.setShowQrScanner(false) },
                                    onQrScanned = { raw ->
                                        viewModel.importWireGuardConfig(
                                            rawText = raw,
                                            name = "Scanned WireGuard",
                                            countryCode = "XX",
                                            source = ServerSource.QR
                                        )
                                        viewModel.setShowQrScanner(false)
                                    }
                                )
                                showSettings -> SettingsScreen(
                                    colors = colors,
                                    settings = settings,
                                    tunnelStatus = tunnelStatus,
                                    trafficMetrics = trafficMetrics,
                                    credentialStatus = credentialStatus,
                                    ovpnCount = openVpnProfiles.size,
                                    isRotating = isRotating,
                                    rotationHistory = rotationHistory,
                                    onBack = { viewModel.setShowSettings(false) },
                                    onUpdateSettings = { transform ->
                                        triggerHaptic()
                                        viewModel.updateSettings(transform)
                                    },
                                    onRotateIpNow = {
                                        triggerHaptic()
                                        viewModel.rotateIpNow()
                                    },
                                    onClearRotationHistory = viewModel::clearRotationHistory,
                                    onResetDataUsage = viewModel::resetDataUsage,
                                    onPickOvpnFile = { ovpnPickerLauncher.launch(arrayOf("*/*")) },
                                    onPickCredentialFile = { credentialFileLauncher.launch(arrayOf("text/*", "*/*")) },
                                    onSaveCredentials = viewModel::saveOpenVpnCredentials,
                                    onClearCredentials = viewModel::clearOpenVpnCredentials
                                )
                                else -> when (selectedBottomTab) {
                                    MainNavTab.ULTRA_VPN -> UltraVpnHomeScreen(
                                        colors = colors,
                                        settings = settings,
                                        tunnelStatus = tunnelStatus,
                                        activeProtocol = activeProtocol,
                                        statusHeadline = statusHeadline,
                                        statusDetail = statusDetail,
                                        activeServerLabel = activeServerLabel,
                                        activeServerLocation = activeServerLocation,
                                        errorMessage = errorMessage,
                                        originalIpBeforeConnect = originalIpBeforeConnect,
                                        currentPublicIp = currentPublicIp,
                                        newVpnIp = newVpnIp,
                                        sessionDurationSec = sessionDurationSec,
                                        trafficMetrics = trafficMetrics,
                                        selectedCategory = selectedCategory,
                                        selectedPublicMode = selectedPublicMode,
                                        selectedPublicServerId = selectedPublicServerId,
                                        torNodes = torNodes,
                                        wireGuardServers = wireGuardServers,
                                        openVpnProfiles = openVpnProfiles,
                                        isRotating = isRotating,
                                        rotationStatusText = rotationStatusText,
                                        nextRotationCountdownSec = nextRotationCountdownSec,
                                        latestRotation = rotationHistory.firstOrNull(),
                                        isVerifyingIp = isVerifyingIp,
                                        onSelectCategory = { cat ->
                                            triggerHaptic()
                                            viewModel.selectServerCategory(cat)
                                        },
                                        onSelectPublicMode = { mode ->
                                            triggerHaptic()
                                            viewModel.selectPublicMode(mode)
                                        },
                                        onOpenServersScreen = {
                                            triggerHaptic()
                                            viewModel.openServersScreen()
                                        },
                                        onOpenSettings = {
                                            triggerHaptic()
                                            viewModel.setShowSettings(true)
                                        },
                                        onCentralShieldClicked = {
                                            triggerHaptic()
                                            viewModel.onCentralShieldClicked { permIntent ->
                                                vpnPermissionLauncher.launch(permIntent)
                                            }
                                        },
                                        onShieldCenterMeasured = { offset -> shieldCenterRoot = offset },
                                        onRotateNow = {
                                            triggerHaptic()
                                            viewModel.rotateIpNow()
                                        },
                                        onToggleAutoRotate = { enabled ->
                                            triggerHaptic()
                                            viewModel.updateSettings { it.copy(autoIpRotationEnabled = enabled) }
                                        },
                                        onSelectRotationInterval = { sec ->
                                            triggerHaptic()
                                            viewModel.updateSettings { it.copy(rotationIntervalSec = sec) }
                                        },
                                        onVerifyIpNow = viewModel::verifyIpAndDnsNow
                                    )
                                    MainNavTab.SERVERS -> ServersScreen(
                                        colors = colors,
                                        selectedCategory = selectedCategory,
                                        selectedPublicServerId = selectedPublicServerId,
                                        activeServerLabel = activeServerLabel,
                                        torNodes = torNodes,
                                        wireGuardServers = wireGuardServers,
                                        openVpnProfiles = openVpnProfiles,
                                        credentialStatus = credentialStatus,
                                        isRefreshing = isProbingPrivate || isProbingPublic,
                                        onRefreshServers = {
                                            triggerHaptic()
                                            viewModel.probeAllServers()
                                        },
                                        onSelectPublicServer = { id ->
                                            triggerHaptic()
                                            viewModel.selectPublicServer(id)
                                        },
                                        onSelectCategory = viewModel::selectServerCategory,
                                        onToggleOpenVpnProfile = { id ->
                                            triggerHaptic()
                                            viewModel.toggleOpenVpnProfile(id)
                                        },
                                        onSelectAllOpenVpn = viewModel::selectAllOpenVpnProfiles,
                                        onClearOpenVpnSelection = viewModel::clearOpenVpnSelection,
                                        onPickOvpnFile = { ovpnPickerLauncher.launch(arrayOf("*/*")) },
                                        onDeleteCustomOvpn = viewModel::deleteCustomOpenVpnProfile,
                                        onPickCredentialFile = { credentialFileLauncher.launch(arrayOf("text/*", "*/*")) },
                                        onSaveCredentials = viewModel::saveOpenVpnCredentials,
                                        onClearCredentials = viewModel::clearOpenVpnCredentials
                                    )
                                    MainNavTab.LOGS -> LogsTabView(
                                        colors = colors,
                                        logs = logs,
                                        onClearLogs = viewModel::clearLogs
                                    )
                                    MainNavTab.INFO -> InfoTabView(
                                        colors = colors,
                                        tunnelStatus = tunnelStatus,
                                        activeProtocol = activeProtocol,
                                        activeServerLabel = activeServerLabel,
                                        settings = settings,
                                        lastVerification = lastIpVerification,
                                        manualVerification = manualIpInfo,
                                        isVerifying = isVerifyingIp,
                                        onVerifyNow = viewModel::verifyIpAndDnsNow
                                    )
                                    MainNavTab.MORE -> MoreTabView(
                                        colors = colors,
                                        initialWorkerUrl = settings.workerBaseUrl,
                                        onOpenQrScanner = { viewModel.setShowQrScanner(true) },
                                        onImportWireGuardConf = { raw, name, cc ->
                                            viewModel.importWireGuardConfig(raw, name, cc)
                                        },
                                        onGenerateKeys = viewModel::generateWireGuardKeys,
                                        onCheckWorkerHealth = viewModel::checkWorkerHealth,
                                        onSyncWorkerServers = viewModel::syncWorkerServers
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    private fun resolveDisplayName(uri: Uri): String? = runCatching {
        contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
    }.getOrNull()

    private fun readTextFromUri(uri: Uri): String? = runCatching {
        contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
    }.getOrNull()
}
