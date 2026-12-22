package com.agelectronica.doctor4assistant.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color`nimport androidx.compose.ui.graphics.toImageBitmap`
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.agelectronica.doctor4assistant.data.local.config.AiConfig
import com.agelectronica.doctor4assistant.data.local.config.SucursalConfig
import com.agelectronica.doctor4assistant.domain.model.AgentPhase
import com.agelectronica.doctor4assistant.domain.model.ChatTurn
import com.agelectronica.doctor4assistant.domain.model.ProductRecord
import com.agelectronica.doctor4assistant.domain.orchestrator.AssistantUiState

private val BgDark = Color(0xFF090D16)
private val SurfaceCard = Color(0xFF131B2E)
private val AccentCyan = Color(0xFF22D3EE)
private val AccentBlue = Color(0xFF3B82F6)
private val AccentAmber = Color(0xFFF59E0B)
private val AccentRed = Color(0xFFEF4444)
private val TextPrimary = Color(0xFFF8FAFC)
private val TextSecondary = Color(0xFF94A3B8)

@Composable
fun AssistantScreen(
    state: AssistantUiState,
    aiConfig: AiConfig,
    sucursalConfig: SucursalConfig,
    onStartListening: () -> Unit,
    onInterrupt: () -> Unit,
    onSubmitText: (String) -> Unit,
    onSelectModel: (String) -> Unit,
    onToggleContinuous: (Boolean) -> Unit,
    onSaveSucursal: (SucursalConfig) -> Unit,
    onResetSucursal: () -> Unit
) {
    var showSettings by remember { mutableStateOf(false) }
    var showTextInput by remember { mutableStateOf(!state.sttAvailable) }
    var textDraft by remember { mutableStateOf("") }
    val listState = rememberLazyListState()

    LaunchedEffect(state.turns.size, state.turns.lastOrNull()?.text?.length) {
        if (state.turns.isNotEmpty()) {
            listState.animateScrollToItem(state.turns.lastIndex)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(BgDark)
            .padding(horizontal = 24.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Barra superior institucional
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                Text(
                    text = "AG ELECTRÃ“NICA",
                    color = AccentCyan,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 1.5.sp
                )
                Text(
                    text = "Asistente TERO Â· ${state.indexedProductsCount} partes indexadas",
                    color = TextSecondary,
                    fontSize = 14.sp
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                IconButton(onClick = { showTextInput = !showTextInput }) {
                    Icon(
                        imageVector = Icons.Default.Keyboard,
                        contentDescription = "Teclado",
                        tint = if (showTextInput) AccentCyan else TextSecondary
                    )
                }
                IconButton(onClick = { showSettings = true }) {
                    Icon(
                        imageVector = Icons.Default.Settings,
                        contentDescription = "ConfiguraciÃ³n tÃ©cnica",
                        tint = TextSecondary
                    )
                }
            }
        }

        // Rostro / Orbe reactivo estilo OpenJarvis para pantalla vertical de 27"
        RobotOrbHeader(
            phase = state.phase,
            partialTranscript = state.partialTranscript,
            sttHint = state.sttHint,
            activeModel = state.activeModel
        )

        // Historial conversacional
        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            items(state.turns, key = { it.id }) { turn ->
                ChatBubbleItem(turn = turn)
            }
        }

        // Fichas de catÃ¡logo encontradas (NUM_PARTE + PARTE + CES + QR)
        if (state.activeProducts.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Mis 3 mejores opciones (escanea el QR para precio y existencia en agelectronica.com)",
                    color = AccentCyan,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold
                )
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    items(state.activeProducts, key = { it.id }) { product ->
                        ProductCatalogCard(product = product)
                    }
                }
            }
        }

        // Chips de consulta rÃ¡pida tÃ¡ctil
        val quickPrompts = listOf(
            "Capacitor 0.1uF 250V",
            "Adaptador SOP a DIP 16",
            "Â¿Tienen NVIDIA Jetson?",
            "Â¿DÃ³nde compro o cotizo?"
        )
        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            items(quickPrompts) { prompt ->
                AssistChip(
                    onClick = { onSubmitText(prompt) },
                    label = { Text(prompt, color = TextPrimary, fontSize = 14.sp) },
                    colors = AssistChipDefaults.assistChipColors(containerColor = SurfaceCard)
                )
            }
        }

        // Entrada de texto opcional / fallback si la ROM no tiene STT de Google
        if (showTextInput) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = textDraft,
                    onValueChange = { textDraft = it },
                    modifier = Modifier.weight(1f),
                    placeholder = { Text("Escribe tu consulta o nÃºmero de parte...", color = TextSecondary) },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary,
                        focusedBorderColor = AccentCyan,
                        unfocusedBorderColor = TextSecondary
                    ),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = {
                        if (textDraft.isNotBlank()) {
                            onSubmitText(textDraft)
                            textDraft = ""
                        }
                    })
                )
                Button(
                    onClick = {
                        if (textDraft.isNotBlank()) {
                            onSubmitText(textDraft)
                            textDraft = ""
                        }
                    },
                    modifier = Modifier.height(54.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = AccentBlue)
                ) {
                    Icon(Icons.Default.Send, contentDescription = "Enviar")
                }
            }
        }

        // BotÃ³n principal de Voz / Barge-In (InterrupciÃ³n)
        val isBusy = state.phase == AgentPhase.SPEAKING || state.phase == AgentPhase.THINKING
        Button(
            onClick = {
                if (isBusy) onInterrupt() else onStartListening()
            },
            modifier = Modifier
                .fillMaxWidth()
                .height(72.dp),
            shape = RoundedCornerShape(18.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = when {
                    isBusy -> AccentRed
                    state.phase == AgentPhase.LISTENING -> AccentAmber
                    else -> AccentBlue
                }
            )
        ) {
            Icon(
                imageVector = when {
                    isBusy -> Icons.Default.StopCircle
                    state.phase == AgentPhase.LISTENING -> Icons.Default.GraphicEq
                    else -> Icons.Default.Mic
                },
                contentDescription = null,
                modifier = Modifier.size(30.dp)
            )
            Spacer(Modifier.width(12.dp))
            Text(
                text = when {
                    isBusy -> "INTERRUMPIR Y HABLAR (BARGE-IN)"
                    state.phase == AgentPhase.LISTENING -> "ESCUCHANDO... (TOCA PARA REINICIAR)"
                    state.sttAvailable -> "TOCA PARA HABLAR EN ESPAÃ‘OL"
                    else -> "STT NATIVO NO DISPONIBLE Â· USA EL TECLADO"
                },
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }

    if (showSettings) {
        SettingsDialog(
            aiConfig = aiConfig,
            sucursalConfig = sucursalConfig,
            sttAvailable = state.sttAvailable,
            indexedCount = state.indexedProductsCount,
            onDismiss = { showSettings = false },
            onSelectModel = onSelectModel,
            onToggleContinuous = onToggleContinuous,
            onSaveSucursal = onSaveSucursal,
            onResetSucursal = onResetSucursal
        )
    }
}

