package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.TrendingDown
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.AddCircleOutline
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.ExitToApp
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.example.data.local.ScheduledOrderEntity
import com.example.data.security.VaultSummary
import com.example.domain.model.MarketClock
import com.example.domain.model.OrderStatus
import com.example.domain.model.OrderType
import com.example.domain.model.PositionSizingPlan
import com.example.domain.model.RiskCalculator
import com.example.domain.model.RiskConfig
import com.example.domain.model.SchedulePreset
import com.example.domain.model.TechnicalSnapshot
import com.example.domain.model.TradeDirection
import com.example.domain.model.computeScheduledMillis
import com.example.ui.components.RiskBracketVisualizer
import com.example.ui.viewmodel.RiskValidationResult
import com.example.ui.theme.AccentAmber
import com.example.ui.theme.AccentCyan
import com.example.ui.theme.BearCrimson
import com.example.ui.theme.BearCrimsonDim
import com.example.ui.theme.BullEmerald
import com.example.ui.theme.BullEmeraldDim
import com.example.ui.theme.IceText
import com.example.ui.theme.MonoLabelSmall
import com.example.ui.theme.MonoPriceMedium
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.ObsidianOutline
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.ObsidianSurfaceHigh
import com.example.ui.theme.PulsoLabTheme
import com.example.ui.theme.SlateText
import java.util.Calendar
import java.util.Locale

