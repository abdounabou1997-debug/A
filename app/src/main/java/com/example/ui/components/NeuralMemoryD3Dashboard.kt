package com.example.ui.components

import android.annotation.SuppressLint
import android.graphics.Color as AndroidColor
import android.os.Handler
import android.os.Looper
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.TextView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.R
import com.example.ai.KnowledgeTriple
import com.example.ai.LexiconLearningSnapshot
import com.example.ai.MemoryLayerSummary
import com.example.ai.MemoryLayerType
import com.example.ai.NeuralMemoryGraphBuilder
import com.example.data.local.HebbianMemoryNodeEntity
import com.example.data.local.MemoryChunkEntity
import com.example.data.local.NeuralActivationStateEntity
import com.example.data.local.NeuralWeightMatrixEntity
import com.example.ui.theme.AmberSecondary
import com.example.ui.theme.CarbonSurface
import com.example.ui.theme.CoralPrimary
import com.example.ui.theme.CyanTertiary
import com.example.ui.theme.EmeraldHealthy
import com.example.ui.theme.GraphiteBorder
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.PeachGlow
import com.example.ui.theme.SlateSurface
import org.json.JSONObject
import java.util.Locale

data class D3SelectedNodeDetails(
    val id: String,
    val label: String,
    val layerLabel: String,
    val strength: Float,
    val energy: Float,
    val detail: String
)