@Composable
private fun RobotOrbHeader(
    phase: AgentPhase,
    partialTranscript: String,
    sttHint: String,
    activeModel: String
) {
    val infiniteTransition = rememberInfiniteTransition(label = "orb")
    val pulse by infiniteTransition.animateFloat(
        initialValue = 0.92f,
        targetValue = 1.08f,
        animationSpec = infiniteRepeatable(
            animation = tween(900, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse"
    )

    val phaseColor = when (phase) {
        AgentPhase.LISTENING -> AccentCyan
        AgentPhase.THINKING -> AccentAmber
        AgentPhase.SPEAKING -> Color(0xFF10B981)
        AgentPhase.ERROR -> AccentRed
        AgentPhase.IDLE -> AccentBlue
    }

    val phaseLabel = when (phase) {
        AgentPhase.IDLE -> "Listo para atenderte"
        AgentPhase.LISTENING -> "Escuchando..."
        AgentPhase.THINKING -> "Buscando en catÃ¡logo y pensando..."
        AgentPhase.SPEAKING -> "Respondiendo..."
        AgentPhase.ERROR -> "Error de conexiÃ³n"
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(SurfaceCard)
            .border(1.dp, phaseColor.copy(alpha = 0.5f), RoundedCornerShape(20.dp))
            .padding(18.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        Box(
            modifier = Modifier.size(96.dp),
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val r = (size.minDimension / 2f) * if (phase != AgentPhase.IDLE) pulse else 1f
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(phaseColor.copy(alpha = 0.45f), Color.Transparent)
                    ),
                    radius = r
                )
                drawCircle(
                    color = BgDark,
                    radius = size.minDimension * 0.34f
                )
                // Ojos digitales del asistente DOCTOR4
                val eyeY = center.y - 4f
                drawCircle(color = phaseColor, radius = 7f, center = Offset(center.x - 16f, eyeY))
                drawCircle(color = phaseColor, radius = 7f, center = Offset(center.x + 16f, eyeY))
                // LÃ­nea de voz
                drawLine(
                    color = phaseColor,
                    start = Offset(center.x - 16f, center.y + 16f),
                    end = Offset(center.x + 16f, center.y + 16f),
                    strokeWidth = if (phase == AgentPhase.SPEAKING) 6f else 3f,
                    cap = StrokeCap.Round
                )
            }
        }

        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = phaseLabel,
                color = phaseColor,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold
            )
            if (partialTranscript.isNotBlank()) {
                Text(
                    text = "\"$partialTranscript\"",
                    color = TextPrimary,
                    fontSize = 16.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            } else {
                Text(
                    text = sttHint,
                    color = TextSecondary,
                    fontSize = 14.sp,
                    maxLines = 2
                )
            }
            Text(
                text = "TERO Â· asistente de AG ElectrÃ³nica",
                color = TextSecondary.copy(alpha = 0.75f),
                fontSize = 12.sp
            )
        }
    }
}

