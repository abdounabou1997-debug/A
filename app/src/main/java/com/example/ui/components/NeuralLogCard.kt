package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ai.SynapticEventType
import com.example.ai.SynapticFiringEvent
import com.example.ui.theme.AmberSecondary
import com.example.ui.theme.CarbonSurface
import com.example.ui.theme.CoralPrimary
import com.example.ui.theme.CrimsonAlert
import com.example.ui.theme.CyanTertiary
import com.example.ui.theme.EmeraldHealthy
import com.example.ui.theme.GraphiteBorder
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.PeachGlow
import com.example.ui.theme.SlateSurface
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val LOG_FILTER_OPTIONS = listOf(
    "ALL" to "All",
    "FORWARD" to "Forward",
    "PLASTICITY" to "LTP/LTD",
    "HEBBIAN" to "Hebbian",
    "REPLAY" to "Replay",
    "PRUNE" to "Prune"
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NeuralLogCard(
    events: List<SynapticFiringEvent>,
    isPaused: Boolean,
    onTogglePaused: () -> Unit,
    onClear: () -> Unit,
    onFireProbe: () -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedFilter by remember { mutableStateOf("ALL") }

    val filteredEvents = remember(events, selectedFilter) {
        if (selectedFilter == "ALL") {
            events
        } else {
            events.filter { it.type.filterGroup == selectedFilter }
        }
    }

    val pulseTransition = rememberInfiniteTransition(label = "neural_log_live_dot")
    val liveAlpha by pulseTransition.animateFloat(
        initialValue = 0.35f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 900),
            repeatMode = RepeatMode.Reverse
        ),
        label = "live_dot_alpha"
    )
    val dotColor by animateColorAsState(
        targetValue = if (isPaused) AmberSecondary else EmeraldHealthy,
        animationSpec = tween(220),
        label = "live_dot_color"
    )

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = CarbonSurface,
        border = BorderStroke(1.dp, CyanTertiary.copy(alpha = 0.48f)),
        tonalElevation = 2.dp,
        modifier = modifier.testTag("neural_log_card")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Header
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
                            .size(9.dp)
                            .alpha(if (isPaused) 1f else liveAlpha)
                            .clip(CircleShape)
                            .background(dotColor)
                    )
                    Icon(
                        imageVector = Icons.Rounded.Terminal,
                        contentDescription = stringResource(R.string.admin_neural_log_title),
                        tint = CyanTertiary,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = stringResource(R.string.admin_neural_log_title),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                StatusPill(
                    label = if (isPaused) "PAUSED • ${events.size}" else "LIVE • ${events.size}",
                    color = dotColor,
                    modifier = Modifier.testTag("neural_log_status_pill")
                )
            }

            // Event-type filters
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("neural_log_filter_row")
            ) {
                items(LOG_FILTER_OPTIONS, key = { it.first }) { (groupId, label) ->
                    WarmActionChip(
                        label = label,
                        selected = selectedFilter == groupId,
                        accentColor = CyanTertiary,
                        onClick = { selectedFilter = groupId },
                        modifier = Modifier.testTag("neural_log_filter_$groupId")
                    )
                }
            }

            // Controls row
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                WarmActionChip(
                    label = if (isPaused) {
                        stringResource(R.string.admin_neural_log_resume)
                    } else {
                        stringResource(R.string.admin_neural_log_pause)
                    },
                    selected = isPaused,
                    accentColor = AmberSecondary,
                    onClick = onTogglePaused,
                    leadingIcon = {
                        Icon(
                            imageVector = if (isPaused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                            contentDescription = null,
                            tint = AmberSecondary,
                            modifier = Modifier.size(16.dp)
                        )
                    },
                    modifier = Modifier.testTag("neural_log_pause_button")
                )
                WarmActionChip(
                    label = stringResource(R.string.admin_neural_log_probe),
                    accentColor = CoralPrimary,
                    onClick = onFireProbe,
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.Bolt,
                            contentDescription = null,
                            tint = CoralPrimary,
                            modifier = Modifier.size(16.dp)
                        )
                    },
                    modifier = Modifier.testTag("neural_log_probe_button")
                )
                WarmActionChip(
                    label = stringResource(R.string.admin_neural_log_clear),
                    accentColor = CrimsonAlert,
                    onClick = onClear,
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = null,
                            tint = CrimsonAlert,
                            modifier = Modifier.size(16.dp)
                        )
                    },
                    modifier = Modifier.testTag("neural_log_clear_button")
                )
            }

            // Real-time stream viewport
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = ObsidianBg,
                border = BorderStroke(1.dp, GraphiteBorder),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(260.dp)
            ) {
                if (filteredEvents.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(16.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (events.isEmpty()) {
                                "Waiting for Sarah-Neural v1 synaptic firing events. Tap \"Fire Probe\" or chat with Sarah to observe live routing & Hebbian pulses."
                            } else {
                                "No synaptic events match filter \"$selectedFilter\"."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    LazyColumn(
                        contentPadding = PaddingValues(10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("neural_log_list")
                    ) {
                        items(filteredEvents, key = { it.id }) { event ->
                            SynapticEventRow(event = event)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SynapticEventRow(event: SynapticFiringEvent) {
    val typeColor = colorForSynapticEvent(event.type)
    val timeLabel = remember(event.timestampMs) {
        SimpleDateFormat("HH:mm:ss.SSS", Locale.US).format(Date(event.timestampMs))
    }

    Surface(
        shape = RoundedCornerShape(10.dp),
        color = SlateSurface.copy(alpha = 0.72f),
        border = BorderStroke(1.dp, typeColor.copy(alpha = 0.25f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("neural_log_entry_${event.sequenceNumber}")
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    StatusPill(label = event.type.badge, color = typeColor)
                    Text(
                        text = "#${event.sequenceNumber} • ${event.expertLabel}",
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontFamily = JetBrainsMonoFontFamily,
                            fontWeight = FontWeight.SemiBold
                        ),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Text(
                    text = timeLabel,
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Text(
                text = "Concept: ${event.conceptLabel}",
                style = MaterialTheme.typography.bodySmall,
                color = PeachGlow,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            HorizontalDivider(thickness = 0.5.dp, color = GraphiteBorder.copy(alpha = 0.6f))

            Text(
                text = "Firings ${event.activeNeurons}/${event.totalNeurons} • Conf ${(event.confidence * 100).toInt()}% • Energy ${"%.2f".format(Locale.US, event.synapticEnergy)} • ${event.latencyMs}ms",
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                color = CyanTertiary
            )

            if (event.detail.isNotBlank()) {
                Text(
                    text = event.detail,
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

private fun colorForSynapticEvent(type: SynapticEventType): Color = when (type) {
    SynapticEventType.FORWARD_PASS -> CyanTertiary
    SynapticEventType.LTP_REINFORCE -> EmeraldHealthy
    SynapticEventType.LTD_DEPRESSION -> CrimsonAlert
    SynapticEventType.HEBBIAN_OJA -> AmberSecondary
    SynapticEventType.REPLAY_EPOCH -> CoralPrimary
    SynapticEventType.PRUNING -> PeachGlow
    SynapticEventType.SYSTEM -> EmeraldHealthy
}