private class SarahD3JsBridge(
    private val onNodeTapped: (D3SelectedNodeDetails) -> Unit
) {
    private val mainHandler = Handler(Looper.getMainLooper())

    @JavascriptInterface
    fun onNodeSelected(payloadJson: String) {
        val parsed = runCatching {
            val obj = JSONObject(payloadJson)
            D3SelectedNodeDetails(
                id = obj.optString("id"),
                label = obj.optString("label", "Association"),
                layerLabel = obj.optString("layerLabel", "Memory Layer"),
                strength = obj.optDouble("strength", 0.0).toFloat(),
                energy = obj.optDouble("energy", 0.0).toFloat(),
                detail = obj.optString("detail", "")
            )
        }.getOrNull() ?: return
        mainHandler.post { onNodeTapped(parsed) }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun NeuralMemoryD3Dashboard(
    memories: List<MemoryChunkEntity>,
    triples: List<KnowledgeTriple>,
    hebbianNodes: List<HebbianMemoryNodeEntity>,
    weightMatrices: List<NeuralWeightMatrixEntity>,
    activationState: NeuralActivationStateEntity?,
    ngramTransitions: Map<String, Map<String, Int>> = emptyMap(),
    lexiconSnapshot: LexiconLearningSnapshot = LexiconLearningSnapshot(),
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var selectedLayerId by remember { mutableStateOf("ALL") }
    var minStrength by remember { mutableFloatStateOf(0f) }
    var selectedNode by remember { mutableStateOf<D3SelectedNodeDetails?>(null) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var isPageLoaded by remember { mutableStateOf(false) }

    val model = remember(
        memories,
        triples,
        hebbianNodes,
        weightMatrices,
        activationState,
        ngramTransitions
    ) {
        NeuralMemoryGraphBuilder.build(
            memories = memories,
            triples = triples,
            hebbianNodes = hebbianNodes,
            weightMatrices = weightMatrices,
            activationState = activationState,
            ngramTransitions = ngramTransitions
        )
    }

    val jsonPayload = remember(model, selectedLayerId, minStrength) {
        model.toD3JsonPayload(
            selectedLayerId = selectedLayerId,
            minStrength = minStrength
        )
    }
    val latestJsonPayload by rememberUpdatedState(jsonPayload)

    val dashboardHtml = remember(context) {
        runCatching {
            context.assets.open("sarah_d3_dashboard.html").bufferedReader().use { it.readText() }
        }.getOrDefault("")
    }

    LaunchedEffect(jsonPayload, isPageLoaded) {
        if (isPageLoaded) {
            webViewRef?.evaluateJavascript(
                "window.renderSarahD3Dashboard(${JSONObject.quote(jsonPayload)});",
                null
            )
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            webViewRef?.destroy()
            webViewRef = null
        }
    }

    LazyColumn(
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = modifier
            .fillMaxSize()
            .testTag("d3_memory_dashboard")
    ) {
        // 1. Header KPI Card
        item {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = CarbonSurface,
                border = BorderStroke(1.dp, CoralPrimary.copy(alpha = 0.45f)),
                tonalElevation = 2.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("d3_summary_card")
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
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Hub,
                                contentDescription = stringResource(R.string.d3_dashboard_title),
                                tint = CoralPrimary
                            )
                            Text(
                                text = stringResource(R.string.d3_dashboard_title),
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        StatusPill(
                            label = "${model.totalAssociations} assoc",
                            color = EmeraldHealthy
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        D3MetricTile(
                            label = "Mean Strength",
                            value = "${(model.meanStrength * 100).toInt()}%",
                            accent = AmberSecondary,
                            modifier = Modifier.weight(1f)
                        )
                        D3MetricTile(
                            label = "Strongest Layer",
                            value = model.strongestLayer?.label ?: "Balanced",
                            accent = CyanTertiary,
                            modifier = Modifier.weight(1.3f)
                        )
                        D3MetricTile(
                            label = "Active Router",
                            value = "${model.activeExpertLabel.substringBefore(" ")} ${(model.activeConfidence * 100).toInt()}%",
                            accent = CoralPrimary,
                            modifier = Modifier.weight(1.2f)
                        )
                    }
                }
            }
        }

        // 1b. D3.js Long-Term Memory Growth & Word Acquisition Trends
        item {
            D3MemoryGrowthTrendsCard(
                memories = memories,
                triples = triples,
                hebbianNodes = hebbianNodes,
                lexiconSnapshot = lexiconSnapshot
            )
        }

        // 2. Interactive Filter Chips & Strength Slider
        item {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = CarbonSurface,
                border = BorderStroke(1.dp, GraphiteBorder),
                modifier = Modifier.fillMaxWidth()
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
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Tune,
                                contentDescription = null,
                                tint = AmberSecondary,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "Layer Filter & Strength Threshold",
                                style = MaterialTheme.typography.titleSmall,
                                color = AmberSecondary
                            )
                        }
                        WarmActionChip(
                            label = stringResource(R.string.d3_reset_zoom_cta),
                            onClick = {
                                webViewRef?.evaluateJavascript("window.resetD3Zoom();", null)
                            },
                            accentColor = CyanTertiary,
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Rounded.Refresh,
                                    contentDescription = stringResource(R.string.d3_reset_zoom_cta),
                                    tint = CyanTertiary,
                                    modifier = Modifier.size(16.dp)
                                )
                            },
                            modifier = Modifier.testTag("d3_reset_zoom_button")
                        )
                    }

                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("d3_filter_row")
                    ) {
                        item {
                            WarmActionChip(
                                label = "All (${model.totalAssociations})",
                                selected = selectedLayerId == "ALL",
                                accentColor = CoralPrimary,
                                onClick = { selectedLayerId = "ALL" },
                                modifier = Modifier.testTag("d3_filter_ALL")
                            )
                        }
                        items(model.layers, key = { it.layer.id }) { summary ->
                            val layerColor = colorForLayer(summary.layer)
                            WarmActionChip(
                                label = "${summary.layer.label} (${summary.associationCount})",
                                selected = selectedLayerId == summary.layer.id,
                                accentColor = layerColor,
                                onClick = {
                                    selectedLayerId = if (selectedLayerId == summary.layer.id) {
                                        "ALL"
                                    } else {
                                        summary.layer.id
                                    }
                                },
                                modifier = Modifier.testTag("d3_filter_${summary.layer.id}")
                            )
                        }
                    }

                    Column {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Minimum Synaptic Strength",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = "${(minStrength * 100).toInt()}%",
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontWeight = FontWeight.SemiBold
                                ),
                                color = CoralPrimary
                            )
                        }
                        Slider(
                            value = minStrength,
                            onValueChange = { minStrength = it },
                            valueRange = 0f..0.85f,
                            colors = SliderDefaults.colors(
                                thumbColor = CoralPrimary,
                                activeTrackColor = CoralPrimary,
                                inactiveTrackColor = SlateSurface
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("d3_strength_slider")
                        )
                    }
                }
            }
        }

        // 3. Interactive D3.js v7 Canvas (Force Graph + Strength Histogram + Layer Donut)
        item {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = ObsidianBg,
                border = BorderStroke(1.dp, GraphiteBorder),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(540.dp)
                    .testTag("d3_webview_container")
            ) {
                if (dashboardHtml.isBlank()) {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "D3 visualization template unavailable.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    AndroidView(
                        factory = { ctx ->
                            runCatching {
                                WebView(ctx).apply {
                                    setBackgroundColor(AndroidColor.parseColor("#120F0E"))
                                    settings.javaScriptEnabled = true
                                    settings.allowFileAccess = false
                                    settings.allowContentAccess = false
                                    settings.domStorageEnabled = true
                                    addJavascriptInterface(
                                        SarahD3JsBridge { nodeDetails ->
                                            selectedNode = nodeDetails
                                        },
                                        "SarahD3Bridge"
                                    )
                                    webViewClient = object : WebViewClient() {
                                        override fun shouldOverrideUrlLoading(
                                            view: WebView?,
                                            request: WebResourceRequest?
                                        ): Boolean {
                                            val scheme = request?.url?.scheme?.lowercase(Locale.US)
                                            return scheme != "https" && scheme != "http"
                                        }

                                        override fun onPageFinished(view: WebView?, url: String?) {
                                            isPageLoaded = true
                                            view?.evaluateJavascript(
                                                "window.renderSarahD3Dashboard(${JSONObject.quote(latestJsonPayload)});",
                                                null
                                            )
                                        }
                                    }
                                    loadDataWithBaseURL(
                                        "https://sarah-neural.local/",
                                        dashboardHtml,
                                        "text/html",
                                        "UTF-8",
                                        null
                                    )
                                    webViewRef = this
                                }
                            }.getOrElse {
                                TextView(ctx).apply {
                                    setTextColor(AndroidColor.parseColor("#FAF5F0"))
                                    setPadding(32, 32, 32, 32)
                                    text = "WebView unavailable on this runtime; native D3 summary below remains active."
                                }
                            }
                        },
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        }

        // 4. Selected Node / Slice Inspector
        item {
            AnimatedVisibility(
                visible = true,
                enter = fadeIn(),
                exit = fadeOut()
            ) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = CarbonSurface,
                    border = BorderStroke(
                        1.dp,
                        if (selectedNode != null) CoralPrimary.copy(alpha = 0.55f) else GraphiteBorder
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("d3_selected_node_card")
                ) {
                    val activeNode = selectedNode
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (activeNode == null) {
                            Text(
                                text = "Interactive Node Inspector",
                                style = MaterialTheme.typography.titleSmall,
                                color = AmberSecondary
                            )
                            Text(
                                text = stringResource(R.string.d3_inspector_hint),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = activeNode.label,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = CoralPrimary,
                                    modifier = Modifier.weight(1f)
                                )
                                StatusPill(
                                    label = "${activeNode.layerLabel} • ${(activeNode.strength * 100).toInt()}%",
                                    color = EmeraldHealthy
                                )
                            }
                            Text(
                                text = activeNode.detail.ifBlank { "Synaptic strength ${(activeNode.strength * 100).toInt()}%" },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }
        }

        // 5. Layer Distribution & Strength Breakdown
        item {
            Text(
                text = "Memory Layer Strength Distribution",
                style = MaterialTheme.typography.titleMedium,
                color = AmberSecondary,
                modifier = Modifier.padding(top = 4.dp)
            )
        }

        items(model.layers, key = { it.layer.id }) { summary ->
            LayerSummaryRowCard(
                summary = summary,
                isSelected = selectedLayerId == summary.layer.id,
                onClick = {
                    selectedLayerId = if (selectedLayerId == summary.layer.id) "ALL" else summary.layer.id
                    selectedNode = D3SelectedNodeDetails(
                        id = "hub_${summary.layer.id}",
                        label = summary.layer.label,
                        layerLabel = summary.layer.label,
                        strength = summary.avgStrength,
                        energy = summary.energyScore,
                        detail = "${summary.associationCount} associations • Avg ${(summary.avgStrength * 100).toInt()}% • Max ${(summary.maxStrength * 100).toInt()}% • Energy ${"%.2f".format(Locale.US, summary.energyScore)}"
                    )
                }
            )
        }
    }
}

