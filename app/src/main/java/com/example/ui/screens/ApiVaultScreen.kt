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
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.NetworkCheck
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.example.data.security.SecureKeyVault
import com.example.data.security.VaultSummary
import com.example.ui.theme.AccentAmber
import com.example.ui.theme.AccentCyan
import com.example.ui.theme.BearCrimson
import com.example.ui.theme.BearCrimsonDim
import com.example.ui.theme.BullEmerald
import com.example.ui.theme.BullEmeraldDim
import com.example.ui.theme.IceText
import com.example.ui.theme.MonoLabelSmall
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.ObsidianOutline
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.ObsidianSurfaceHigh
import com.example.ui.theme.SlateText
import com.example.ui.viewmodel.BrokerConnectionTestState

@Composable
fun ApiVaultScreen(
    vaultSummary: VaultSummary,
    testState: BrokerConnectionTestState,
    onSaveCredentials: (
        baseUrl: String,
        apiKeyId: String,
        apiSecret: String,
        useExternal: Boolean,
        isLiveMode: Boolean
    ) -> Unit,
    onToggleExternal: (Boolean) -> Unit,
    onTestConnection: () -> Unit,
    onClearVault: () -> Unit,
    modifier: Modifier = Modifier
) {
    var baseUrl by remember(vaultSummary.baseUrl) { mutableStateOf(vaultSummary.baseUrl) }
    var isLiveMode by remember(vaultSummary.isLiveMode, vaultSummary.baseUrl) {
        mutableStateOf(
            if (vaultSummary.isConfigured) vaultSummary.isLiveMode
            else SecureKeyVault.detectLiveEndpoint(baseUrl)
        )
    }
    var apiKeyId by remember { mutableStateOf("") }
    var apiSecret by remember { mutableStateOf("") }
    var showSecret by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Text(
                "Bóveda Cifrada · API Bróker",
                style = MaterialTheme.typography.headlineSmall,
                color = IceText
            )
            Spacer(Modifier.height(4.dp))
            Text(
                "Conecta tu bróker (Live Real o Paper Sandbox) vía HTTPS. Ninguna clave se almacena en el código: todo se cifra localmente en Android Keystore (AES-256-GCM).",
                style = MaterialTheme.typography.bodySmall,
                color = SlateText
            )
        }

        item {
            val borderColor = when {
                vaultSummary.useExternalBrokerApi && vaultSummary.isLiveMode -> BearCrimson.copy(alpha = 0.7f)
                vaultSummary.isConfigured -> BullEmerald.copy(alpha = 0.6f)
                else -> ObsidianOutline
            }
            Card(
                colors = CardDefaults.cardColors(containerColor = ObsidianSurface),
                border = BorderStroke(1.dp, borderColor),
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
                                Icons.Default.Lock,
                                contentDescription = null,
                                tint = when {
                                    vaultSummary.useExternalBrokerApi && vaultSummary.isLiveMode -> BearCrimson
                                    vaultSummary.isConfigured -> BullEmerald
                                    else -> AccentAmber
                                }
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                when {
                                    vaultSummary.useExternalBrokerApi && vaultSummary.isLiveMode -> "Bróker LIVE Activo (Dinero Real)"
                                    vaultSummary.isConfigured -> "Bóveda Activa (Cifrado Hardware)"
                                    else -> "Sin Claves (Simulador Local)"
                                },
                                style = MaterialTheme.typography.titleMedium,
                                color = IceText
                            )
                        }
                    }

                    if (vaultSummary.isConfigured) {
                        Text(
                            "Endpoint: ${vaultSummary.baseUrl}",
                            style = MonoLabelSmall,
                            color = if (vaultSummary.isLiveMode) BearCrimson else AccentCyan
                        )
                        Text(
                            "Key ID guardada: ${vaultSummary.maskedKeyId} · Secret: ••••••••",
                            style = MonoLabelSmall,
                            color = SlateText
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "Enviar órdenes programadas al bróker conectado",
                                style = MaterialTheme.typography.bodySmall,
                                color = IceText,
                                modifier = Modifier.weight(1f)
                            )
                            Switch(
                                checked = vaultSummary.useExternalBrokerApi,
                                onCheckedChange = onToggleExternal,
                                modifier = Modifier.testTag("toggle_external_paper_api")
                            )
                        }
                    }
                }
            }
        }

        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = ObsidianSurface),
                border = BorderStroke(1.dp, ObsidianOutline),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Key, contentDescription = null, tint = AccentCyan)
                        Spacer(Modifier.width(8.dp))
                        Text("Configurar Conexión Bróker (REST HTTPS)", style = MaterialTheme.typography.titleMedium)
                    }

                    // Live vs Paper Environment Preset Selector
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        FilterChip(
                            selected = isLiveMode,
                            onClick = {
                                isLiveMode = true
                                baseUrl = VaultSummary.DEFAULT_LIVE_URL
                            },
                            label = { Text("Bróker LIVE (Real)") },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = BearCrimsonDim,
                                selectedLabelColor = BearCrimson
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("vault_mode_live")
                        )
                        FilterChip(
                            selected = !isLiveMode,
                            onClick = {
                                isLiveMode = false
                                baseUrl = VaultSummary.DEFAULT_PAPER_URL
                            },
                            label = { Text("Paper (Pruebas)") },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = BullEmeraldDim,
                                selectedLabelColor = BullEmerald
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("vault_mode_paper")
                        )
                    }

                    Surface(
                        color = ObsidianSurfaceHigh,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(
                            1.dp,
                            if (isLiveMode) BearCrimson.copy(alpha = 0.55f) else AccentAmber.copy(alpha = 0.45f)
                        )
                    ) {
                        Text(
                            if (isLiveMode) {
                                "MODO LIVE (Dinero Real): Verifica que tus API Keys tengan únicamente permisos de lectura y trading (sin retiros) y que tu endpoint sea HTTPS."
                            } else {
                                "MODO PAPER: Entorno de pruebas sin riesgo real (ej. https://paper-api.alpaca.markets/)."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = if (isLiveMode) BearCrimson else AccentAmber,
                            modifier = Modifier.padding(10.dp)
                        )
                    }

                    OutlinedTextField(
                        value = baseUrl,
                        onValueChange = {
                            baseUrl = it
                            isLiveMode = SecureKeyVault.detectLiveEndpoint(it)
                        },
                        label = { Text("Endpoint HTTPS del Bróker") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("vault_url_input")
                    )

                    OutlinedTextField(
                        value = apiKeyId,
                        onValueChange = { apiKeyId = it },
                        label = { Text("API Key ID (APCA-API-KEY-ID)") },
                        placeholder = {
                            Text(if (vaultSummary.isConfigured) vaultSummary.maskedKeyId else "AK... / PK...")
                        },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("vault_key_input")
                    )

                    OutlinedTextField(
                        value = apiSecret,
                        onValueChange = { apiSecret = it },
                        label = { Text("API Secret Key") },
                        singleLine = true,
                        visualTransformation = if (showSecret) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton(onClick = { showSecret = !showSecret }) {
                                Icon(
                                    if (showSecret) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                    contentDescription = "Mostrar u ocultar secreto"
                                )
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("vault_secret_input")
                    )

                    Button(
                        onClick = {
                            // Capture the values before clearing the inputs: the ViewModel persists
                            // them asynchronously, so emptying the fields first would save blanks.
                            val keyToSave = apiKeyId
                            val secretToSave = apiSecret
                            onSaveCredentials(baseUrl, keyToSave, secretToSave, true, isLiveMode)
                            apiKeyId = ""
                            apiSecret = ""
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (isLiveMode) BearCrimson else BullEmerald,
                            contentColor = if (isLiveMode) IceText else ObsidianBg
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("vault_save_button")
                    ) {
                        Text(
                            if (isLiveMode) "Guardar Claves LIVE en Bóveda" else "Guardar Claves Paper en Bóveda",
                            fontWeight = FontWeight.Bold
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = onTestConnection,
                            border = BorderStroke(1.dp, AccentCyan),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = AccentCyan),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("vault_test_button")
                        ) {
                            Icon(Icons.Default.NetworkCheck, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Probar y Sincronizar")
                        }

                        if (vaultSummary.isConfigured) {
                            OutlinedButton(
                                onClick = onClearVault,
                                border = BorderStroke(1.dp, BearCrimson),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = BearCrimson),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("vault_clear_button")
                            ) {
                                Icon(Icons.Default.DeleteForever, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Borrar")
                            }
                        }
                    }

                    when (testState) {
                        BrokerConnectionTestState.Idle -> Unit
                        BrokerConnectionTestState.Testing -> {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                Spacer(Modifier.width(8.dp))
                                Text("Verificando TLS y sincronizando capital del bróker...", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                        is BrokerConnectionTestState.Success -> {
                            Surface(
                                color = BullEmeraldDim.copy(alpha = 0.4f),
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, BullEmerald)
                            ) {
                                Row(
                                    modifier = Modifier.padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(Icons.Default.CheckCircle, contentDescription = null, tint = BullEmerald)
                                    Spacer(Modifier.width(8.dp))
                                    Text(testState.message, style = MaterialTheme.typography.bodySmall, color = IceText)
                                }
                            }
                        }
                        is BrokerConnectionTestState.Error -> {
                            Surface(
                                color = BearCrimsonDim.copy(alpha = 0.4f),
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, BearCrimson)
                            ) {
                                Row(
                                    modifier = Modifier.padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(Icons.Default.Warning, contentDescription = null, tint = BearCrimson)
                                    Spacer(Modifier.width(8.dp))
                                    Text(testState.message, style = MaterialTheme.typography.bodySmall, color = IceText)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@androidx.compose.ui.tooling.preview.Preview(showBackground = true, backgroundColor = 0xFF070C17)
@Composable
fun ApiVaultScreenPreview() {
    com.example.ui.theme.PulsoLabTheme {
        ApiVaultScreen(
            vaultSummary = VaultSummary(),
            testState = BrokerConnectionTestState.Idle,
            onSaveCredentials = { _, _, _, _, _ -> },
            onToggleExternal = {},
            onTestConnection = {},
            onClearVault = {}
        )
    }
}
