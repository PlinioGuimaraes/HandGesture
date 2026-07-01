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
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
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
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.plinioguimaraes.handgesture.ui.theme.BreathBlue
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
            .padding(horizontal = 20.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text(
            text = "Monitor de Biometria",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground,
        )
        Text(
            text = "Batimentos e respiração pelo acelerômetro",
            style = MaterialTheme.typography.bodySmall,
            color = MutedText,
        )

        // O próprio coração é o botão de iniciar/parar.
        BeatingHeart(
            bpm = state.bpm,
            lastBeatAtMs = state.lastBeatAtMs,
            enabled = state.phase != MeasurementPhase.NO_SENSOR,
            onToggle = { viewModel.toggleMeasuring() },
        )
        Text(
            text = if (measuring) "Toque no coração para parar" else "Toque no coração para iniciar",
            style = MaterialTheme.typography.labelMedium,
            color = MutedText,
        )

        StatusLine(state = state)

        MetricCard(
            emoji = "❤️",
            title = "Batimentos",
            value = state.bpm,
            unit = "BPM",
            count = state.beatCount,
            countLabel = "batidas",
            confidence = state.bpmConfidence,
            waveform = state.heartWaveform,
            color = HeartRed,
        )

        MetricCard(
            emoji = "🫁",
            title = "Respiração",
            value = state.rpm,
            unit = "rpm",
            count = state.breathCount,
            countLabel = "ciclos",
            confidence = state.rpmConfidence,
            waveform = state.respWaveform,
            color = BreathBlue,
        )

        // Instruções só aparecem em repouso, para não gerar rolagem ao medir.
        if (state.phase == MeasurementPhase.IDLE || state.phase == MeasurementPhase.NO_SENSOR) {
            InstructionsCard()
        }

        Spacer(Modifier.height(4.dp))
    }
}

@Composable
private fun BeatingHeart(
    bpm: Int,
    lastBeatAtMs: Long,
    enabled: Boolean,
    onToggle: () -> Unit,
) {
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

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(180.dp)
            .clickable(enabled = enabled) { onToggle() },
    ) {
        Icon(
            imageVector = Icons.Filled.Favorite,
            contentDescription = "Iniciar ou parar a medição",
            tint = HeartRed,
            modifier = Modifier
                .size(170.dp)
                .graphicsLayer(scaleX = animatedScale, scaleY = animatedScale),
        )
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = if (bpm > 0) "$bpm" else "--",
                fontSize = 56.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White,
            )
            Text(text = "BPM", fontSize = 16.sp, color = Color.White)
        }
    }
}

@Composable
private fun StatusLine(state: HeartRateUiState) {
    val message = when (state.phase) {
        MeasurementPhase.IDLE -> "Apoie o celular no peito e toque no coração"
        MeasurementPhase.NO_SENSOR -> "Este dispositivo não possui acelerômetro"
        MeasurementPhase.CALIBRATING -> "Calibrando o sensor…"
        MeasurementPhase.MEASURING ->
            if (state.bpmConfidence <= 0f && state.rpmConfidence <= 0f) "Fique parado, detectando…"
            else "Medindo — mantenha-se imóvel"
    }
    Text(
        text = message,
        style = MaterialTheme.typography.bodyMedium,
        color = MutedText,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun MetricCard(
    emoji: String,
    title: String,
    value: Int,
    unit: String,
    count: Int,
    countLabel: String,
    confidence: Float,
    waveform: List<Float>,
    color: Color,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(16.dp),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column {
                    Text(
                        "$emoji  $title",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        "$count $countLabel",
                        style = MaterialTheme.typography.labelSmall,
                        color = MutedText,
                    )
                }
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(
                        text = if (value > 0) "$value" else "--",
                        fontSize = 40.sp,
                        fontWeight = FontWeight.Bold,
                        color = color,
                    )
                    Spacer(Modifier.size(4.dp))
                    Text(
                        text = unit,
                        style = MaterialTheme.typography.labelMedium,
                        color = MutedText,
                        modifier = Modifier.padding(bottom = 8.dp),
                    )
                }
            }

            Waveform(
                waveform = waveform,
                color = color,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(60.dp),
            )

            LinearProgressIndicator(
                progress = { confidence },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp),
                color = color,
                trackColor = MaterialTheme.colorScheme.background,
            )
        }
    }
}

@Composable
private fun Waveform(waveform: List<Float>, color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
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

        drawLine(
            color = MutedText.copy(alpha = 0.25f),
            start = Offset(0f, midY),
            end = Offset(size.width, midY),
            strokeWidth = 1f,
        )
        drawPath(
            path = path,
            color = color,
            style = Stroke(width = 3f, cap = StrokeCap.Round),
        )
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
                    "3. Toque no coração e fique imóvel, respirando normalmente.\n" +
                    "4. O acelerômetro capta os batimentos (movimento rápido) e a " +
                    "respiração (movimento lento do tórax).",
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
