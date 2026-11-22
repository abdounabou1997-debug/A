package com.example.ui.components

import android.annotation.SuppressLint
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.BlurOn
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.ai.quantum.BlochQubitPoint
import com.example.ai.quantum.QuantumDiagnosticsSnapshot
import com.example.data.local.EntangleEntity
import com.example.ui.theme.AmberSecondary
import com.example.ui.theme.CarbonSurface
import com.example.ui.theme.CoralPrimary
import com.example.ui.theme.CyanTertiary
import com.example.ui.theme.EmeraldHealthy
import com.example.ui.theme.GraphiteBorder
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.NoirVioletPrimary
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.SlateSurface
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import kotlin.math.abs

/**
 * Quantum Diagnostics & Visualization dashboard card for Sarah-Neural v1:
 * - Superposition Index (SI = Σ |β|² / N) trend sparkline
 * - D3.js Bloch Sphere state-vector visualization
 * - Bell-state Entanglement Heatmap across contexts
 * - Interactive QIEA Pruning, Entanglement Collapse, and Quantum Training Step controls
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun QuantumMetricsSection(
    snapshot: QuantumDiagnosticsSnapshot,
    onRunQuantumPrune: () -> Unit,
    onCollapseEntanglement: () -> Unit,
    onRunQuantumTrainStep: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = CarbonSurface,
        border = BorderStroke(1.dp, CyanTertiary.copy(alpha = 0.40f)),
        modifier = modifier
            .fillMaxWidth()
            .testTag("quantum_metrics_card")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Rounded.BlurOn, contentDescription = null, tint = CyanTertiary)
                    Text(
                        text = "Quantum-Neural Diagnostics",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                StatusPill(
                    label = "SI ${"%.2f".format(Locale.US, snapshot.superpositionIndex)}",
                    color = CyanTertiary
                )
            }

            // KPI Telemetry Pills
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                StatusPill("Qubits ${snapshot.topBlochQubits.size}", CoralPrimary)
                StatusPill("Entangled ${snapshot.entanglementCount}", NoirVioletPrimary)
                StatusPill("Density ${(snapshot.entanglementDensity * 100).toInt()}%", AmberSecondary)
                StatusPill("QIEA Prunes ${snapshot.pruningEventsCount}", EmeraldHealthy)
                StatusPill("Q-Steps ${snapshot.trainingStepsCount}", CyanTertiary)
            }

            // Superposition Index Trend Sparkline
            SuperpositionIndexTrendStrip(
                siHistory = snapshot.siHistory,
                currentSi = snapshot.superpositionIndex
            )

            // D3.js Bloch Sphere View
            BlochSphereView(
                qubits = snapshot.topBlochQubits,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(220.dp)
            )

            // Entanglement Contextual Heatmap
            EntangleHeatmap(
                entanglements = snapshot.activeEntanglements,
                modifier = Modifier.fillMaxWidth()
            )

            // Interactive Quantum Operations
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Button(
                    onClick = onRunQuantumPrune,
                    colors = ButtonDefaults.buttonColors(containerColor = CoralPrimary),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("quantum_run_prune_button")
                ) {
                    Icon(Icons.Rounded.ContentCut, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("QIEA Prune")
                }
                OutlinedButton(
                    onClick = onCollapseEntanglement,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("quantum_collapse_button")
                ) {
                    Icon(Icons.Rounded.Link, contentDescription = null, tint = NoirVioletPrimary)
                    Spacer(Modifier.width(6.dp))
                    Text("Collapse Bell")
                }
                OutlinedButton(
                    onClick = onRunQuantumTrainStep,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("quantum_train_step_button")
                ) {
                    Icon(Icons.Rounded.AutoFixHigh, contentDescription = null, tint = CyanTertiary)
                    Spacer(Modifier.width(6.dp))
                    Text("Q-Train Step")
                }
            }
        }
    }
}

@Composable
private fun SuperpositionIndexTrendStrip(
    siHistory: List<Float>,
    currentSi: Double
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = SlateSurface,
        border = BorderStroke(1.dp, GraphiteBorder),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("superposition_index_strip")
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Superposition Index (SI = Σ|β|² / N)",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = "%.3f".format(Locale.US, currentSi),
                    style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMonoFontFamily),
                    color = CyanTertiary
                )
            }
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(42.dp)
            ) {
                val samples = if (siHistory.size >= 2) siHistory else listOf(0.5f, currentSi.toFloat())
                val path = Path()
                val stepX = size.width / (samples.size - 1).coerceAtLeast(1)
                samples.forEachIndexed { idx, value ->
                    val x = idx * stepX
                    val y = size.height * (1f - value.coerceIn(0f, 1f))
                    if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                drawLine(
                    color = GraphiteBorder,
                    start = Offset(0f, size.height / 2f),
                    end = Offset(size.width, size.height / 2f),
                    strokeWidth = 1.dp.toPx()
                )
                drawPath(
                    path = path,
                    color = CyanTertiary,
                    style = Stroke(width = 2.dp.toPx())
                )
            }
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun BlochSphereView(
    qubits: List<BlochQubitPoint>,
    modifier: Modifier = Modifier
) {
    val payloadJson = remember(qubits) {
        val arr = JSONArray()
        qubits.forEach { q ->
            arr.put(
                JSONObject().apply {
                    put("label", q.label.take(22))
                    put("domain", q.domain)
                    put("alpha", q.alpha)
                    put("beta", q.beta)
                    put("theta", q.blochTheta)
                    put("phi", q.blochPhi)
                    put("p0", q.probabilityZero)
                }
            )
        }
        arr.toString()
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = ObsidianBg,
        border = BorderStroke(1.dp, CyanTertiary.copy(alpha = 0.35f)),
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .testTag("bloch_sphere_view")
    ) {
        AndroidView(
            factory = { ctx ->
                WebView(ctx).apply {
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    setBackgroundColor(android.graphics.Color.parseColor("#0A0C10"))
                    webViewClient = object : WebViewClient() {
                        override fun onPageFinished(view: WebView?, url: String?) {
                            val escaped = JSONObject.quote(payloadJson)
                            view?.evaluateJavascript("window.updateBlochQubits($escaped);", null)
                        }
                    }
                    loadUrl("file:///android_asset/sarah_d3_bloch_sphere.html")
                }
            },
            update = { webView ->
                val escaped = JSONObject.quote(payloadJson)
                webView.evaluateJavascript("window.updateBlochQubits($escaped);", null)
            },
            modifier = Modifier.fillMaxSize()
        )
    }
}

@Composable
fun EntangleHeatmap(
    entanglements: List<EntangleEntity>,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = SlateSurface,
        border = BorderStroke(1.dp, GraphiteBorder),
        modifier = modifier.testTag("entangle_heatmap_card")
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "Bell-State Contextual Entanglement Heatmap",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            if (entanglements.isEmpty()) {
                Text(
                    text = "No entangled concept pairs yet. Interact with Sarah or tap Collapse Bell to seed cross-context links.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                entanglements.take(6).forEach { link ->
                    val strength = abs(link.correlationCoeff).toFloat().coerceIn(0f, 1f)
                    val barColor = if (link.correlationCoeff >= 0.0) EmeraldHealthy else CoralPrimary
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "${link.contextLabelA} ↔ ${link.contextLabelB}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "C = ${"%+.2f".format(Locale.US, link.correlationCoeff)}",
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                color = barColor
                            )
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .background(ObsidianBg)
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(strength.coerceAtLeast(0.08f))
                                    .height(6.dp)
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(barColor.copy(alpha = 0.85f))
                            )
                        }
                    }
                }
            }
        }
    }
}
