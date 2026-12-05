package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ShowChart
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import com.example.data.local.ExecutionNotifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.ui.screens.ApiVaultScreen
import com.example.ui.screens.OrderTicketBottomSheet
import com.example.ui.screens.OrdersScreen
import com.example.ui.screens.RiskAndSecurityScreen
import com.example.ui.screens.ScannerScreen
import com.example.ui.theme.BullEmerald
import com.example.ui.theme.BullEmeraldDim
import com.example.ui.theme.IceText
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.PulsoLabTheme
import com.example.ui.theme.SlateText
import com.example.ui.viewmodel.OrderViewModel
import com.example.ui.viewmodel.PulsoViewModel
import com.example.domain.model.PerformanceAnalytics

private enum class PulsoTab(
    val route: String,
    val labelRes: Int,
    val icon: ImageVector,
    val tag: String
) {
    SCANNER("scanner", R.string.nav_scanner, Icons.AutoMirrored.Filled.ShowChart, "tab_scanner"),
    ORDERS("orders", R.string.nav_orders, Icons.Default.Schedule, "tab_orders"),
    API_VAULT("api_vault", R.string.nav_api, Icons.Default.Lock, "tab_api_vault"),
    RISK_ADVISOR("risk_advisor", R.string.nav_risk, Icons.Default.Shield, "tab_risk_advisor")
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            PulsoLabTheme {
                PulsoLabApp()
            }
        }
    }
}