@Composable
private fun ChatBubbleItem(turn: ChatTurn) {
    val align = if (turn.isUser) Alignment.End else Alignment.Start
    val bg = if (turn.isUser) AccentBlue.copy(alpha = 0.25f) else SurfaceCard
    val border = if (turn.isUser) AccentBlue else AccentCyan.copy(alpha = 0.35f)

    Column(modifier = Modifier.fillMaxWidth(), horizontalAlignment = align) {
        Box(
            modifier = Modifier
                .widthIn(max = 860.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(bg)
                .border(1.dp, border, RoundedCornerShape(18.dp))
                .padding(horizontal = 20.dp, vertical = 14.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = if (turn.isUser) "Cliente" else "TERO",
                    color = if (turn.isUser) AccentCyan else AccentAmber,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = turn.text.ifBlank { if (turn.isStreaming) "..." else "" },
                    color = TextPrimary,
                    fontSize = 19.sp,
                    lineHeight = 27.sp
                )
            }
        }
    }
}

@Composable
private fun ProductCatalogCard(product: ProductRecord) {
    val qrBitmap = remember(product.catalogUrl) {
        QrCodeGenerator.generateBitmap(product.catalogUrl, 170)?.toImageBitmap()
    }

    Row(
        modifier = Modifier
            .width(460.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(SurfaceCard)
            .border(1.dp, AccentCyan.copy(alpha = 0.4f), RoundedCornerShape(16.dp))
            .padding(14.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = product.numParte,
                color = AccentCyan,
                fontSize = 18.sp,
                fontWeight = FontWeight.ExtraBold,
                fontFamily = FontFamily.Monospace
            )
            if (product.parte.isNotBlank() && product.parte != product.numParte) {
                Text(
                    text = "Alt: ${product.parte}",
                    color = AccentAmber,
                    fontSize = 13.sp,
                    fontFamily = FontFamily.Monospace
                )
            }
            Text(
                text = product.ces,
                color = TextPrimary,
                fontSize = 14.sp,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "agelectronica.com",
                color = TextSecondary,
                fontSize = 12.sp
            )
        }

        if (qrBitmap != null) {
            Box(
                modifier = Modifier
                    .size(104.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color.White)
                    .padding(4.dp),
                contentAlignment = Alignment.Center
            ) {
                Image(
                    bitmap = qrBitmap,
                    contentDescription = "QR ${product.numParte}",
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
    }
}



