package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.sync.SyncProgressState
import com.example.data.sync.SyncStage
import com.example.ui.theme.AmberSecondary
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.CoralPrimary
import com.example.ui.theme.CrimsonAlert
import com.example.ui.theme.CyanTertiary
import com.example.ui.theme.EmeraldHealthy
import com.example.ui.theme.GraphiteBorder
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.SlateSurface
import kotlin.math.roundToInt

private val PIPELINE_STAGES = listOf(
    SyncStage.MEMORIES to "Mem",
    SyncStage.HEBBIAN to "Hebb",
    SyncStage.ASSOCIATIONS to "KG",
    SyncStage.ACTIVATION to "Act",
    SyncStage.OPS_SKILLS to "Ops",
    SyncStage.WEIGHT_MATRICES to "Wts"
)

/**
 * Visual real-time synchronization status indicator bridging the local Room SQLite database
 * and the remote Cloud Firestore instance across all 6 bidirectional sync stages.
 */
@Composable
fun RoomFirestoreSyncIndicator(
    syncProgress: SyncProgressState,
    isSyncing: Boolean,
    isOnline: Boolean,
    pendingSyncCount: Int,
    modifier: Modifier = Modifier
) {
    val activeSync = isSyncing || (
        syncProgress.stage != SyncStage.IDLE &&
            syncProgress.stage != SyncStage.COMPLETED &&
            syncProgress.stage != SyncStage.ERROR
        )

    val effectiveProgress = when {
        activeSync -> syncProgress.progress.coerceIn(0f, 1f)
        syncProgress.stage == SyncStage.COMPLETED -> 1f
        syncProgress.stage == SyncStage.ERROR -> syncProgress.progress.coerceIn(0f, 1f)
        pendingSyncCount == 0 && syncProgress.lastCompletedAtMs > 0L -> 1f
        else -> syncProgress.progress.coerceIn(0f, 1f)
    }

    val animatedProgress by animateFloatAsState(
        targetValue = effectiveProgress,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "room_firestore_sync_progress"
    )

    val accentColor by animateColorAsState(
        targetValue = when {
            !isOnline -> CrimsonAlert
            syncProgress.stage == SyncStage.ERROR || syncProgress.errorCount > 0 -> AmberWarning
            activeSync -> AmberSecondary
            syncProgress.stage == SyncStage.COMPLETED -> EmeraldHealthy
            pendingSyncCount > 0 -> CoralPrimary
            else -> CyanTertiary
        },
        animationSpec = tween(durationMillis = 300),
        label = "room_firestore_sync_accent"
    )

    val infiniteTransition = rememberInfiniteTransition(label = "sync_bridge_pulse")
    val packetTravel by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "sync_packet_travel"
    )
    val activeDotAlpha by infiniteTransition.animateFloat(
        initialValue = 0.45f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 650, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "sync_stage_pulse"
    )

    val cloudIcon = when {
        !isOnline -> Icons.Rounded.CloudOff
        activeSync -> Icons.Rounded.CloudSync
        else -> Icons.Rounded.CloudDone
    }

    val percentText = "${(effectiveProgress * 100f).roundToInt()}%"
    val centerBadgeLabel = when {
        !isOnline -> "OFFLINE"
        activeSync -> percentText
        syncProgress.stage == SyncStage.ERROR -> "WARN $percentText"
        syncProgress.stage == SyncStage.COMPLETED -> "IN SYNC"
        pendingSyncCount > 0 -> "$pendingSyncCount PENDING"
        else -> "READY"
    }

    val stageLine = when {
        !isOnline -> "Offline • Changes buffered in Room SQLite"
        activeSync && syncProgress.stage.stepIndex > 0 ->
            "Stage ${syncProgress.stage.stepIndex}/${syncProgress.totalSteps} • ${syncProgress.stage.label}"
        else -> syncProgress.statusDetail
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = SlateSurface,
        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.45f)),
        modifier = modifier
            .fillMaxWidth()
            .testTag("sync_visual_indicator")
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // 1. Visual Endpoint Bridge: Room SQLite <===[ % ]===> Cloud Firestore
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                SyncEndpointNode(
                    icon = Icons.Rounded.Storage,
                    label = stringResource(R.string.admin_sync_room_label),
                    tint = CyanTertiary,
                    contentDescription = "Local Room SQLite database"
                )

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = accentColor.copy(alpha = 0.16f),
                        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.55f))
                    ) {
                        Text(
                            text = centerBadgeLabel,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = JetBrainsMonoFontFamily,
                                fontWeight = FontWeight.Bold
                            ),
                            color = accentColor,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                        )
                    }

                    Canvas(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(10.dp)
                    ) {
                        val cy = size.height / 2f
                        val startX = 4.dp.toPx()
                        val endX = (size.width - 4.dp.toPx()).coerceAtLeast(startX)

                        // Track line
                        drawLine(
                            color = GraphiteBorder,
                            start = Offset(startX, cy),
                            end = Offset(endX, cy),
                            strokeWidth = 2.dp.toPx(),
                            cap = StrokeCap.Round
                        )

                        // Filled progress line
                        val fillX = startX + (endX - startX) * animatedProgress
                        if (fillX > startX) {
                            drawLine(
                                color = accentColor.copy(alpha = 0.85f),
                                start = Offset(startX, cy),
                                end = Offset(fillX, cy),
                                strokeWidth = 2.5.dp.toPx(),
                                cap = StrokeCap.Round
                            )
                        }

                        // Live bidirectional packets while syncing
                        if (activeSync && isOnline) {
                            val forwardX = startX + (endX - startX) * packetTravel
                            val reverseX = endX - (endX - startX) * ((packetTravel + 0.5f) % 1f)
                            drawCircle(
                                color = accentColor,
                                radius = 3.5.dp.toPx(),
                                center = Offset(forwardX, cy)
                            )
                            drawCircle(
                                color = CyanTertiary,
                                radius = 2.8.dp.toPx(),
                                center = Offset(reverseX, cy)
                            )
                        }
                    }
                }

                SyncEndpointNode(
                    icon = cloudIcon,
                    label = stringResource(R.string.admin_sync_firestore_label),
                    tint = if (isOnline) accentColor else CrimsonAlert,
                    contentDescription = "Cloud Firestore instance"
                )
            }

            // 2. Smooth Linear Progress Bar
            LinearProgressIndicator(
                progress = { animatedProgress },
                color = accentColor,
                trackColor = ObsidianBg,
                strokeCap = StrokeCap.Round,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .testTag("sync_progress_bar")
            )

            // 3. 6-Stage Bidirectional Pipeline Segments
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                PIPELINE_STAGES.forEach { (stage, shortName) ->
                    val isDone = syncProgress.stage == SyncStage.COMPLETED ||
                        syncProgress.completedSteps >= stage.stepIndex
                    val isCurrent = activeSync && syncProgress.stage == stage
                    val segmentColor = when {
                        isCurrent -> accentColor.copy(alpha = activeDotAlpha)
                        isDone -> EmeraldHealthy
                        else -> GraphiteBorder.copy(alpha = 0.65f)
                    }
                    Column(
                        modifier = Modifier.weight(1f),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(4.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(segmentColor)
                        )
                        Text(
                            text = shortName,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = JetBrainsMonoFontFamily,
                                fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal
                            ),
                            color = when {
                                isCurrent -> accentColor
                                isDone -> MaterialTheme.colorScheme.onSurface
                                else -> MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Clip
                        )
                    }
                }
            }

            // 4. Live Stage Detail & Queue Telemetry
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stageLine,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontFamily = JetBrainsMonoFontFamily
                    ),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "${syncProgress.itemsTransferred} synced • $pendingSyncCount queued",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontFamily = JetBrainsMonoFontFamily
                    ),
                    color = accentColor
                )
            }
        }
    }
}

@Composable
private fun SyncEndpointNode(
    icon: ImageVector,
    label: String,
    tint: Color,
    contentDescription: String
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(34.dp)
                .clip(CircleShape)
                .background(tint.copy(alpha = 0.16f))
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = tint,
                modifier = Modifier.size(18.dp)
            )
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1
        )
    }
}