@Composable
fun PulsoLabApp(
    viewModel: PulsoViewModel = viewModel()
) {
    val context = LocalContext.current
    val orderViewModel: OrderViewModel = viewModel(
        factory = remember(context) { OrderViewModel.provideFactory(context) }
    )

    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: PulsoTab.SCANNER.route

    val scannerState by viewModel.scannerState.collectAsStateWithLifecycle()
    val selectedFilter by viewModel.selectedFilter.collectAsStateWithLifecycle()
    val aiBriefing by viewModel.aiBriefing.collectAsStateWithLifecycle()
    val orders by orderViewModel.orders.collectAsStateWithLifecycle()
    val validationFeedback by orderViewModel.validationFeedback.collectAsStateWithLifecycle()
    val riskConfig by viewModel.riskConfig.collectAsStateWithLifecycle()
    val vaultSummary by viewModel.vaultSummary.collectAsStateWithLifecycle()
    val brokerTestState by viewModel.brokerTestState.collectAsStateWithLifecycle()
    val selectedSnapshot by viewModel.selectedSnapshotForOrder.collectAsStateWithLifecycle()
    val initialDirection by viewModel.initialOrderDirection.collectAsStateWithLifecycle()
    val bannerMessage by viewModel.bannerMessage.collectAsStateWithLifecycle()
    val orderBannerMessage by orderViewModel.bannerMessage.collectAsStateWithLifecycle()
    val riskSettings by viewModel.riskSettings.collectAsStateWithLifecycle()
    val marketSession by viewModel.marketSession.collectAsStateWithLifecycle()
    val guardrails by orderViewModel.guardrails.collectAsStateWithLifecycle()
    val journal by orderViewModel.journal.collectAsStateWithLifecycle()
    val performance by orderViewModel.performance.collectAsStateWithLifecycle()
    val equityPoints = remember(journal, riskConfig.accountCapital) {
        PerformanceAnalytics.equityCurve(journal, riskConfig.accountCapital)
    }

    // Permiso de notificaciones (Android 13+) para avisar ejecuciones con la app cerrada.
    val notificationPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { }
    LaunchedEffect(Unit) {
        ExecutionNotifier.ensureChannel(context)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(bannerMessage) {
        val msg = bannerMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearBannerMessage()
        }
    }
    LaunchedEffect(orderBannerMessage) {
        val msg = orderBannerMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            orderViewModel.clearBannerMessage()
        }
    }

    fun navigateTo(route: String) {
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 680.dp

        Scaffold(
            containerColor = ObsidianBg,
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            bottomBar = {
                if (!useRail) {
                    NavigationBar(containerColor = ObsidianSurface) {
                        PulsoTab.entries.forEach { tab ->
                            val selected = currentRoute == tab.route
                            NavigationBarItem(
                                selected = selected,
                                onClick = { navigateTo(tab.route) },
                                icon = {
                                    Icon(
                                        imageVector = tab.icon,
                                        contentDescription = stringResource(tab.labelRes)
                                    )
                                },
                                label = { Text(stringResource(tab.labelRes), maxLines = 1) },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = BullEmerald,
                                    selectedTextColor = BullEmerald,
                                    indicatorColor = BullEmeraldDim,
                                    unselectedIconColor = SlateText,
                                    unselectedTextColor = SlateText
                                ),
                                modifier = Modifier.testTag(tab.tag)
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useRail) {
                    NavigationRail(
                        containerColor = ObsidianSurface,
                        modifier = Modifier.fillMaxHeight()
                    ) {
                        PulsoTab.entries.forEach { tab ->
                            val selected = currentRoute == tab.route
                            NavigationRailItem(
                                selected = selected,
                                onClick = { navigateTo(tab.route) },
                                icon = {
                                    Icon(
                                        imageVector = tab.icon,
                                        contentDescription = stringResource(tab.labelRes)
                                    )
                                },
                                label = { Text(stringResource(tab.labelRes)) },
                                colors = NavigationRailItemDefaults.colors(
                                    selectedIconColor = BullEmerald,
                                    selectedTextColor = BullEmerald,
                                    indicatorColor = BullEmeraldDim,
                                    unselectedIconColor = SlateText,
                                    unselectedTextColor = SlateText
                                ),
                                modifier = Modifier.testTag(tab.tag)
                            )
                        }
                    }
                }

                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.TopCenter
                ) {
                    NavHost(
                        navController = navController,
                        startDestination = PulsoTab.SCANNER.route,
                        modifier = Modifier
                            .fillMaxSize()
                            .widthIn(max = 860.dp)
                    ) {
                        composable(PulsoTab.SCANNER.route) {
                            ScannerScreen(
                                scannerState = scannerState,
                                selectedFilter = selectedFilter,
                                aiBriefing = aiBriefing,
                                riskConfig = riskConfig,
                                vaultSummary = vaultSummary,
                                onSelectFilter = viewModel::setFilter,
                                onRefresh = viewModel::refreshMarketScanner,
                                onAddTicker = viewModel::addTicker,
                                onRemoveTicker = viewModel::removeTicker,
                                onOpenOrderTicket = viewModel::openOrderTicket,
                                marketSession = marketSession
                            )
                        }
                        composable(PulsoTab.ORDERS.route) {
                            val currentSnapshots = (scannerState as? com.example.ui.viewmodel.ScannerUiState.Success)
                                ?.snapshots.orEmpty()
                            OrdersScreen(
                                orders = orders,
                                availableSnapshots = currentSnapshots,
                                riskConfig = riskConfig,
                                vaultSummary = vaultSummary,
                                onScheduleOrder = { symbol, orderType, plan, scheduledMillis, executionMode ->
                                    orderViewModel.scheduleValidatedOrder(
                                        symbol = symbol,
                                        orderType = orderType,
                                        plan = plan,
                                        scheduledAtMillis = scheduledMillis,
                                        executionMode = executionMode,
                                        configOverride = riskConfig
                                    )
                                },
                                onLookupPrice = orderViewModel::lookupSymbolPrice,
                                onExecuteNow = orderViewModel::executeOrderImmediately,
                                onCancelOrder = orderViewModel::cancelOrder,
                                onDeleteOrder = orderViewModel::deleteOrder,
                                onClosePosition = orderViewModel::closePosition,
                                onRefreshPositions = orderViewModel::refreshOpenPositions,
                                validationFeedback = validationFeedback,
                                onClearValidation = orderViewModel::clearValidationFeedback
                            )
                        }
                        composable(PulsoTab.API_VAULT.route) {
                            ApiVaultScreen(
                                vaultSummary = vaultSummary,
                                testState = brokerTestState,
                                onSaveCredentials = viewModel::saveVaultCredentials,
                                onToggleExternal = viewModel::toggleExternalPaperApi,
                                onTestConnection = viewModel::testPaperBrokerConnection,
                                onClearVault = viewModel::clearVault
                            )
                        }
                        composable(PulsoTab.RISK_ADVISOR.route) {
                            RiskAndSecurityScreen(
                                riskConfig = riskConfig,
                                onUpdateRiskConfig = viewModel::updateRiskConfig,
                                guardrails = guardrails,
                                onUpdateGuardrails = { newGuardrails ->
                                    viewModel.saveRiskSettings(
                                        riskSettings.copy(guardrails = newGuardrails)
                                    )
                                },
                                notifyOnExecution = riskSettings.notifyOnExecution,
                                blockOutsideMarketHours = riskSettings.blockOutsideMarketHours,
                                onUpdateAutomation = { notify, block ->
                                    viewModel.saveRiskSettings(
                                        riskSettings.copy(
                                            notifyOnExecution = notify,
                                            blockOutsideMarketHours = block
                                        )
                                    )
                                },
                                performance = performance,
                                equityCurve = equityPoints
                            )
                        }
                    }
                }
            }
        }
    }

    val activeSnap = selectedSnapshot
    if (activeSnap != null) {
        OrderTicketBottomSheet(
            snapshot = activeSnap,
            initialDirection = initialDirection,
            riskConfig = riskConfig,
            vaultSummary = vaultSummary,
            onDismiss = viewModel::closeOrderTicket,
            onConfirmSchedule = { symbol, orderType, plan, scheduledMillis, executionMode ->
                orderViewModel.scheduleValidatedOrder(
                    symbol = symbol,
                    orderType = orderType,
                    plan = plan,
                    scheduledAtMillis = scheduledMillis,
                    executionMode = executionMode,
                    configOverride = riskConfig,
                    onComplete = { saved ->
                        if (saved) {
                            viewModel.closeOrderTicket()
                        }
                    }
                )
            }
        )
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF070C17)
@Composable
fun PulsoLabPreview() {
    val sampleSnaps = listOf(
        com.example.domain.model.TechnicalSnapshot(
            symbol = "NVDA",
            companyName = "NVIDIA Corp.",
            currentPrice = 138.40,
            dailyChangePct = 2.45,
            candles = emptyList(),
            rsi14 = 58.2,
            ema9 = 136.8,
            ema21 = 133.4,
            ema50 = 128.0,
            macdLine = 1.8,
            macdSignal = 1.2,
            macdHistogram = 0.6,
            atr14 = 3.4,
            atrPct = 2.45,
            bollingerUpper = 142.0,
            bollingerLower = 127.0,
            volumeRatio = 1.4,
            setupScore = 85,
            recommendedDirection = com.example.domain.model.TradeDirection.LONG,
            signalStrengthLabel = "Confluencia Alta",
            rationaleBullets = listOf(
                "Cruce alcista EMA 9 > EMA 21 con precio sobre soporte dinámico.",
                "Volatilidad ATR(14) de 2.5% compatible con Stop-Loss del 4%."
            ),
            slAtrSafe = true
        ),
        com.example.domain.model.TechnicalSnapshot(
            symbol = "TSLA",
            companyName = "Tesla Inc.",
            currentPrice = 342.10,
            dailyChangePct = -1.80,
            candles = emptyList(),
            rsi14 = 41.5,
            ema9 = 344.2,
            ema21 = 349.8,
            ema50 = 355.0,
            macdLine = -2.1,
            macdSignal = -1.4,
            macdHistogram = -0.7,
            atr14 = 9.5,
            atrPct = 2.77,
            bollingerUpper = 362.0,
            bollingerLower = 335.0,
            volumeRatio = 1.3,
            setupScore = 75,
            recommendedDirection = com.example.domain.model.TradeDirection.SHORT,
            signalStrengthLabel = "Confluencia Alta",
            rationaleBullets = listOf(
                "Estructura bajista EMA 9 < EMA 21 con presión vendedora.",
                "MACD en cruce bajista con momentum negativo."
            ),
            slAtrSafe = true
        )
    )
    PulsoLabTheme {
        Scaffold(
            containerColor = ObsidianBg,
            bottomBar = {
                NavigationBar(containerColor = ObsidianSurface) {
                    PulsoTab.entries.forEachIndexed { idx, tab ->
                        NavigationBarItem(
                            selected = idx == 0,
                            onClick = {},
                            icon = { Icon(tab.icon, contentDescription = null) },
                            label = { Text(stringResource(tab.labelRes), maxLines = 1) },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = BullEmerald,
                                selectedTextColor = BullEmerald,
                                indicatorColor = BullEmeraldDim,
                                unselectedIconColor = SlateText,
                                unselectedTextColor = SlateText
                            )
                        )
                    }
                }
            }
        ) { innerPadding ->
            ScannerScreen(
                scannerState = com.example.ui.viewmodel.ScannerUiState.Success(sampleSnaps),
                selectedFilter = com.example.ui.viewmodel.ScannerFilter.ALL,
                aiBriefing = null,
                riskConfig = com.example.domain.model.RiskConfig(),
                vaultSummary = com.example.data.security.VaultSummary(),
                onSelectFilter = {},
                onRefresh = {},
                onAddTicker = {},
                onRemoveTicker = {},
                onOpenOrderTicket = { _, _ -> },
                marketSession = com.example.domain.model.MarketClock.sessionInfo(),
                modifier = Modifier.padding(innerPadding)
            )
        }
    }
}
