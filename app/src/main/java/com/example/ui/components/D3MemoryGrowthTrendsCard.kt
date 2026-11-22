package com.example.ui.components

import android.annotation.SuppressLint
import android.graphics.Color as AndroidColor
import android.os.Handler
import android.os.Looper
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoGraph
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.ai.KnowledgeTriple
import com.example.ai.LexiconLearningSnapshot
import com.example.ai.MemoryGrowthTrendAnalyzer
import com.example.data.local.HebbianMemoryNodeEntity
import com.example.data.local.MemoryChunkEntity
import com.example.ui.theme.AmberSecondary
import com.example.ui.theme.CarbonSurface
import com.example.ui.theme.CoralPrimary
import com.example.ui.theme.CyanTertiary
import com.example.ui.theme.EmeraldHealthy
import com.example.ui.theme.GraphiteBorder
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.SlateSurface
import org.json.JSONObject
import java.util.Locale

data class D3GrowthPointSelection(
    val stepLabel: String,
    val cumulativeUniqueWords: Int,
    val newWordsDelta: Int,
    val cumulativeMemories: Int,
    val cumulativeTriples: Int
)

private class SarahGrowthJsBridge(
    private val onPointTapped: (D3GrowthPointSelection) -> Unit
) {
    private val mainHandler = Handler(Looper.getMainLooper())

    @JavascriptInterface
    fun onPointSelected(payloadJson: String) {
        val parsed = runCatching {
            val obj = JSONObject(payloadJson)
            D3GrowthPointSelection(
                stepLabel = obj.optString("stepLabel", "Epoch"),
                cumulativeUniqueWords = obj.optInt("cumulativeUniqueWords", 0),
                newWordsDelta = obj.optInt("newWordsDelta", 0),
                cumulativeMemories = obj.optInt("cumulativeMemories", 0),
                cumulativeTriples = obj.optInt("cumulativeTriples", 0)
            )
        }.getOrNull() ?: return
        mainHandler.post { onPointTapped(parsed) }
    }
}

/**
 * D3.js-powered Long-Term Memory Growth & Word Acquisition Trends module.
 */
@OptIn(ExperimentalLayoutApi::class)
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun D3MemoryGrowthTrendsCard(
    memories: List<MemoryChunkEntity>,
    triples: List<KnowledgeTriple>,
    hebbianNodes: List<HebbianMemoryNodeEntity>,
    lexiconSnapshot: LexiconLearningSnapshot = LexiconLearningSnapshot(),
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var focusSeries by remember { mutableStateOf("ALL") }
    var selectedPoint by remember { mutableStateOf<D3GrowthPointSelection?>(null) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var isLoaded by remember { mutableStateOf(false) }

    val snapshot = remember(memories, triples, hebbianNodes, lexiconSnapshot) {
        MemoryGrowthTrendAnalyzer.analyze(
            memories = memories,
            triples = triples,
            hebbianNodes = hebbianNodes,
            lexiconSnapshot = lexiconSnapshot
        )
    }
    val jsonPayload = remember(snapshot, focusSeries) {
        snapshot.toD3JsonPayload(focusSeries = focusSeries)
    }
    val latestPayload by rememberUpdatedState(jsonPayload)

    val growthHtml = remember(context) {
        runCatching {
            context.assets.open("sarah_d3_growth_trends.html").bufferedReader().use { it.readText() }
        }.getOrDefault("")
    }

    LaunchedEffect(jsonPayload, isLoaded) {
        if (isLoaded) {
            webViewRef?.evaluateJavascript(
                "window.renderSarahGrowthTrends(${JSONObject.quote(jsonPayload)});",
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

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = CarbonSurface,
        border = BorderStroke(1.dp, CoralPrimary.copy(alpha = 0.45f)),
        modifier = modifier
            .fillMaxWidth()
            .testTag("d3_memory_growth_trends_card")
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
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AutoGraph,
                        contentDescription = "D3.js Memory Growth & Word Acquisition",
                        tint = CoralPrimary,
                        modifier = Modifier.size(20.dp)
                    )
                    Column {
                        Text(
                            text = "Memory Growth & Word Acquisition",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "D3.js longitudinal trends from KnowledgeGraph",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                StatusPill(label = "D3.js v7", color = CyanTertiary)
            }

            // KPI Summary Strip
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                StatusPill("${snapshot.totalUniqueWords} Unique Words", CoralPrimary)
                StatusPill("${snapshot.totalMemories} Memories", CyanTertiary)
                StatusPill("${snapshot.totalTriples} KG Triples", AmberSecondary)
                StatusPill(
                    String.format(Locale.US, "+%.1f w/epoch", snapshot.recentVelocityWordsPerStep),
                    EmeraldHealthy
                )
            }

            // Metric Focus Filter Chips
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                listOf(
                    "ALL" to "All Trends",
                    "WORDS" to "Words",
                    "MEMORIES" to "Memories",
                    "TRIPLES" to "KG Triples"
                ).forEach { (key, label) ->
                    val active = focusSeries == key
                    Surface(
                        onClick = { focusSeries = key },
                        shape = RoundedCornerShape(10.dp),
                        color = if (active) CoralPrimary.copy(alpha = 0.22f) else SlateSurface,
                        border = BorderStroke(1.dp, if (active) CoralPrimary else GraphiteBorder),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("d3_growth_filter_$key")
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelMedium,
                            color = if (active) CoralPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                        )
                    }
                }
            }

            // Embedded D3.js Visualization WebView
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = ObsidianBg,
                border = BorderStroke(1.dp, GraphiteBorder),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(585.dp)
                    .testTag("d3_growth_webview")
            ) {
                AndroidView(
                    factory = { ctx ->
                        WebView(ctx).apply {
                            setBackgroundColor(AndroidColor.parseColor("#120F0E"))
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            addJavascriptInterface(
                                SarahGrowthJsBridge { pt -> selectedPoint = pt },
                                "SarahGrowthBridge"
                            )
                            webViewClient = object : WebViewClient() {
                                override fun shouldOverrideUrlLoading(
                                    view: WebView?,
                                    request: WebResourceRequest?
                                ): Boolean = true

                                override fun onPageFinished(view: WebView?, url: String?) {
                                    isLoaded = true
                                    view?.evaluateJavascript(
                                        "window.renderSarahGrowthTrends(${JSONObject.quote(latestPayload)});",
                                        null
                                    )
                                }
                            }
                            webViewRef = this
                            loadDataWithBaseURL(
                                "https://cdn.jsdelivr.net/",
                                growthHtml,
                                "text/html",
                                "UTF-8",
                                null
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            }

            selectedPoint?.let { pt ->
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = SlateSurface,
                    border = BorderStroke(1.dp, CyanTertiary.copy(alpha = 0.45f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("d3_growth_selected_point")
                ) {
                    Text(
                        text = "${pt.stepLabel}: ${pt.cumulativeUniqueWords} words (+${pt.newWordsDelta} new) • ${pt.cumulativeMemories} memories • ${pt.cumulativeTriples} triples",
                        style = MaterialTheme.typography.labelMedium.copy(fontFamily = FontFamily.Monospace),
                        color = CyanTertiary,
                        modifier = Modifier.padding(10.dp)
                    )
                }
            }

            if (snapshot.topAcquiredWords.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Top Acquired Vocabulary",
                        style = MaterialTheme.typography.labelMedium,
                        color = AmberSecondary
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        snapshot.topAcquiredWords.take(8).forEach { word ->
                            StatusPill(label = word, color = EmeraldHealthy)
                        }
                    }
                }
            }
        }
    }
}
