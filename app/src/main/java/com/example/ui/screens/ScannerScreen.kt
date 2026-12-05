package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.TrendingDown
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.security.VaultSummary
import com.example.domain.model.AiDailyBriefing
import com.example.domain.model.MarketSessionInfo
import com.example.domain.model.RiskCalculator
import com.example.domain.model.RiskConfig
import com.example.domain.model.TechnicalSnapshot
import com.example.domain.model.TradeDirection
import com.example.ui.theme.AccentAmber
import com.example.ui.theme.AccentCyan
import com.example.ui.theme.BearCrimson
import com.example.ui.theme.BearCrimsonDim
import com.example.ui.theme.BullEmerald
import com.example.ui.theme.BullEmeraldDim
import com.example.ui.theme.IceText
import com.example.ui.theme.MonoLabelSmall
import com.example.ui.theme.MonoPriceLarge
import com.example.ui.theme.MonoPriceMedium
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.ObsidianOutline
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.ObsidianSurfaceHigh
import com.example.ui.theme.SlateText
import com.example.ui.viewmodel.ScannerFilter
import com.example.ui.viewmodel.ScannerUiState
import java.util.Locale

@Composable
fun ScannerScreen(
    scannerState: ScannerUiState,
    selectedFilter: ScannerFilter,
    aiBriefing: AiDailyBriefing?,
    riskConfig: RiskConfig,
    vaultSummary: VaultSummary,
    onSelectFilter: (ScannerFilter) -> Unit,
    onRefresh: () -> Unit,
    onAddTicker: (String) -> Unit,
    onRemoveTicker: (String) -> Unit,
    onOpenOrderTicket: (TechnicalSnapshot, TradeDirection) -> Unit,
    modifier: Modifier = Modifier,
    marketSession: MarketSessionInfo = MarketSessionInfo.closed()
) {
    var tickerInput by remember { mutableStateOf("") }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            HeroMarketBanner(
                riskConfig = riskConfig,
                vaultSummary = vaultSummary,
                marketSession = marketSession,
                onRefresh = onRefresh
            )
        }

        val scannerSnapshot = scannerState as? ScannerUiState.Success
        if (scannerSnapshot?.fromCache == true && scannerSnapshot.snapshots.isNotEmpty()) {
            item {
                Surface(
                    color = AccentAmber.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, AccentAmber.copy(alpha = 0.55f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("offline_cache_banner")
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.Info, contentDescription = null, tint = AccentAmber)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "Sin datos frescos: mostrando caché de hace " +
                                "${(scannerSnapshot.cacheAgeMillis / 60000).coerceAtLeast(0)} min. " +
                                "Pulsa actualizar cuando recuperes red.",
                            style = MaterialTheme.typography.bodySmall,
                            color = IceText
                        )
                    }
                }
            }
        }

        if (aiBriefing != null) {
            item {
                DailyAiAgentCard(
                    briefing = aiBriefing,
                    snapshots = (scannerState as? ScannerUiState.Success)?.snapshots.orEmpty(),
                    onPickOpportunity = { symbol, dir ->
                        val snap = (scannerState as? ScannerUiState.Success)
                            ?.snapshots
                            ?.firstOrNull { it.symbol == symbol }
                        if (snap != null) onOpenOrderTicket(snap, dir)
                    }
                )
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = tickerInput,
                    onValueChange = { tickerInput = it.uppercase().take(10) },
                    placeholder = { Text("Agregar ticker (ej. AAPL, PLTR)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Characters,
                        imeAction = ImeAction.Done
                    ),
                    keyboardActions = KeyboardActions(
                        onDone = {
                            if (tickerInput.isNotBlank()) {
                                onAddTicker(tickerInput)
                                tickerInput = ""
                            }
                        }
                    ),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = AccentCyan,
                        unfocusedBorderColor = ObsidianOutline,
                        focusedContainerColor = ObsidianSurface,
                        unfocusedContainerColor = ObsidianSurface
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("add_ticker_input")
                )
                Button(
                    onClick = {
                        if (tickerInput.isNotBlank()) {
                            onAddTicker(tickerInput)
                            tickerInput = ""
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = AccentCyan),
                    modifier = Modifier
                        .height(54.dp)
                        .testTag("add_ticker_button")
                ) {
                    Icon(Icons.Default.Add, contentDescription = "Agregar acción")
                    Spacer(Modifier.width(4.dp))
                    Text("Añadir")
                }
            }
        }

        item {
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(ScannerFilter.entries) { filter ->
                    FilterChip(
                        selected = selectedFilter == filter,
                        onClick = { onSelectFilter(filter) },
                        label = { Text(filter.labelEs) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = BullEmeraldDim,
                            selectedLabelColor = BullEmerald
                        ),
                        modifier = Modifier.testTag("filter_${filter.name.lowercase()}")
                    )
                }
            }
        }

        when (scannerState) {
            is ScannerUiState.Loading -> {
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = ObsidianSurface),
                        border = BorderStroke(1.dp, ObsidianOutline),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(32.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            CircularProgressIndicator(color = BullEmerald)
                            Text(
                                "Calculando RSI, EMA 9/21/50, MACD y ATR sobre velas diarias reales...",
                                style = MaterialTheme.typography.bodyMedium,
                                color = SlateText
                            )
                        }
                    }
                }
            }

            is ScannerUiState.Error -> {
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = BearCrimsonDim.copy(alpha = 0.28f)),
                        border = BorderStroke(1.dp, BearCrimson),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.Warning, contentDescription = null, tint = BearCrimson)
                                Spacer(Modifier.width(8.dp))
                                Text("Error de conexión de mercado", style = MaterialTheme.typography.titleMedium)
                            }
                            Text(scannerState.message, style = MaterialTheme.typography.bodyMedium, color = SlateText)
                            Button(
                                onClick = onRefresh,
                                colors = ButtonDefaults.buttonColors(containerColor = BearCrimson),
                                modifier = Modifier.testTag("retry_scanner_button")
                            ) {
                                Text("Reintentar")
                            }
                        }
                    }
                }
            }

            is ScannerUiState.Success -> {
                val filtered = scannerState.snapshots.filter { snap ->
                    when (selectedFilter) {
                        ScannerFilter.ALL -> true
                        ScannerFilter.LONG_ONLY -> snap.recommendedDirection == TradeDirection.LONG
                        ScannerFilter.SHORT_ONLY -> snap.recommendedDirection == TradeDirection.SHORT
                        ScannerFilter.HIGH_SCORE -> snap.setupScore >= 70
                    }
                }

                if (filtered.isEmpty()) {
                    item {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = ObsidianSurface),
                            border = BorderStroke(1.dp, ObsidianOutline),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(
                                    "No hay activos que coincidan con este filtro.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = SlateText
                                )
                            }
                        }
                    }
                } else {
                    items(filtered, key = { it.symbol }) { snapshot ->
                        StockOpportunityCard(
                            snapshot = snapshot,
                            riskConfig = riskConfig,
                            onLongClick = { onOpenOrderTicket(snapshot, TradeDirection.LONG) },
                            onShortClick = { onOpenOrderTicket(snapshot, TradeDirection.SHORT) },
                            onRemove = { onRemoveTicker(snapshot.symbol) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HeroMarketBanner(
    riskConfig: RiskConfig,
    vaultSummary: VaultSummary,
    marketSession: MarketSessionInfo,
    onRefresh: () -> Unit
) {
    val isLive = vaultSummary.useExternalBrokerApi && vaultSummary.isLiveMode
    val badgeText = when {
        isLive -> "MODO LIVE · BRÓKER REAL"
        vaultSummary.useExternalBrokerApi -> "MODO PAPER API · CONECTADO"
        else -> stringResource(R.string.paper_mode_badge)
    }
    val badgeColor = if (isLive) BearCrimson else AccentAmber

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .border(1.dp, ObsidianOutline, RoundedCornerShape(20.dp))
    ) {
        Image(
            painter = painterResource(id = R.drawable.img_market_banner_1796361079944),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.matchParentSize()
        )
        Box(
            modifier = Modifier
                .matchParentSize()
                .background(
                    Brush.horizontalGradient(
                        listOf(
                            ObsidianBg.copy(alpha = 0.92f),
                            ObsidianBg.copy(alpha = 0.70f)
                        )
                    )
                )
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    color = badgeColor.copy(alpha = 0.16f),
                    shape = RoundedCornerShape(50),
                    border = BorderStroke(1.dp, badgeColor.copy(alpha = 0.55f))
                ) {
                    Text(
                        text = badgeText,
                        style = MonoLabelSmall,
                        color = badgeColor,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
                IconButton(
                    onClick = onRefresh,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("refresh_scanner_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = "Actualizar cotizaciones",
                        tint = IceText
                    )
                }
            }
            Text(
                text = "Escáner Técnico & Órdenes",
                style = MaterialTheme.typography.headlineSmall,
                color = IceText
            )
            Text(
                text = "Riesgo ${String.format(Locale.US, "%.1f", riskConfig.capitalRiskPct)}% · SL ${String.format(Locale.US, "%.1f", riskConfig.stopLossPct)}% · TP ${String.format(Locale.US, "%.1f", riskConfig.takeProfitPct)}% (Ratio 1:${String.format(Locale.US, "%.1f", riskConfig.takeProfitPct / riskConfig.stopLossPct)})",
                style = MonoLabelSmall,
                color = BullEmerald
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Surface(
                    color = if (marketSession.isOpen) BullEmeraldDim else ObsidianSurfaceHigh,
                    shape = RoundedCornerShape(50),
                    border = BorderStroke(
                        1.dp,
                        if (marketSession.isOpen) BullEmerald.copy(alpha = 0.6f) else ObsidianOutline
                    )
                ) {
                    Text(
                        text = if (marketSession.isOpen) {
                            "Cierre NY en ${marketSession.countdownLabel}"
                        } else {
                            "Abre en ${marketSession.countdownLabel} (09:30 ET)"
                        },
                        style = MonoLabelSmall,
                        color = if (marketSession.isOpen) BullEmerald else SlateText,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun DailyAiAgentCard(
    briefing: AiDailyBriefing,
    snapshots: List<TechnicalSnapshot>,
    onPickOpportunity: (String, TradeDirection) -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = ObsidianSurface),
        border = BorderStroke(1.dp, AccentCyan.copy(alpha = 0.45f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Default.AutoAwesome,
                        contentDescription = null,
                        tint = AccentCyan,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "Agente Diario de Entradas",
                        style = MaterialTheme.typography.titleMedium,
                        color = IceText
                    )
                }
                if (briefing.isPlaceholder) {
                    Surface(
                        color = AccentCyan.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text(
                            "MUESTRA",
                            style = MonoLabelSmall,
                            color = AccentCyan,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }
            }

            if (briefing.isPlaceholder) {
                Surface(
                    color = ObsidianSurfaceHigh,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, ObsidianOutline)
                ) {
                    Row(
                        modifier = Modifier.padding(10.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Icon(
                            Icons.Default.Info,
                            contentDescription = null,
                            tint = AccentAmber,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.ai_placeholder_notice),
                            style = MaterialTheme.typography.bodySmall,
                            color = SlateText
                        )
                    }
                }
            }

            Text(
                text = briefing.marketRegimeSummary,
                style = MaterialTheme.typography.bodyMedium,
                color = IceText
            )

            if (briefing.topOpportunities.isNotEmpty() && snapshots.isNotEmpty()) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(briefing.topOpportunities) { pick ->
                        val isLong = pick.direction == TradeDirection.LONG
                        val accent = if (isLong) BullEmerald else BearCrimson
                        Surface(
                            onClick = { onPickOpportunity(pick.symbol, pick.direction) },
                            color = ObsidianSurfaceHigh,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, accent.copy(alpha = 0.5f)),
                            modifier = Modifier
                                .width(220.dp)
                                .testTag("ai_pick_${pick.symbol.lowercase()}")
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        pick.symbol,
                                        style = MaterialTheme.typography.titleMedium,
                                        color = IceText
                                    )
                                    Text(
                                        "${pick.confidenceScore}/100",
                                        style = MonoLabelSmall,
                                        color = accent
                                    )
                                }
                                Text(
                                    text = if (isLong) "ALZA · SL -4% / TP +8%" else "BAJA · SL +4% / TP -8%",
                                    style = MonoLabelSmall,
                                    color = accent
                                )
                                Text(
                                    text = pick.entryWindowNote,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = SlateText,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (pick.whyNotes.isNotEmpty()) {
                                    Surface(
                                        color = ObsidianBg.copy(alpha = 0.55f),
                                        shape = RoundedCornerShape(8.dp)
                                    ) {
                                        Column(modifier = Modifier.padding(8.dp)) {
                                            Text(
                                                "¿Por qué?",
                                                style = MonoLabelSmall,
                                                color = AccentCyan
                                            )
                                            pick.whyNotes.take(3).forEach { note ->
                                                Text(
                                                    "· $note",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = SlateText
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StockOpportunityCard(
    snapshot: TechnicalSnapshot,
    riskConfig: RiskConfig,
    onLongClick: () -> Unit,
    onShortClick: () -> Unit,
    onRemove: () -> Unit
) {
    val isLongBias = snapshot.recommendedDirection == TradeDirection.LONG
    val biasColor = if (isLongBias) BullEmerald else BearCrimson
    val changeColor = if (snapshot.dailyChangePct >= 0) BullEmerald else BearCrimson
    val plan = remember(snapshot.currentPrice, snapshot.recommendedDirection, riskConfig) {
        RiskCalculator.calculatePlan(snapshot.currentPrice, snapshot.recommendedDirection, riskConfig)
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = ObsidianSurface),
        border = BorderStroke(1.dp, ObsidianOutline),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("stock_card_${snapshot.symbol.lowercase()}")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = snapshot.symbol,
                            style = MaterialTheme.typography.titleLarge,
                            color = IceText
                        )
                        Spacer(Modifier.width(8.dp))
                        Surface(
                            color = biasColor.copy(alpha = 0.16f),
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = if (isLongBias) Icons.AutoMirrored.Filled.TrendingUp else Icons.AutoMirrored.Filled.TrendingDown,
                                    contentDescription = null,
                                    tint = biasColor,
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    text = "${snapshot.setupScore} pts · ${snapshot.recommendedDirection.labelEs}",
                                    style = MonoLabelSmall,
                                    color = biasColor
                                )
                            }
                        }
                    }
                    Text(
                        text = snapshot.companyName,
                        style = MaterialTheme.typography.bodySmall,
                        color = SlateText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = "$${String.format(Locale.US, "%.2f", snapshot.currentPrice)}",
                        style = MonoPriceLarge,
                        color = IceText
                    )
                    Text(
                        text = "${if (snapshot.dailyChangePct >= 0) "+" else ""}${String.format(Locale.US, "%.2f", snapshot.dailyChangePct)}%",
                        style = MonoPriceMedium,
                        color = changeColor
                    )
                }
            }

            // Technical Indicator Pills Grid
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                IndicatorMetricPill(
                    label = "RSI(14)",
                    value = String.format(Locale.US, "%.1f", snapshot.rsi14),
                    accent = when {
                        snapshot.rsi14 < 35 -> BullEmerald
                        snapshot.rsi14 > 68 -> BearCrimson
                        else -> IceText
                    },
                    modifier = Modifier.weight(1f)
                )
                IndicatorMetricPill(
                    label = "EMA 9/21",
                    value = if (snapshot.ema9 >= snapshot.ema21) "Alcista" else "Bajista",
                    accent = if (snapshot.ema9 >= snapshot.ema21) BullEmerald else BearCrimson,
                    modifier = Modifier.weight(1f)
                )
                IndicatorMetricPill(
                    label = "MACD",
                    value = String.format(Locale.US, "%+.2f", snapshot.macdHistogram),
                    accent = if (snapshot.macdHistogram >= 0) BullEmerald else BearCrimson,
                    modifier = Modifier.weight(1f)
                )
                IndicatorMetricPill(
                    label = "ATR%",
                    value = "${String.format(Locale.US, "%.1f", snapshot.atrPct)}%",
                    accent = if (snapshot.slAtrSafe) AccentCyan else AccentAmber,
                    modifier = Modifier.weight(1f)
                )
            }

            // Rationale bullets
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                snapshot.rationaleBullets.take(2).forEach { bullet ->
                    Row(verticalAlignment = Alignment.Top) {
                        Box(
                            modifier = Modifier
                                .padding(top = 6.dp)
                                .size(5.dp)
                                .clip(CircleShape)
                                .background(biasColor)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(bullet, style = MaterialTheme.typography.bodySmall, color = SlateText)
                    }
                }
            }

            // Bracket summary bar
            Surface(
                color = ObsidianSurfaceHigh,
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, ObsidianOutline)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        "SL (${String.format(Locale.US, "%.0f", riskConfig.stopLossPct)}%): $${String.format(Locale.US, "%.2f", plan.stopLossPrice)}",
                        style = MonoLabelSmall,
                        color = BearCrimson
                    )
                    Text(
                        "TP (${String.format(Locale.US, "%.0f", riskConfig.takeProfitPct)}%): $${String.format(Locale.US, "%.2f", plan.takeProfitPrice)}",
                        style = MonoLabelSmall,
                        color = BullEmerald
                    )
                }
            }

            // Action Buttons: Long / Short / Remove
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Button(
                    onClick = onLongClick,
                    colors = ButtonDefaults.buttonColors(containerColor = BullEmerald, contentColor = ObsidianBg),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("btn_long_${snapshot.symbol.lowercase()}")
                ) {
                    Icon(Icons.AutoMirrored.Filled.TrendingUp, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Alza", fontWeight = FontWeight.Bold)
                }
                OutlinedButton(
                    onClick = onShortClick,
                    border = BorderStroke(1.dp, BearCrimson),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = BearCrimson),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("btn_short_${snapshot.symbol.lowercase()}")
                ) {
                    Icon(Icons.AutoMirrored.Filled.TrendingDown, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Baja", fontWeight = FontWeight.Bold)
                }
                IconButton(
                    onClick = onRemove,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("btn_remove_${snapshot.symbol.lowercase()}")
                ) {
                    Icon(Icons.Default.Close, contentDescription = "Quitar ${snapshot.symbol}", tint = SlateText)
                }
            }
        }
    }
}

@Composable
private fun IndicatorMetricPill(
    label: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        color = ObsidianSurfaceHigh,
        shape = RoundedCornerShape(10.dp),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = SlateText)
            Text(value, style = MonoLabelSmall, color = accent, maxLines = 1)
        }
    }
}