private enum class OrderListFilter(val labelEs: String) {
    ALL("Todas"),
    SCHEDULED("Programadas"),
    OPEN("Abiertas"),
    EXECUTED("Cerradas")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OrdersScreen(
    orders: List<ScheduledOrderEntity>,
    availableSnapshots: List<TechnicalSnapshot>,
    riskConfig: RiskConfig,
    vaultSummary: VaultSummary,
    onScheduleOrder: (
        symbol: String,
        orderType: OrderType,
        plan: PositionSizingPlan,
        scheduledAtMillis: Long,
        executionMode: String
    ) -> Unit,
    onLookupPrice: (String, (Double?) -> Unit) -> Unit,
    onExecuteNow: (ScheduledOrderEntity) -> Unit,
    onCancelOrder: (ScheduledOrderEntity) -> Unit,
    onDeleteOrder: (Long) -> Unit,
    onClosePosition: (ScheduledOrderEntity) -> Unit = {},
    onRefreshPositions: () -> Unit = {},
    validationFeedback: RiskValidationResult? = null,
    onClearValidation: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val scheduledCount = orders.count { it.statusName == OrderStatus.SCHEDULED.name }
    val openCount = orders.count { it.statusName == OrderStatus.EXECUTED.name }
    val closedCount = orders.count { it.statusName == OrderStatus.CLOSED.name }
    var listFilter by remember { mutableStateOf(OrderListFilter.ALL) }
    var showBuilder by remember { mutableStateOf(true) }

    val filteredOrders = remember(orders, listFilter) {
        when (listFilter) {
            OrderListFilter.ALL -> orders
            OrderListFilter.SCHEDULED -> orders.filter { it.statusName == OrderStatus.SCHEDULED.name }
            OrderListFilter.OPEN -> orders.filter { it.statusName == OrderStatus.EXECUTED.name }
            OrderListFilter.EXECUTED -> orders.filter {
                it.statusName == OrderStatus.CLOSED.name || it.statusName == OrderStatus.FAILED.name
            }
        }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        "Gestor de Órdenes Programadas",
                        style = MaterialTheme.typography.headlineSmall,
                        color = IceText
                    )
                    Text(
                        "Selecciona activo, dirección Largo/Corto, horario y visualiza el riesgo 2% / 4% SL / 8% TP.",
                        style = MaterialTheme.typography.bodySmall,
                        color = SlateText
                    )
                }
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OrderKpiCard("Programadas", scheduledCount.toString(), AccentCyan, Modifier.weight(1f))
                OrderKpiCard("Abiertas", openCount.toString(), AccentAmber, Modifier.weight(1f))
                OrderKpiCard("Cerradas", closedCount.toString(), BullEmerald, Modifier.weight(1f))
                OrderKpiCard(
                    "Regla",
                    "${riskConfig.capitalRiskPct.toInt()}% / ${riskConfig.stopLossPct.toInt()}% / ${riskConfig.takeProfitPct.toInt()}%",
                    AccentAmber,
                    Modifier.weight(1f)
                )
            }
        }

        // Interactive Scheduled Order Builder Card
        item {
            ScheduledOrderBuilderCard(
                expanded = showBuilder,
                onToggleExpand = { showBuilder = !showBuilder },
                availableSnapshots = availableSnapshots,
                riskConfig = riskConfig,
                vaultSummary = vaultSummary,
                validationFeedback = validationFeedback,
                onClearValidation = onClearValidation,
                onLookupPrice = onLookupPrice,
                onScheduleOrder = onScheduleOrder
            )
        }

        // Acciones rápidas de posición
        item {
            OutlinedButton(
                onClick = onRefreshPositions,
                border = BorderStroke(1.dp, AccentAmber),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = AccentAmber),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(46.dp)
                    .testTag("refresh_positions_button")
            ) {
                Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Revisar SL/TP de posiciones abiertas")
            }
        }

        // Filter bar for order history
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "Cola y Bitácora",
                    style = MaterialTheme.typography.titleMedium,
                    color = IceText
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OrderListFilter.entries.forEach { filter ->
                        FilterChip(
                            selected = listFilter == filter,
                            onClick = { listFilter = filter },
                            label = { Text(filter.labelEs) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = BullEmeraldDim,
                                selectedLabelColor = BullEmerald
                            ),
                            modifier = Modifier.testTag("orders_filter_${filter.name.lowercase()}")
                        )
                    }
                }
            }
        }

        if (filteredOrders.isEmpty()) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = ObsidianSurface),
                    border = BorderStroke(1.dp, ObsidianOutline),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            Icons.Default.Schedule,
                            contentDescription = null,
                            tint = AccentCyan,
                            modifier = Modifier.size(36.dp)
                        )
                        Text(
                            "Sin órdenes en esta vista",
                            style = MaterialTheme.typography.titleMedium,
                            color = IceText
                        )
                        Text(
                            "Usa el formulario superior para programar una entrada Largo o Corto con Stop-Loss 4% y Take-Profit 8%.",
                            style = MaterialTheme.typography.bodySmall,
                            color = SlateText
                        )
                    }
                }
            }
        } else {
            items(filteredOrders, key = { it.id }) { order ->
                OrderItemCard(
                    order = order,
                    onExecuteNow = { onExecuteNow(order) },
                    onCancel = { onCancelOrder(order) },
                    onCloseNow = { onClosePosition(order) },
                    onDelete = { onDeleteOrder(order.id) }
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ScheduledOrderBuilderCard(
    expanded: Boolean,
    onToggleExpand: () -> Unit,
    availableSnapshots: List<TechnicalSnapshot>,
    riskConfig: RiskConfig,
    vaultSummary: VaultSummary,
    validationFeedback: RiskValidationResult?,
    onClearValidation: () -> Unit,
    onLookupPrice: (String, (Double?) -> Unit) -> Unit,
    onScheduleOrder: (
        symbol: String,
        orderType: OrderType,
        plan: PositionSizingPlan,
        scheduledAtMillis: Long,
        executionMode: String
    ) -> Unit
) {
    val defaultTickers = remember(availableSnapshots) {
        if (availableSnapshots.isNotEmpty()) {
            availableSnapshots.map { it.symbol to it.currentPrice }
        } else {
            listOf(
                "NVDA" to 135.0,
                "AAPL" to 228.0,
                "MSFT" to 425.0,
                "TSLA" to 345.0,
                "AMD" to 142.0,
                "SPY" to 595.0
            )
        }
    }

    var selectedSymbol by remember(defaultTickers.first().first) {
        mutableStateOf(defaultTickers.first().first)
    }
    var priceInput by remember(defaultTickers.first().second) {
        mutableStateOf(String.format(Locale.US, "%.2f", defaultTickers.first().second))
    }
    var assetMenuExpanded by remember { mutableStateOf(false) }
    var direction by remember { mutableStateOf(TradeDirection.LONG) }
    var orderType by remember { mutableStateOf(OrderType.MARKET) }
    var schedulePreset by remember { mutableStateOf(SchedulePreset.IN_5_MIN) }
    var showTimeDialog by remember { mutableStateOf(false) }
    var customHour by remember { mutableIntStateOf(Calendar.getInstance().get(Calendar.HOUR_OF_DAY)) }
    var customMinute by remember { mutableIntStateOf((Calendar.getInstance().get(Calendar.MINUTE) + 10) % 60) }
    var useExternalApi by remember(vaultSummary.useExternalBrokerApi) {
        mutableStateOf(vaultSummary.useExternalBrokerApi)
    }
    var confirmStep by remember { mutableStateOf(false) }

    val parsedEntry = priceInput.toDoubleOrNull()?.takeIf { it > 0.0 } ?: 100.0
    val plan = remember(parsedEntry, direction, riskConfig) {
        RiskCalculator.calculatePlan(parsedEntry, direction, riskConfig)
    }
    val scheduledMillis = remember(schedulePreset, customHour, customMinute) {
        computeScheduledMillis(schedulePreset, customHour, customMinute)
    }
    val isLiveOrder = useExternalApi && vaultSummary.isConfigured && vaultSummary.isLiveMode
    val resolvedExecutionMode = when {
        useExternalApi && vaultSummary.isConfigured && vaultSummary.isLiveMode -> "LIVE_API"
        useExternalApi && vaultSummary.isConfigured -> "PAPER_API"
        else -> "LOCAL_SANDBOX"
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = ObsidianSurface),
        border = BorderStroke(1.dp, if (isLiveOrder) BearCrimson.copy(alpha = 0.65f) else AccentCyan.copy(alpha = 0.45f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.AddCircleOutline, contentDescription = null, tint = AccentCyan)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "Nueva Orden Programada",
                        style = MaterialTheme.typography.titleLarge,
                        color = IceText
                    )
                }
                IconButton(
                    onClick = onToggleExpand,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("toggle_order_builder")
                ) {
                    Icon(
                        imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                        contentDescription = if (expanded) "Contraer formulario" else "Expandir formulario",
                        tint = SlateText
                    )
                }
            }

            AnimatedVisibility(visible = expanded) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // 1. Asset Selector (Dropdown + Quick Chips + Price Lookup)
                    Text("1. Seleccionar Activo y Precio", style = MaterialTheme.typography.labelLarge, color = SlateText)

                    ExposedDropdownMenuBox(
                        expanded = assetMenuExpanded,
                        onExpandedChange = { assetMenuExpanded = it }
                    ) {
                        OutlinedTextField(
                            value = selectedSymbol,
                            onValueChange = {
                                selectedSymbol = it.uppercase().take(10)
                                confirmStep = false
                            },
                            label = { Text("Activo / Ticker") },
                            trailingIcon = {
                                ExposedDropdownMenuDefaults.TrailingIcon(expanded = assetMenuExpanded)
                            },
                            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
                            singleLine = true,
                            modifier = Modifier
                                .menuAnchor(MenuAnchorType.PrimaryEditable)
                                .fillMaxWidth()
                                .testTag("builder_symbol_input")
                        )

                        ExposedDropdownMenu(
                            expanded = assetMenuExpanded,
                            onDismissRequest = { assetMenuExpanded = false }
                        ) {
                            defaultTickers.forEach { (sym, px) ->
                                DropdownMenuItem(
                                    text = {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Text(sym, fontWeight = FontWeight.Bold)
                                            Text(
                                                "$${String.format(Locale.US, "%.2f", px)}",
                                                style = MonoLabelSmall,
                                                color = AccentCyan
                                            )
                                        }
                                    },
                                    onClick = {
                                        selectedSymbol = sym
                                        priceInput = String.format(Locale.US, "%.2f", px)
                                        assetMenuExpanded = false
                                        confirmStep = false
                                    }
                                )
                            }
                        }
                    }

                    // Quick asset chips
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(defaultTickers) { (sym, px) ->
                            FilterChip(
                                selected = selectedSymbol == sym,
                                onClick = {
                                    selectedSymbol = sym
                                    priceInput = String.format(Locale.US, "%.2f", px)
                                    confirmStep = false
                                },
                                label = { Text(sym) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = AccentCyan.copy(alpha = 0.18f),
                                    selectedLabelColor = AccentCyan
                                )
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = priceInput,
                            onValueChange = {
                                priceInput = it.filter { ch -> ch.isDigit() || ch == '.' }
                                confirmStep = false
                            },
                            label = {
                                Text(if (orderType == OrderType.LIMIT) "Precio Límite ($)" else "Precio Referencia ($)")
                            },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("builder_price_input")
                        )
                        OutlinedButton(
                            onClick = {
                                onLookupPrice(selectedSymbol) { livePrice ->
                                    if (livePrice != null) {
                                        priceInput = String.format(Locale.US, "%.2f", livePrice)
                                    }
                                }
                            },
                            border = BorderStroke(1.dp, AccentCyan),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = AccentCyan),
                            modifier = Modifier
                                .height(54.dp)
                                .testTag("builder_quote_button")
                        ) {
                            Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Cotizar")
                        }
                    }

                    // 2. Order Direction (Largo / Corto) & Order Type (Mercado / Límite)
                    Text("2. Tipo de Orden (Largo / Corto)", style = MaterialTheme.typography.labelLarge, color = SlateText)

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        FilterChip(
                            selected = direction == TradeDirection.LONG,
                            onClick = { direction = TradeDirection.LONG; confirmStep = false },
                            leadingIcon = {
                                Icon(
                                    Icons.AutoMirrored.Filled.TrendingUp,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                            },
                            label = { Text("Largo (Alza)") },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = BullEmeraldDim,
                                selectedLabelColor = BullEmerald,
                                selectedLeadingIconColor = BullEmerald
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("builder_direction_long")
                        )
                        FilterChip(
                            selected = direction == TradeDirection.SHORT,
                            onClick = { direction = TradeDirection.SHORT; confirmStep = false },
                            leadingIcon = {
                                Icon(
                                    Icons.AutoMirrored.Filled.TrendingDown,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                            },
                            label = { Text("Corto (Baja)") },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = BearCrimsonDim,
                                selectedLabelColor = BearCrimson,
                                selectedLeadingIconColor = BearCrimson
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("builder_direction_short")
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OrderType.entries.forEach { type ->
                            FilterChip(
                                selected = orderType == type,
                                onClick = { orderType = type },
                                label = { Text("Ejecución: ${type.labelEs}") },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    // 3. Schedule Timing
                    Text("3. Horario de Ejecución", style = MaterialTheme.typography.labelLarge, color = SlateText)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(SchedulePreset.entries) { preset ->
                            FilterChip(
                                selected = schedulePreset == preset,
                                onClick = {
                                    schedulePreset = preset
                                    if (preset == SchedulePreset.CUSTOM) {
                                        showTimeDialog = true
                                    }
                                },
                                label = { Text(preset.labelEs) },
                                modifier = Modifier.testTag("builder_schedule_${preset.name.lowercase()}")
                            )
                        }
                    }

                    Text(
                        text = "Ejecución: ${MarketClock.describeDualZone(scheduledMillis)}",
                        style = MonoLabelSmall,
                        color = AccentCyan
                    )

                    // 4. Visualización del riesgo 2% / 4% SL / 8% TP
                    RiskBracketVisualizer(
                        plan = plan,
                        riskConfig = riskConfig,
                        modifier = Modifier.testTag("builder_risk_visualizer")
                    )

                    if (validationFeedback is RiskValidationResult.Invalid) {
                        Surface(
                            color = BearCrimsonDim,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, BearCrimson),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("builder_validation_error")
                        ) {
                            Row(
                                modifier = Modifier.padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Default.Warning, contentDescription = null, tint = BearCrimson)
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = validationFeedback.reasons.joinToString("\n"),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = IceText,
                                    modifier = Modifier.weight(1f)
                                )
                                TextButton(onClick = onClearValidation) {
                                    Text("OK", color = BearCrimson)
                                }
                            }
                        }
                    }

                    // Routing switch (Broker LIVE/Paper vs Local Simulator)
                    Surface(
                        color = ObsidianSurfaceHigh,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, if (isLiveOrder) BearCrimson else ObsidianOutline)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    when {
                                        isLiveOrder -> "Ruta: BRÓKER LIVE (Dinero Real)"
                                        vaultSummary.isConfigured -> "Ruta: Paper API Externa"
                                        else -> "Ruta: Simulador Local"
                                    },
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (isLiveOrder) BearCrimson else IceText
                                )
                                Text(
                                    if (vaultSummary.isConfigured) vaultSummary.baseUrl else "Sin claves en Bóveda API",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = SlateText
                                )
                            }
                            Switch(
                                checked = useExternalApi && vaultSummary.isConfigured,
                                onCheckedChange = { useExternalApi = it; confirmStep = false },
                                enabled = vaultSummary.isConfigured
                            )
                        }
                    }

                    // Two-step confirmation button
                    if (!confirmStep) {
                        Button(
                            onClick = { confirmStep = true },
                            enabled = selectedSymbol.isNotBlank() && parsedEntry > 0.0,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (direction == TradeDirection.LONG) BullEmerald else BearCrimson,
                                contentColor = ObsidianBg
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp)
                                .testTag("builder_review_button")
                        ) {
                            Text(
                                if (isLiveOrder) "Revisar Orden LIVE ($selectedSymbol)" else "Revisar Orden ($selectedSymbol)",
                                fontWeight = FontWeight.Bold
                            )
                        }
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedButton(
                                onClick = { confirmStep = false },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(50.dp)
                            ) {
                                Text("Editar")
                            }
                            Button(
                                onClick = {
                                    onScheduleOrder(
                                        selectedSymbol.trim().uppercase(),
                                        orderType,
                                        plan,
                                        scheduledMillis,
                                        resolvedExecutionMode
                                    )
                                    confirmStep = false
                                },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (isLiveOrder) BearCrimson else AccentCyan,
                                    contentColor = if (isLiveOrder) IceText else ObsidianBg
                                ),
                                modifier = Modifier
                                    .weight(1.5f)
                                    .height(50.dp)
                                    .testTag("builder_confirm_button")
                            ) {
                                Text(
                                    if (isLiveOrder) "Confirmar Orden REAL" else "Programar Orden",
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showTimeDialog) {
        val pickerState = rememberTimePickerState(
            initialHour = customHour,
            initialMinute = customMinute,
            is24Hour = true
        )
        AlertDialog(
            onDismissRequest = { showTimeDialog = false },
            containerColor = ObsidianSurface,
            title = { Text("Hora de Ejecución", color = IceText) },
            text = { TimePicker(state = pickerState) },
            confirmButton = {
                TextButton(
                    onClick = {
                        customHour = pickerState.hour
                        customMinute = pickerState.minute
                        showTimeDialog = false
                    }
                ) { Text("Aplicar", color = BullEmerald) }
            },
            dismissButton = {
                TextButton(onClick = { showTimeDialog = false }) {
                    Text("Cancelar", color = SlateText)
                }
            }
        )
    }
}

