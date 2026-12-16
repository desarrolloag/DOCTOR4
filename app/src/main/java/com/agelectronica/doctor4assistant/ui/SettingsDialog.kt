package com.agelectronica.doctor4assistant.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.agelectronica.doctor4assistant.data.local.config.AiConfig
import com.agelectronica.doctor4assistant.data.local.config.SucursalConfig

@Composable
fun SettingsDialog(
    aiConfig: AiConfig,
    sucursalConfig: SucursalConfig,
    sttAvailable: Boolean,
    indexedCount: Int,
    onDismiss: () -> Unit,
    onSelectModel: (String) -> Unit,
    onToggleContinuous: (Boolean) -> Unit,
    onSaveSucursal: (SucursalConfig) -> Unit,
    onResetSucursal: () -> Unit
) {
    var pinInput by remember { mutableStateOf("") }
    var unlocked by remember { mutableStateOf(false) }
    var pinError by remember { mutableStateOf(false) }

    var nombre by remember(sucursalConfig) { mutableStateOf(sucursalConfig.nombreSucursal) }
    var direccion by remember(sucursalConfig) { mutableStateOf(sucursalConfig.direccion) }
    var horario by remember(sucursalConfig) { mutableStateOf(sucursalConfig.horario) }
    var telefono by remember(sucursalConfig) { mutableStateOf(sucursalConfig.telefono) }
    var whatsapp by remember(sucursalConfig) { mutableStateOf(sucursalConfig.whatsapp) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = if (unlocked) "Panel Técnico · DOCTOR4-ROBOT" else "Acceso Técnico",
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            if (!unlocked) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Ingresa el PIN de administrador (por defecto: ${aiConfig.kioskPin}):")
                    OutlinedTextField(
                        value = pinInput,
                        onValueChange = {
                            pinInput = it
                            pinError = false
                        },
                        label = { Text("PIN") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        isError = pinError
                    )
                    if (pinError) {
                        Text("PIN incorrecto", color = MaterialTheme.colorScheme.error)
                    }
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 520.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text("Diagnóstico local", fontWeight = FontWeight.Bold)
                    Text("• Productos indexados (FTS5): $indexedCount")
                    Text("• STT nativo Google (es-MX): ${if (sttAvailable) "Disponible" else "No disponible en esta ROM (usar teclado)"}")

                    HorizontalDivider()
                    Text("Modelo NVIDIA NIM activo", fontWeight = FontWeight.Bold)
                    aiConfig.availableModels.forEach { model ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            RadioButton(
                                selected = model == aiConfig.activeModel,
                                onClick = { onSelectModel(model) }
                            )
                            Text(
                                text = model,
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(top = 12.dp)
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Escucha continua automática", modifier = Modifier.weight(1f))
                        Switch(
                            checked = aiConfig.continuousListeningDefault,
                            onCheckedChange = onToggleContinuous
                        )
                    }

                    HorizontalDivider()
                    Text("Datos editables de sucursal", fontWeight = FontWeight.Bold)
                    OutlinedTextField(value = nombre, onValueChange = { nombre = it }, label = { Text("Nombre sucursal") }, singleLine = true)
                    OutlinedTextField(value = direccion, onValueChange = { direccion = it }, label = { Text("Dirección") })
                    OutlinedTextField(value = horario, onValueChange = { horario = it }, label = { Text("Horario") }, singleLine = true)
                    OutlinedTextField(value = telefono, onValueChange = { telefono = it }, label = { Text("Teléfono") }, singleLine = true)
                    OutlinedTextField(value = whatsapp, onValueChange = { whatsapp = it }, label = { Text("WhatsApp") }, singleLine = true)
                }
            }
        },
        confirmButton = {
            if (!unlocked) {
                Button(onClick = {
                    if (pinInput == aiConfig.kioskPin) unlocked = true else pinError = true
                }) {
                    Text("Desbloquear")
                }
            } else {
                Button(onClick = {
                    onSaveSucursal(
                        sucursalConfig.copy(
                            nombreSucursal = nombre.trim(),
                            direccion = direccion.trim(),
                            horario = horario.trim(),
                            telefono = telefono.trim(),
                            whatsapp = whatsapp.trim()
                        )
                    )
                    onDismiss()
                }) {
                    Text("Guardar")
                }
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (unlocked) {
                    TextButton(onClick = onResetSucursal) {
                        Text("Restaurar JSON")
                    }
                }
                TextButton(onClick = onDismiss) {
                    Text("Cerrar")
                }
            }
        }
    )
}
