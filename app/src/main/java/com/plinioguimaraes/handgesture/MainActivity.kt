package com.plinioguimaraes.handgesture

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.plinioguimaraes.handgesture.ui.theme.HandGestureTheme
import com.plinioguimaraes.handgesture.ui.theme.HeartRed
import com.plinioguimaraes.handgesture.ui.theme.MutedText
import kotlin.math.abs

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            HandGestureTheme {
                Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
                    HeartRateScreen(modifier = Modifier.padding(innerPadding))
                }
            }
        }
    }
}

@Composable
fun HeartRateScreen(
    modifier: Modifier = Modifier,
    viewModel: HeartRateViewModel = viewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val measuring = state.phase == MeasurementPhase.MEASURING ||
        state.phase == MeasurementPhase.CALIBRATING

    // Mantém a tela ligada durante a medição.
    val window = (androidx.compose.ui.platform.LocalContext.current as? ComponentActivity)?.window
    LaunchedEffect(measuring) {
        if (measuring) window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        else window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        Spacer(Modifier.height(8.dp))
        Text(
            text = "Monitor de Batimentos",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground,
        )
        Text(
            text = "Usando o acelerômetro do celular",
            style = MaterialTheme.typography.bodyMedium,
            color = MutedText,
        )

        BeatingHeart(bpm = state.bpm, lastBeatAtMs = state.lastBeatAtMs)

        StatusBlock(state = state)

        WaveformCard(waveform = state.waveform)

        Spacer(Modifier.height(4.dp))

        InstructionsCard()

        Button(
            onClick = { viewModel.toggleMeasuring() },
            enabled = state.phase != MeasurementPhase.NO_SENSOR,
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp),
            colors = ButtonDefaults.buttonColors(containerColor = HeartRed),
        ) {
            Text(
                text = if (measuring) "Parar medição" else "Iniciar medição",
                fontSize = 18.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun BeatingHeart(bpm: Int, lastBeatAtMs: Long) {
    // Cada batimento detectado dispara uma pulsação da escala do coração.
    var scale by remember { mutableFloatStateOf(1f) }
    val animatedScale by animateFloatAsState(
        targetValue = scale,
        animationSpec = tween(durationMillis = 120),
        label = "heartScale",
    )
    LaunchedEffect(lastBeatAtMs) {
        if (lastBeatAtMs != 0L) {
            scale = 1.35f
            kotlinx.coroutines.delay(120)
            scale = 1f
        }
    }

    Box(contentAlignment = Alignment.Center, modifier = Modifier.size(220.dp)) {
        Icon(
            imageVector = Icons.Filled.Favorite,
            contentDescription = "Coração",
            tint = HeartRed,
            modifier = Modifier
                .size(200.dp)
                .graphicsLayer(scaleX = animatedScale, scaleY = animatedScale),
        )
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = if (bpm > 0) "$bpm" else "--",
                fontSize = 64.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White,
            )
            Text(text = "BPM", fontSize = 18.sp, color = Color.White)
        }
    }
}

@Composable
private fun StatusBlock(state: HeartRateUiState) {
    val (message, showConfidence) = when (state.phase) {
        MeasurementPhase.IDLE -> "Toque em iniciar e apoie o celular no peito" to false
        MeasurementPhase.NO_SENSOR -> "Este dispositivo não possui acelerômetro" to false
        MeasurementPhase.CALIBRATING -> "Calibrando o sensor…" to false
        MeasurementPhase.MEASURING ->
            if (state.confidence <= 0f) "Fique parado, detectando batimentos…" to false
            else "Medindo — batimentos detectados: ${state.beatCount}" to true
    }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodyLarge,
            color = MutedText,
            textAlign = TextAlign.Center,
        )
        if (showConfidence) {
            Spacer(Modifier.height(10.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text("Confiança", color = MutedText, fontSize = 13.sp)
                LinearProgressIndicator(
                    progress = { state.confidence },
                    modifier = Modifier
                        .weight(1f)
                        .height(8.dp),
                    color = HeartRed,
                    trackColor = MaterialTheme.colorScheme.surface,
                )
                Text("${(state.confidence * 100).toInt()}%", color = MutedText, fontSize = 13.sp)
            }
        }
    }
}

@Composable
private fun WaveformCard(waveform: List<Float>) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .height(120.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(16.dp),
    ) {
        Canvas(modifier = Modifier.fillMaxSize().padding(12.dp)) {
            if (waveform.size < 2) return@Canvas

            // Normaliza pela amplitude máxima para preencher a altura.
            val maxAbs = (waveform.maxOfOrNull { abs(it) } ?: 1f).coerceAtLeast(1e-3f)
            val midY = size.height / 2f
            val stepX = size.width / (waveform.size - 1)

            val path = Path()
            waveform.forEachIndexed { i, v ->
                val x = i * stepX
                val y = midY - (v / maxAbs) * (size.height / 2f) * 0.9f
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }

            // Linha central de referência.
            drawLine(
                color = MutedText.copy(alpha = 0.25f),
                start = Offset(0f, midY),
                end = Offset(size.width, midY),
                strokeWidth = 1f,
            )
            drawPath(
                path = path,
                color = HeartRed,
                style = Stroke(width = 3f, cap = StrokeCap.Round),
            )
        }
    }
}

@Composable
private fun InstructionsCard() {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(16.dp),
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                "Como medir",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                "1. Deite-se ou fique em repouso.\n" +
                    "2. Apoie o celular sobre o centro do peito, com a tela para cima.\n" +
                    "3. Respire normalmente e fique parado por alguns segundos.\n" +
                    "4. O acelerômetro capta os micromovimentos de cada batimento.",
                style = MaterialTheme.typography.bodySmall,
                color = MutedText,
            )
            Text(
                "Aviso: aplicativo educativo/experimental. Não substitui equipamentos médicos.",
                style = MaterialTheme.typography.labelSmall,
                color = MutedText,
            )
        }
    }
}