@Composable
private fun OrderKpiCard(
    label: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        color = ObsidianSurface,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, ObsidianOutline),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = SlateText)
            Spacer(Modifier.height(4.dp))
            Text(value, style = MonoPriceMedium, color = accent, maxLines = 1)
        }
    }
}

@Composable
private fun OrderItemCard(
    order: ScheduledOrderEntity,
    onExecuteNow: () -> Unit,
    onCancel: () -> Unit,
    onCloseNow: () -> Unit,
    onDelete: () -> Unit
) {
    val direction = runCatching { TradeDirection.valueOf(order.directionName) }
        .getOrDefault(TradeDirection.LONG)
    val status = runCatching { OrderStatus.valueOf(order.statusName) }
        .getOrDefault(OrderStatus.SCHEDULED)
    val isLong = direction == TradeDirection.LONG
    val dirColor = if (isLong) BullEmerald else BearCrimson

    val statusColor = when (status) {
        OrderStatus.SCHEDULED -> AccentCyan
        OrderStatus.EXECUTING -> AccentAmber
        OrderStatus.EXECUTED -> AccentAmber
        OrderStatus.CLOSED -> BullEmerald
        OrderStatus.FAILED -> BearCrimson
        OrderStatus.CANCELLED -> SlateText
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = ObsidianSurface),
        border = BorderStroke(1.dp, ObsidianOutline),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("order_card_${order.id}")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(order.symbol, style = MaterialTheme.typography.titleLarge, color = IceText)
                    Spacer(Modifier.width(8.dp))
                    Surface(
                        color = dirColor.copy(alpha = 0.16f),
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text(
                            direction.labelEs,
                            style = MonoLabelSmall,
                            color = dirColor,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }
                Surface(
                    color = statusColor.copy(alpha = 0.16f),
                    shape = RoundedCornerShape(6.dp)
                ) {
                    Text(
                        status.labelEs,
                        style = MonoLabelSmall,
                        color = statusColor,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    "${MarketClock.describeDualZone(order.scheduledAtMillis)}",
                    style = MonoLabelSmall,
                    color = SlateText
                )
                val modeTag = when (order.executionMode) {
                    "LIVE_API" -> "Bróker LIVE"
                    "PAPER_API" -> "Paper API"
                    else -> "Simulador"
                }
                Text(
                    "${String.format(Locale.US, "%.2f", order.shares)} acc. · $modeTag",
                    style = MonoLabelSmall,
                    color = if (order.executionMode == "LIVE_API") BearCrimson else IceText
                )
            }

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
                    val refPrice = order.executedPrice ?: order.entryPriceEstimate
                    Text(
                        if (status == OrderStatus.CLOSED) {
                            "Salida: $${String.format(Locale.US, "%.2f", refPrice)}"
                        } else {
                            "Entrada: $${String.format(Locale.US, "%.2f", refPrice)}"
                        },
                        style = MonoLabelSmall,
                        color = IceText
                    )
                    Text(
                        "SL: $${String.format(Locale.US, "%.2f", order.stopLossPrice)}",
                        style = MonoLabelSmall,
                        color = BearCrimson
                    )
                    Text(
                        "TP: $${String.format(Locale.US, "%.2f", order.takeProfitPrice)}",
                        style = MonoLabelSmall,
                        color = BullEmerald
                    )
                }
            }

            if (order.statusMessage.isNotBlank()) {
                Text(order.statusMessage, style = MaterialTheme.typography.bodySmall, color = SlateText)
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (status == OrderStatus.EXECUTED) {
                    OutlinedButton(
                        onClick = onCloseNow,
                        border = BorderStroke(1.dp, BullEmerald),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = BullEmerald),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("close_position_${order.id}")
                    ) {
                        Icon(Icons.Default.ExitToApp, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Cerrar")
                    }
                } else if (status == OrderStatus.SCHEDULED || status == OrderStatus.FAILED) {
                    Button(
                        onClick = onExecuteNow,
                        colors = ButtonDefaults.buttonColors(containerColor = BullEmerald, contentColor = ObsidianBg),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("execute_now_${order.id}")
                    ) {
                        Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Ejecutar Ahora")
                    }
                    OutlinedButton(
                        onClick = onCancel,
                        border = BorderStroke(1.dp, BearCrimson),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = BearCrimson),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("cancel_order_${order.id}")
                    ) {
                        Icon(Icons.Default.Cancel, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Cancelar")
                    }
                } else {
                    Spacer(Modifier.weight(1f))
                }
                IconButton(
                    onClick = onDelete,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("delete_order_${order.id}")
                ) {
                    Icon(Icons.Default.DeleteOutline, contentDescription = "Eliminar orden", tint = SlateText)
                }
            }
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF070C17)
@Composable
fun OrdersScreenPreview() {
    PulsoLabTheme {
        OrdersScreen(
            orders = listOf(
                ScheduledOrderEntity(
                    id = 1L,
                    symbol = "NVDA",
                    directionName = TradeDirection.LONG.name,
                    orderTypeName = OrderType.MARKET.name,
                    shares = 37.0,
                    entryPriceEstimate = 135.0,
                    stopLossPrice = 129.60,
                    takeProfitPrice = 145.80,
                    capitalRiskPct = 2.0,
                    stopLossPct = 4.0,
                    takeProfitPct = 8.0,
                    scheduledAtMillis = System.currentTimeMillis() + 3_600_000L,
                    executionMode = "LIVE_API",
                    statusName = OrderStatus.SCHEDULED.name,
                    statusMessage = "Programada para apertura NY"
                )
            ),
            availableSnapshots = emptyList(),
            riskConfig = RiskConfig(),
            vaultSummary = VaultSummary(),
            onScheduleOrder = { _, _, _, _, _ -> },
            onLookupPrice = { _, cb -> cb(135.0) },
            onExecuteNow = {},
            onCancelOrder = {},
            onDeleteOrder = {},
            onClosePosition = {},
            onRefreshPositions = {}
        )
    }
}
