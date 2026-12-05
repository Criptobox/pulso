package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.security.VaultSummary
import com.example.domain.model.OrderType
import com.example.domain.model.RiskCalculator
import com.example.domain.model.RiskConfig
import com.example.domain.model.SchedulePreset
import com.example.domain.model.TechnicalSnapshot
import com.example.domain.model.TradeDirection
import com.example.domain.model.computeScheduledMillis
import com.example.ui.components.CandlestickBracketChart
import com.example.ui.components.RiskBracketVisualizer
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
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OrderTicketBottomSheet(
    snapshot: TechnicalSnapshot,
    initialDirection: TradeDirection,
    riskConfig: RiskConfig,
    vaultSummary: VaultSummary,
    onDismiss: () -> Unit,
    onConfirmSchedule: (
        symbol: String,
        orderType: OrderType,
        plan: com.example.domain.model.PositionSizingPlan,
        scheduledAtMillis: Long,
        executionMode: String
    ) -> Unit
) {
    BackHandler(onBack = onDismiss)

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var direction by remember(snapshot.symbol, initialDirection) { mutableStateOf(initialDirection) }
    var orderType by remember { mutableStateOf(OrderType.MARKET) }
    var useExternalApi by remember(vaultSummary.useExternalBrokerApi) {
        mutableStateOf(vaultSummary.useExternalBrokerApi)
    }
    var schedulePreset by remember { mutableStateOf(SchedulePreset.IN_5_MIN) }
    var confirmStep by remember { mutableStateOf(false) }
    val isLiveOrder = useExternalApi && vaultSummary.isConfigured && vaultSummary.isLiveMode
    val resolvedExecutionMode = when {
        useExternalApi && vaultSummary.isConfigured && vaultSummary.isLiveMode -> "LIVE_API"
        useExternalApi && vaultSummary.isConfigured -> "PAPER_API"
        else -> "LOCAL_SANDBOX"
    }

    val nowCal = remember { Calendar.getInstance() }
    val timePickerState = rememberTimePickerState(
        initialHour = nowCal.get(Calendar.HOUR_OF_DAY),
        initialMinute = (nowCal.get(Calendar.MINUTE) + 5) % 60,
        is24Hour = true
    )

    val scheduledMillis = remember(schedulePreset, timePickerState.hour, timePickerState.minute) {
        computeScheduledMillis(schedulePreset, timePickerState.hour, timePickerState.minute)
    }

    val plan = remember(snapshot.currentPrice, direction, riskConfig) {
        RiskCalculator.calculatePlan(snapshot.currentPrice, direction, riskConfig)
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = ObsidianSurface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        "${snapshot.symbol} · Ticket Programado",
                        style = MaterialTheme.typography.headlineSmall,
                        color = IceText
                    )
                    Text(
                        snapshot.companyName,
                        style = MaterialTheme.typography.bodySmall,
                        color = SlateText
                    )
                }
                Text(
                    "$${String.format(Locale.US, "%.2f", snapshot.currentPrice)}",
                    style = MonoPriceLarge,
                    color = IceText
                )
            }

            // Interactive Chart with EMA 9/21 and 4% SL / 8% TP bracket lines
            Surface(
                color = ObsidianBg,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, ObsidianOutline)
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Velas 35D · EMA 9/21", style = MonoLabelSmall, color = SlateText)
                        Text(
                            "SL $${String.format(Locale.US, "%.2f", plan.stopLossPrice)} · TP $${String.format(Locale.US, "%.2f", plan.takeProfitPrice)}",
                            style = MonoLabelSmall,
                            color = AccentCyan
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    CandlestickBracketChart(
                        candles = snapshot.candles,
                        stopLossPrice = plan.stopLossPrice,
                        takeProfitPrice = plan.takeProfitPrice,
                        entryPrice = plan.entryPrice
                    )
                }
            }

            // Direction toggle (Long vs Short)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                FilterChip(
                    selected = direction == TradeDirection.LONG,
                    onClick = { direction = TradeDirection.LONG; confirmStep = false },
                    label = { Text("ALCISTA (Long)") },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = BullEmeraldDim,
                        selectedLabelColor = BullEmerald
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("ticket_direction_long")
                )
                FilterChip(
                    selected = direction == TradeDirection.SHORT,
                    onClick = { direction = TradeDirection.SHORT; confirmStep = false },
                    label = { Text("BAJISTA (Short)") },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = BearCrimsonDim,
                        selectedLabelColor = BearCrimson
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("ticket_direction_short")
                )
            }

            // Order type toggle
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OrderType.entries.forEach { type ->
                    FilterChip(
                        selected = orderType == type,
                        onClick = { orderType = type },
                        label = { Text("Orden ${type.labelEs}") },
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            // 2% Risk / 4% SL / 8% TP Visual Calculation Card
            RiskBracketVisualizer(
                plan = plan,
                riskConfig = riskConfig
            )
            if (!snapshot.slAtrSafe) {
                Surface(
                    color = ObsidianSurfaceHigh,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, AccentAmber.copy(alpha = 0.5f))
                ) {
                    Row(
                        modifier = Modifier.padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.Warning, contentDescription = null, tint = AccentAmber)
                        Spacer(Modifier.width(6.dp))
                        Text(
                            "ATR(14) es ${String.format(Locale.US, "%.1f", snapshot.atrPct)}%. Riesgo de barrido en SL de 4%.",
                            style = MaterialTheme.typography.bodySmall,
                            color = AccentAmber
                        )
                    }
                }
            }

            // Scheduled Execution Time Selector
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Schedule, contentDescription = null, tint = AccentCyan)
                    Spacer(Modifier.width(8.dp))
                    Text("Horario de Ejecución Programada", style = MaterialTheme.typography.titleMedium)
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    SchedulePreset.entries.forEach { preset ->
                        FilterChip(
                            selected = schedulePreset == preset,
                            onClick = { schedulePreset = preset },
                            label = { Text(preset.labelEs, maxLines = 1) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                if (schedulePreset == SchedulePreset.CUSTOM) {
                    TimePicker(
                        state = timePickerState,
                        modifier = Modifier.align(Alignment.CenterHorizontally)
                    )
                }

                val formatter = remember {
                    SimpleDateFormat("dd MMM · HH:mm", Locale.getDefault())
                }
                Text(
                    text = "Ejecución programada: ${formatter.format(Date(scheduledMillis))}",
                    style = MonoPriceMedium,
                    color = AccentCyan
                )
            }

            // External Broker API (LIVE or PAPER) vs Local Simulator switch
            Surface(
                color = ObsidianSurfaceHigh,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, if (isLiveOrder) BearCrimson else ObsidianOutline)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            when {
                                isLiveOrder -> "ENVIAR A BRÓKER LIVE (DINERO REAL)"
                                vaultSummary.isConfigured -> "Enviar a Paper API Externa"
                                else -> "Simulador Local (Sin Bróker)"
                            },
                            style = MaterialTheme.typography.labelLarge,
                            color = if (isLiveOrder) BearCrimson else IceText
                        )
                        Text(
                            if (vaultSummary.isConfigured) "Endpoint: ${vaultSummary.baseUrl}" else "Configura tu API en Bóveda para operar en bróker real.",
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

            // Two-step anti-fat-finger confirmation
            if (!confirmStep) {
                Button(
                    onClick = { confirmStep = true },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (direction == TradeDirection.LONG) BullEmerald else BearCrimson,
                        contentColor = ObsidianBg
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .testTag("ticket_review_button")
                ) {
                    Text(
                        if (isLiveOrder) "Revisar Orden LIVE (Real)" else "Revisar y Confirmar Orden",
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
                            .height(52.dp)
                    ) {
                        Text("Volver")
                    }
                    Button(
                        onClick = {
                            onConfirmSchedule(
                                snapshot.symbol,
                                orderType,
                                plan,
                                scheduledMillis,
                                resolvedExecutionMode
                            )
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (isLiveOrder) BearCrimson else AccentCyan,
                            contentColor = if (isLiveOrder) IceText else ObsidianBg
                        ),
                        modifier = Modifier
                            .weight(1.5f)
                            .height(52.dp)
                            .testTag("ticket_confirm_schedule_button")
                    ) {
                        Text(
                            if (isLiveOrder) "Confirmar Orden REAL" else "Programar Ahora",
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            Spacer(Modifier.height(16.dp))
        }
    }
}
