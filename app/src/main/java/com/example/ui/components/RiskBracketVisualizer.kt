package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.example.domain.model.PositionSizingPlan
import com.example.domain.model.RiskConfig
import com.example.domain.model.TradeDirection
import com.example.ui.theme.AccentAmber
import com.example.ui.theme.AccentCyan
import com.example.ui.theme.BearCrimson
import com.example.ui.theme.BullEmerald
import com.example.ui.theme.IceText
import com.example.ui.theme.MonoLabelSmall
import com.example.ui.theme.MonoPriceMedium
import com.example.ui.theme.ObsidianOutline
import com.example.ui.theme.ObsidianSurfaceHigh
import com.example.ui.theme.SlateText
import java.util.Locale

@Composable
fun RiskBracketVisualizer(
    plan: PositionSizingPlan,
    riskConfig: RiskConfig,
    modifier: Modifier = Modifier
) {
    val isLong = plan.direction == TradeDirection.LONG

    Surface(
        color = ObsidianSurfaceHigh,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, ObsidianOutline),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Default.Shield,
                        contentDescription = null,
                        tint = BullEmerald,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        "Visualización Riesgo 2% / 4% SL / 8% TP",
                        style = MaterialTheme.typography.titleMedium,
                        color = IceText
                    )
                }
                Text(
                    "R:B 1:${String.format(Locale.US, "%.1f", plan.riskRewardRatio)}",
                    style = MonoLabelSmall,
                    color = AccentCyan
                )
            }

            // Proportional 1:2 Risk/Reward visual bar (SL 4% vs TP 8%)
            val slWeight = riskConfig.stopLossPct.toFloat().coerceAtLeast(1f)
            val tpWeight = riskConfig.takeProfitPct.toFloat().coerceAtLeast(1f)
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(14.dp)
                        .clip(RoundedCornerShape(50))
                ) {
                    Box(
                        modifier = Modifier
                            .weight(slWeight)
                            .fillMaxHeight()
                            .background(BearCrimson)
                    )
                    Box(
                        modifier = Modifier
                            .width(3.dp)
                            .fillMaxHeight()
                            .background(IceText)
                    )
                    Box(
                        modifier = Modifier
                            .weight(tpWeight)
                            .fillMaxHeight()
                            .background(BullEmerald)
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(horizontalAlignment = Alignment.Start) {
                        Text(
                            if (isLong) "SL (-${String.format(Locale.US, "%.1f", riskConfig.stopLossPct)}%)"
                            else "SL (+${String.format(Locale.US, "%.1f", riskConfig.stopLossPct)}%)",
                            style = MonoLabelSmall,
                            color = BearCrimson
                        )
                        Text(
                            "$${String.format(Locale.US, "%.2f", plan.stopLossPrice)}",
                            style = MonoPriceMedium,
                            color = BearCrimson
                        )
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("ENTRADA", style = MonoLabelSmall, color = SlateText)
                        Text(
                            "$${String.format(Locale.US, "%.2f", plan.entryPrice)}",
                            style = MonoPriceMedium,
                            color = IceText
                        )
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            if (isLong) "TP (+${String.format(Locale.US, "%.1f", riskConfig.takeProfitPct)}%)"
                            else "TP (-${String.format(Locale.US, "%.1f", riskConfig.takeProfitPct)}%)",
                            style = MonoLabelSmall,
                            color = BullEmerald
                        )
                        Text(
                            "$${String.format(Locale.US, "%.2f", plan.takeProfitPrice)}",
                            style = MonoPriceMedium,
                            color = BullEmerald
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                MetricTag(
                    label = "Posición",
                    value = "${String.format(Locale.US, "%.2f", plan.shares)} acc. ($${String.format(Locale.US, "%.0f", plan.positionNotional)})",
                    color = AccentCyan
                )
                MetricTag(
                    label = "Riesgo Capital",
                    value = "-$${String.format(Locale.US, "%.2f", plan.maxLossUsd)} (-${String.format(Locale.US, "%.1f", plan.accountImpactLossPct)}%)",
                    color = BearCrimson
                )
                MetricTag(
                    label = "Meta Ganancia",
                    value = "+$${String.format(Locale.US, "%.2f", plan.targetGainUsd)} (+${String.format(Locale.US, "%.1f", plan.accountImpactGainPct)}%)",
                    color = AccentAmber
                )
            }
        }
    }
}

@Composable
private fun MetricTag(label: String, value: String, color: androidx.compose.ui.graphics.Color) {
    Column {
        Text(label, style = MaterialTheme.typography.labelMedium, color = SlateText)
        Text(value, style = MonoLabelSmall, color = color)
    }
}
