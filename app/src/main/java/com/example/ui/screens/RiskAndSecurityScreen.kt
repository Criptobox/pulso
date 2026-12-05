package com.example.ui.screens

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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DesignServices
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.example.domain.model.RiskCalculator
import com.example.domain.model.RiskConfig
import com.example.ui.theme.AccentAmber
import com.example.ui.theme.AccentCyan
import com.example.ui.theme.BearCrimson
import com.example.ui.theme.BullEmerald
import com.example.ui.theme.IceText
import com.example.ui.theme.MonoLabelSmall
import com.example.ui.theme.MonoPriceMedium
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.ObsidianOutline
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.ObsidianSurfaceHigh
import com.example.ui.theme.PulsoLabTheme
import com.example.ui.theme.SlateText
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun RiskAndSecurityScreen(
    riskConfig: RiskConfig,
    onUpdateRiskConfig: (RiskConfig) -> Unit,
    modifier: Modifier = Modifier
) {
    var capital by remember(riskConfig.accountCapital) { mutableDoubleStateOf(riskConfig.accountCapital) }
    var capitalRiskPct by remember(riskConfig.capitalRiskPct) { mutableFloatStateOf(riskConfig.capitalRiskPct.toFloat()) }
    var slPct by remember(riskConfig.stopLossPct) { mutableFloatStateOf(riskConfig.stopLossPct.toFloat()) }
    var tpPct by remember(riskConfig.takeProfitPct) { mutableFloatStateOf(riskConfig.takeProfitPct.toFloat()) }
    var simWinRate by remember { mutableFloatStateOf(45f) }

    val expectancy = remember(simWinRate, slPct, tpPct) {
        RiskCalculator.calculateExpectancyPct(simWinRate.toDouble(), slPct.toDouble(), tpPct.toDouble())
    }
    val breakevenWinRate = remember(slPct, tpPct) {
        val total = slPct + tpPct
        if (total > 0f) (slPct / total) * 100f else 50f
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Text(
                "Gestión de Riesgos & Seguridad",
                style = MaterialTheme.typography.headlineSmall,
                color = IceText
            )
            Spacer(Modifier.height(4.dp))
            Text(
                "Configura tu regla 2% / 4% SL / 8% TP y revisa las recomendaciones prácticas de seguridad, riesgo y UX.",
                style = MaterialTheme.typography.bodySmall,
                color = SlateText
            )
        }

        // Interactive Risk & Expectancy Simulator
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = ObsidianSurface),
                border = BorderStroke(1.dp, BullEmerald.copy(alpha = 0.45f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Tune, contentDescription = null, tint = BullEmerald)
                        Spacer(Modifier.width(8.dp))
                        Text("Simulador 2% Riesgo · 4% SL · 8% TP", style = MaterialTheme.typography.titleMedium)
                    }

                    Text(
                        "Capital de Cuenta: $${String.format(Locale.US, "%.0f", capital)}",
                        style = MonoPriceMedium,
                        color = IceText
                    )
                    Slider(
                        value = capital.toFloat(),
                        onValueChange = { capital = ((it / 500f).roundToInt() * 500).toDouble() },
                        valueRange = 1000f..50000f,
                        colors = SliderDefaults.colors(thumbColor = AccentCyan, activeTrackColor = AccentCyan)
                    )

                    Text(
                        "Riesgo máximo por operación sobre capital: ${String.format(Locale.US, "%.1f", capitalRiskPct)}% ($${String.format(Locale.US, "%.0f", capital * capitalRiskPct / 100.0)})",
                        style = MonoLabelSmall,
                        color = AccentAmber
                    )
                    Slider(
                        value = capitalRiskPct,
                        onValueChange = { capitalRiskPct = (it * 2f).roundToInt() / 2f },
                        valueRange = 0.5f..5.0f,
                        colors = SliderDefaults.colors(thumbColor = AccentAmber, activeTrackColor = AccentAmber)
                    )

                    Text(
                        "Stop-Loss en precio: ${String.format(Locale.US, "%.1f", slPct)}%   |   Take-Profit: ${String.format(Locale.US, "%.1f", tpPct)}%",
                        style = MonoLabelSmall,
                        color = IceText
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Slider(
                            value = slPct,
                            onValueChange = { slPct = (it * 2f).roundToInt() / 2f },
                            valueRange = 1.0f..10.0f,
                            colors = SliderDefaults.colors(thumbColor = BearCrimson, activeTrackColor = BearCrimson),
                            modifier = Modifier.weight(1f)
                        )
                        Slider(
                            value = tpPct,
                            onValueChange = { tpPct = (it * 2f).roundToInt() / 2f },
                            valueRange = 2.0f..20.0f,
                            colors = SliderDefaults.colors(thumbColor = BullEmerald, activeTrackColor = BullEmerald),
                            modifier = Modifier.weight(1f)
                        )
                    }

                    Text(
                        "Tasa de acierto estimada: ${simWinRate.toInt()}% (Equilibrio matemático: ${String.format(Locale.US, "%.1f", breakevenWinRate)}%)",
                        style = MonoLabelSmall,
                        color = SlateText
                    )
                    Slider(
                        value = simWinRate,
                        onValueChange = { simWinRate = it.roundToInt().toFloat() },
                        valueRange = 20f..80f,
                        colors = SliderDefaults.colors(thumbColor = BullEmerald, activeTrackColor = BullEmerald)
                    )

                    Surface(
                        color = ObsidianSurfaceHigh,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, ObsidianOutline)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                "Esperanza por operación (sobre posición): ${if (expectancy >= 0) "+" else ""}${String.format(Locale.US, "%.2f", expectancy)}%",
                                style = MonoPriceMedium,
                                color = if (expectancy >= 0) BullEmerald else BearCrimson
                            )
                            Text(
                                "Con SL 4% y TP 8% (ratio 1:2), incluso acertando solo el 40% de tus entradas obtienes +0.80% de esperanza positiva por trade.",
                                style = MaterialTheme.typography.bodySmall,
                                color = SlateText
                            )
                        }
                    }

                    Button(
                        onClick = {
                            onUpdateRiskConfig(
                                RiskConfig(
                                    accountCapital = capital,
                                    capitalRiskPct = capitalRiskPct.toDouble(),
                                    stopLossPct = slPct.toDouble(),
                                    takeProfitPct = tpPct.toDouble()
                                )
                            )
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = BullEmerald, contentColor = ObsidianBg),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("save_risk_config_button")
                    ) {
                        Text("Aplicar Reglas de Riesgo", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        // Security Suggestions
        item {
            AdvisorySectionCard(
                title = "Sugerencias de Seguridad",
                icon = Icons.Default.Security,
                accent = AccentCyan,
                items = listOf(
                    "Activo: Cifrado Android Keystore AES-256-GCM + bloqueo de HTTP no cifrado y bloqueo de backups en la nube.",
                    "Permisos mínimos en el bróker: Crea API Keys con permisos solo de lectura y órdenes, nunca de retiros ni transferencias.",
                    "Proxy Backend para producción: Antes de operar dinero real, mueve las claves del teléfono a un servidor/proxy con TLS Certificate Pinning y lista blanca de IP.",
                    "Confirmación biométrica: Exige BiometricPrompt (huella/rostro) antes de firmar órdenes o abrir la bóveda de claves.",
                    "Ejecución 24/7 en servidor: WorkManager depende de la batería y red del móvil; un cron en backend asegura ejecución exacta en apertura NY."
                )
            )
        }

        // Risk Management Suggestions
        item {
            AdvisorySectionCard(
                title = "Sugerencias de Gestión de Riesgos",
                icon = Icons.Default.Shield,
                accent = BullEmerald,
                items = listOf(
                    "Filtro ATR(14) vs Stop-Loss 4%: Si el ATR diario supera el 3.2%, un SL del 4% puede saltar por ruido normal; reduce tamaño de posición y amplía SL o descarta el activo.",
                    "Cortacircuitos diario (Drawdown): Detén nuevas órdenes si acumulas 2 Stop-Loss consecutivos o -4% de pérdida neta en el día.",
                    "Riesgo de Gap Overnight: Un SL del 4% no protege contra gaps de apertura en reportes trimestrales (earnings) o decisiones de la Fed; evita dejar posiciones abiertas antes de anuncios.",
                    "Break-Even automático: Cuando una operación alcance +4% a favor (mitad del TP de 8%), mueve el Stop-Loss al precio de entrada para eliminar riesgo.",
                    "Límite de correlación: No abras 3 largos simultáneos en el mismo sector (ej. NVDA + AMD + QQQ), porque un giro del sector duplica o triplica tu riesgo real."
                )
            )
        }

        // UI / UX Suggestions
        item {
            AdvisorySectionCard(
                title = "Sugerencias de Interfaz (UI/UX)",
                icon = Icons.Default.DesignServices,
                accent = AccentAmber,
                items = listOf(
                    "Doble confirmación anti-dedazo: Revisión obligatoria antes de enviar órdenes programadas (ya integrada en el ticket).",
                    "Accesibilidad daltónica: Combina colores Alcista/Bajista con flechas direccionales y etiquetas explícitas ALCISTA/BAJISTA.",
                    "Reloj de sesión NY (EST): Mostrar cuenta regresiva a apertura/cierre de mercado evita programar órdenes fuera de liquidez.",
                    "Tipografía tabular (JetBrains Mono): Mantiene precios, porcentajes y niveles SL/TP alineados verticalmente sin saltos visuales.",
                    "Backtest visual en gráfico: Superponer líneas punteadas de SL (-4%) y TP (+8%) sobre las velas permite validar la distancia técnica antes de operar."
                )
            )
        }
    }
}

@Composable
private fun AdvisorySectionCard(
    title: String,
    icon: ImageVector,
    accent: Color,
    items: List<String>
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = ObsidianSurface),
        border = BorderStroke(1.dp, ObsidianOutline),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, contentDescription = null, tint = accent)
                Spacer(Modifier.width(8.dp))
                Text(title, style = MaterialTheme.typography.titleMedium, color = IceText)
            }
            items.forEach { text ->
                Row(verticalAlignment = Alignment.Top) {
                    Icon(
                        Icons.Default.CheckCircle,
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier
                            .padding(top = 2.dp)
                            .size(16.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(text, style = MaterialTheme.typography.bodySmall, color = SlateText)
                }
            }
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF070C17)
@Composable
fun RiskAndSecurityScreenPreview() {
    PulsoLabTheme {
        RiskAndSecurityScreen(
            riskConfig = RiskConfig(),
            onUpdateRiskConfig = {}
        )
    }
}