@Composable
private fun D3MetricTile(
    label: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = SlateSurface,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.28f)),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = value,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = accent,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun LayerSummaryRowCard(
    summary: MemoryLayerSummary,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    val accent = colorForLayer(summary.layer)
    WarmInteractiveCard(
        onClick = onClick,
        containerColor = CarbonSurface,
        borderColor = if (isSelected) accent else GraphiteBorder,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("d3_layer_card_${summary.layer.id}")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .clip(CircleShape)
                            .background(accent)
                    )
                    Text(
                        text = summary.layer.label,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                StatusPill(
                    label = "${summary.associationCount} (${"%.1f".format(Locale.US, summary.sharePercent)}%)",
                    color = accent
                )
            }

            LinearProgressIndicator(
                progress = { summary.avgStrength.coerceIn(0f, 1f) },
                color = accent,
                trackColor = SlateSurface,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(999.dp))
            )

            Text(
                text = "Avg ${(summary.avgStrength * 100).toInt()}% • Peak ${(summary.maxStrength * 100).toInt()}% • Energy ${"%.2f".format(Locale.US, summary.energyScore)}",
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

private fun colorForLayer(layer: MemoryLayerType): Color = when (layer) {
    MemoryLayerType.KNOWLEDGE_GRAPH -> CoralPrimary
    MemoryLayerType.HEBBIAN -> EmeraldHealthy
    MemoryLayerType.EPISODIC -> AmberSecondary
    MemoryLayerType.MATRICES -> CyanTertiary
    MemoryLayerType.MARKOV -> PeachGlow
}
