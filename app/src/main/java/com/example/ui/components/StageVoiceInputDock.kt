package com.example.ui.components

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.ai.VoiceInteractionPipeline
import com.example.ai.VoiceInteractionState
import com.example.ai.VoicePhase
import com.example.ai.v2.FutureSocietyDomain
import com.example.ai.v2.SceneType
import com.example.ai.v2.UiEvent
import com.example.ui.theme.AmberSecondary
import com.example.ui.theme.CoralPrimary
import com.example.ui.theme.CyanTertiary
import com.example.ui.theme.EmeraldHealthy
import com.example.ui.theme.SarahAtmosphere
import java.util.Locale

enum class StageVoiceRouteKind {
    NATURAL_CHAT,
    TERMINAL_COMMAND,
    WEB_SEARCH,
    GITHUB_QUERY,
    MEMORY_FILTER,
    DRAFT_DICTATION,
    SOCIETY_BRIEF
}

enum class StageVoiceTargetMode(val label: String) {
    NATURAL_ASSISTANT("Voice → Sarah"),
    ACTIVE_SCENE_FIELD("Voice → Scene Field")
}

data class StageVoiceDispatchResult(
    val routeKind: StageVoiceRouteKind,
    val cleanedTranscript: String,
    val uiEvent: UiEvent?
)

private val STAGE_WAKE_REGEX = Regex("^(hey\\s+sarah|ok\\s+sarah|sarah)[,:\\s]+", RegexOption.IGNORE_CASE)
private val KNOWN_TERMINAL_PREFIXES = listOf(
    "status", "health check", "model inspect", "tensors", "uname", "skills list",
    "prune", "flush sync", "audit", "model train", "model hebbian", "help", "ls"
)

/**
 * Translates natural-language voice or typed input inside [SarahStageHost] into direct workspace
 * events or conversational prompts for Sarah based on the active [SceneType].
 */
fun resolveStageVoiceNaturalLanguage(
    activeScene: SceneType,
    rawTranscript: String,
    activeDraftId: String? = null,
    existingDraftBody: String = "",
    selectedSocietyDomain: FutureSocietyDomain = FutureSocietyDomain.TRUTH_SHIELD
): StageVoiceDispatchResult {
    val cleaned = rawTranscript.trim().replace(STAGE_WAKE_REGEX, "").trim()
    val lower = cleaned.lowercase(Locale.US)
    if (cleaned.isBlank()) {
        return StageVoiceDispatchResult(StageVoiceRouteKind.NATURAL_CHAT, "", null)
    }

    when (activeScene) {
        SceneType.TERMINAL -> {
            val strippedCmd = when {
                lower.startsWith("run command ") -> cleaned.drop(12).trim()
                lower.startsWith("execute ") -> cleaned.drop(8).trim()
                lower.startsWith("run ") -> cleaned.drop(4).trim()
                lower.startsWith("terminal ") -> cleaned.drop(9).trim()
                else -> cleaned
            }
            val cmdLower = strippedCmd.lowercase(Locale.US)
            val matchesAllowlist = KNOWN_TERMINAL_PREFIXES.any { prefix ->
                cmdLower == prefix || cmdLower.startsWith("$prefix ")
            }
            if (matchesAllowlist || lower.startsWith("run ") || lower.startsWith("execute ") || lower.startsWith("terminal ")) {
                return StageVoiceDispatchResult(
                    routeKind = StageVoiceRouteKind.TERMINAL_COMMAND,
                    cleanedTranscript = strippedCmd,
                    uiEvent = UiEvent.ExecuteTerminal(strippedCmd)
                )
            }
        }

        SceneType.WEB_RESEARCH -> {
            val query = when {
                lower.startsWith("search web for ") -> cleaned.drop(15).trim()
                lower.startsWith("search for ") -> cleaned.drop(11).trim()
                lower.startsWith("research ") -> cleaned.drop(9).trim()
                lower.startsWith("look up ") -> cleaned.drop(8).trim()
                lower.startsWith("search ") -> cleaned.drop(7).trim()
                lower.startsWith("http://") || lower.startsWith("https://") -> cleaned
                else -> ""
            }
            if (query.isNotBlank()) {
                return StageVoiceDispatchResult(
                    routeKind = StageVoiceRouteKind.WEB_SEARCH,
                    cleanedTranscript = query,
                    uiEvent = UiEvent.RunWebResearch(query)
                )
            }
        }

        SceneType.GITHUB, SceneType.CODE -> {
            if (lower.contains("load my repo") || lower.contains("my github repo") || lower == "my repos") {
                return StageVoiceDispatchResult(
                    routeKind = StageVoiceRouteKind.GITHUB_QUERY,
                    cleanedTranscript = cleaned,
                    uiEvent = UiEvent.LoadMyGithubRepos
                )
            }
            val openPrefix = listOf("open repo ", "inspect repo ", "load repo ").firstOrNull { lower.startsWith(it) }
            if (openPrefix != null) {
                val slug = cleaned.drop(openPrefix.length).trim()
                if (slug.contains("/") && !slug.contains(" ")) {
                    return StageVoiceDispatchResult(
                        routeKind = StageVoiceRouteKind.GITHUB_QUERY,
                        cleanedTranscript = slug,
                        uiEvent = UiEvent.OpenGithubRepoSlug(slug)
                    )
                }
            }
            val searchPrefix = listOf("search github ", "search repo ", "find repo ").firstOrNull { lower.startsWith(it) }
            if (searchPrefix != null) {
                val query = cleaned.drop(searchPrefix.length).trim()
                if (query.isNotBlank()) {
                    return StageVoiceDispatchResult(
                        routeKind = StageVoiceRouteKind.GITHUB_QUERY,
                        cleanedTranscript = query,
                        uiEvent = UiEvent.SearchGithub(query)
                    )
                }
            }
        }

        SceneType.COMPOSE -> {
            if (activeDraftId != null) {
                val appendPrefix = listOf("append ", "add ").firstOrNull { lower.startsWith(it) }
                if (appendPrefix != null) {
                    val addition = cleaned.drop(appendPrefix.length).trim()
                    val merged = if (existingDraftBody.isBlank()) addition else "$existingDraftBody $addition"
                    return StageVoiceDispatchResult(
                        routeKind = StageVoiceRouteKind.DRAFT_DICTATION,
                        cleanedTranscript = merged,
                        uiEvent = UiEvent.UpdateDraftBody(activeDraftId, merged)
                    )
                }
                val replacePrefix = listOf("draft ", "write ", "dictate ", "replace draft ").firstOrNull { lower.startsWith(it) }
                if (replacePrefix != null) {
                    val body = cleaned.drop(replacePrefix.length).trim()
                    if (body.isNotBlank()) {
                        return StageVoiceDispatchResult(
                            routeKind = StageVoiceRouteKind.DRAFT_DICTATION,
                            cleanedTranscript = body,
                            uiEvent = UiEvent.UpdateDraftBody(activeDraftId, body)
                        )
                    }
                }
            }
        }

        SceneType.TABLE_CHART -> {
            val briefPrefix = listOf("verify claim ", "fact check ", "check claim ", "eco check ", "analyze brief ").firstOrNull {
                lower.startsWith(it)
            }
            if (briefPrefix != null) {
                val briefText = cleaned.drop(briefPrefix.length).trim()
                if (briefText.isNotBlank()) {
                    return StageVoiceDispatchResult(
                        routeKind = StageVoiceRouteKind.SOCIETY_BRIEF,
                        cleanedTranscript = briefText,
                        uiEvent = UiEvent.RunFutureSocietyBrief(selectedSocietyDomain, briefText)
                    )
                }
            }
        }

        else -> Unit
    }

    return StageVoiceDispatchResult(
        routeKind = StageVoiceRouteKind.NATURAL_CHAT,
        cleanedTranscript = cleaned,
        uiEvent = UiEvent.AskSarah(cleaned)
    )
}

/**
 * Seamless voice-to-text & natural-language input bar embedded inside [SarahStageHost].
 * Handles runtime [Manifest.permission.RECORD_AUDIO] requests, live speech transcription,
 * RMS waveform visualization, and direct feeding into the Stage workspace or Sarah's brain.
 */
@Composable
fun StageVoiceInputDock(
    activeScene: SceneType,
    atmosphere: SarahAtmosphere,
    voiceState: VoiceInteractionState,
    voiceInteractionPipeline: VoiceInteractionPipeline?,
    activeDraftId: String? = null,
    activeDraftBody: String = "",
    onDictateToSceneField: (String) -> Unit = {},
    onRouteSceneEvent: (UiEvent) -> Unit = {},
    onSubmitNaturalLanguage: (String, Boolean) -> Unit = { prompt, _ -> onRouteSceneEvent(UiEvent.AskSarah(prompt)) },
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val view = LocalView.current

    var draftText by remember { mutableStateOf("") }
    var targetMode by remember { mutableStateOf(StageVoiceTargetMode.NATURAL_ASSISTANT) }
    var permissionDeniedNote by remember { mutableStateOf<String?>(null) }
    var lastDispatchBadge by remember { mutableStateOf<String?>(null) }

    val supportsSceneFieldDictation = activeScene in setOf(
        SceneType.TERMINAL,
        SceneType.MEMORY_MAP,
        SceneType.GITHUB,
        SceneType.CODE,
        SceneType.WEB_RESEARCH,
        SceneType.COMPOSE,
        SceneType.TABLE_CHART
    )

    LaunchedEffect(voiceInteractionPipeline) {
        voiceInteractionPipeline?.checkAvailability()
    }

    LaunchedEffect(activeScene) {
        if (!supportsSceneFieldDictation && targetMode == StageVoiceTargetMode.ACTIVE_SCENE_FIELD) {
            targetMode = StageVoiceTargetMode.NATURAL_ASSISTANT
        }
    }

    val isListening = voiceState.isListening ||
        voiceState.phase == VoicePhase.READY ||
        voiceState.phase == VoicePhase.LISTENING

    // Mirror partial SpeechRecognizer transcription live into the Stage workspace field
    LaunchedEffect(voiceState.partialTranscript, isListening) {
        if (isListening && voiceState.partialTranscript.isNotBlank()) {
            draftText = voiceState.partialTranscript
            if (targetMode == StageVoiceTargetMode.ACTIVE_SCENE_FIELD && supportsSceneFieldDictation) {
                onDictateToSceneField(voiceState.partialTranscript)
            }
        }
    }

    fun submitTranscript(raw: String, fromVoice: Boolean) {
        val trimmed = raw.trim()
        if (trimmed.isBlank()) return

        if (targetMode == StageVoiceTargetMode.ACTIVE_SCENE_FIELD && supportsSceneFieldDictation) {
            onDictateToSceneField(trimmed)
            lastDispatchBadge = "Fed to ${activeScene.label}"
            draftText = ""
            return
        }

        val routed = resolveStageVoiceNaturalLanguage(
            activeScene = activeScene,
            rawTranscript = trimmed,
            activeDraftId = activeDraftId,
            existingDraftBody = activeDraftBody
        )
        draftText = ""
        when (routed.routeKind) {
            StageVoiceRouteKind.NATURAL_CHAT -> {
                if (routed.cleanedTranscript.isNotBlank()) {
                    lastDispatchBadge = if (fromVoice) "Spoken → Sarah" else "Sent → Sarah"
                    onSubmitNaturalLanguage(routed.cleanedTranscript, fromVoice)
                }
            }
            else -> {
                routed.uiEvent?.let { ev ->
                    lastDispatchBadge = when (routed.routeKind) {
                        StageVoiceRouteKind.TERMINAL_COMMAND -> "Terminal: ${routed.cleanedTranscript}"
                        StageVoiceRouteKind.WEB_SEARCH -> "Web: ${routed.cleanedTranscript}"
                        StageVoiceRouteKind.GITHUB_QUERY -> "GitHub: ${routed.cleanedTranscript}"
                        StageVoiceRouteKind.DRAFT_DICTATION -> "Draft Updated"
                        StageVoiceRouteKind.SOCIETY_BRIEF -> "Society Brief Run"
                        else -> activeScene.label
                    }
                    onRouteSceneEvent(ev)
                }
            }
        }
    }

    fun startVoiceCapture() {
        permissionDeniedNote = null
        val pipeline = voiceInteractionPipeline
        if (pipeline == null) {
            permissionDeniedNote = "Voice recognizer unavailable in standalone preview; type naturally below."
            return
        }
        pipeline.setHandsFreeMode(false)
        val started = pipeline.startListening { utterance ->
            SarahHaptics.confirmListeningCaptured(view, context)
            submitTranscript(utterance.transcript, fromVoice = true)
        }
        if (started) {
            SarahHaptics.confirmListeningStarted(view, context)
        } else {
            permissionDeniedNote = pipeline.state.value.lastError
                ?: "Speech recognition service unavailable on this device; type naturally below."
        }
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            startVoiceCapture()
        } else {
            permissionDeniedNote = "Microphone permission is needed for live Stage dictation."
        }
    }

    val normalizedRms by animateFloatAsState(
        targetValue = if (isListening) ((voiceState.rmsDb + 2f) / 12f).coerceIn(0.15f, 1f) else 0f,
        animationSpec = tween(120),
        label = "stage_voice_rms"
    )
    val pulseTransition = rememberInfiniteTransition(label = "stage_mic_pulse")
    val pulseAlpha by pulseTransition.animateFloat(
        initialValue = 0.45f,
        targetValue = 0.95f,
        animationSpec = infiniteRepeatable(
            animation = tween(720, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "stage_mic_alpha"
    )

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = atmosphere.surfaceElevated.copy(alpha = 0.92f),
        border = BorderStroke(
            width = 1.dp,
            brush = Brush.horizontalGradient(
                listOf(
                    if (isListening) CoralPrimary.copy(alpha = pulseAlpha) else atmosphere.accentPrimary.copy(alpha = 0.45f),
                    CyanTertiary.copy(alpha = 0.45f)
                )
            )
        ),
        modifier = modifier
            .fillMaxWidth()
            .testTag("stage_voice_input_dock")
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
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
                    Icon(
                        imageVector = Icons.Rounded.GraphicEq,
                        contentDescription = null,
                        tint = if (isListening) CoralPrimary else CyanTertiary,
                        modifier = Modifier.size(15.dp)
                    )
                    Text(
                        text = when {
                            isListening -> "Listening… speak naturally"
                            voiceState.phase == VoicePhase.PROCESSING -> "Transcribing & routing…"
                            lastDispatchBadge != null -> lastDispatchBadge.orEmpty()
                            else -> "Speak or type naturally into ${activeScene.label}"
                        },
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                        color = if (isListening) CoralPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (supportsSceneFieldDictation) {
                    Surface(
                        onClick = {
                            targetMode = if (targetMode == StageVoiceTargetMode.NATURAL_ASSISTANT) {
                                StageVoiceTargetMode.ACTIVE_SCENE_FIELD
                            } else {
                                StageVoiceTargetMode.NATURAL_ASSISTANT
                            }
                        },
                        shape = RoundedCornerShape(999.dp),
                        color = if (targetMode == StageVoiceTargetMode.ACTIVE_SCENE_FIELD) {
                            CyanTertiary.copy(alpha = 0.18f)
                        } else {
                            atmosphere.accentPrimary.copy(alpha = 0.14f)
                        },
                        border = BorderStroke(
                            1.dp,
                            if (targetMode == StageVoiceTargetMode.ACTIVE_SCENE_FIELD) {
                                CyanTertiary.copy(alpha = 0.55f)
                            } else {
                                atmosphere.accentPrimary.copy(alpha = 0.45f)
                            }
                        ),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("stage_voice_target_chip")
                    ) {
                        Text(
                            text = targetMode.label,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (targetMode == StageVoiceTargetMode.ACTIVE_SCENE_FIELD) CyanTertiary else atmosphere.accentPrimary,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }
            }

            AnimatedVisibility(
                visible = isListening,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically()
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    VoiceWaveformOverlay(
                        visible = true,
                        voiceState = voiceState,
                        atmosphere = atmosphere,
                        embeddedInDialog = true,
                        compact = true,
                        canvasHeight = 32.dp,
                        modifier = Modifier.fillMaxWidth()
                    )
                    LinearProgressIndicator(
                        progress = { normalizedRms },
                        color = CoralPrimary,
                        trackColor = atmosphere.border.copy(alpha = 0.35f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .testTag("stage_voice_level_bar")
                    )
                }
            }

            AnimatedVisibility(
                visible = !voiceState.privacyNotice.isNullOrBlank(),
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically()
            ) {
                val noticeText = voiceState.privacyNotice.orEmpty()
                val noticeColor = if (voiceState.offlineSpeechPackMissing) AmberSecondary else EmeraldHealthy
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = noticeColor.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, noticeColor.copy(alpha = 0.45f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("stage_voice_privacy_notice")
                ) {
                    Text(
                        text = noticeText,
                        style = MaterialTheme.typography.labelSmall,
                        color = noticeColor,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
            }

            AnimatedVisibility(
                visible = permissionDeniedNote != null || (voiceState.phase == VoicePhase.ERROR && !voiceState.lastError.isNullOrBlank()),
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically()
            ) {
                val errText = permissionDeniedNote ?: voiceState.lastError.orEmpty()
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = AmberSecondary.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, AmberSecondary.copy(alpha = 0.45f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("stage_voice_permission_notice")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = errText,
                            style = MaterialTheme.typography.labelSmall,
                            color = AmberSecondary,
                            modifier = Modifier.weight(1f)
                        )
                        val hasAudioPermission = ContextCompat.checkSelfPermission(
                            context,
                            Manifest.permission.RECORD_AUDIO
                        ) == PackageManager.PERMISSION_GRANTED
                        TextButton(
                            onClick = {
                                permissionDeniedNote = null
                                if (voiceInteractionPipeline == null) {
                                    // Dismiss standalone preview notice
                                } else if (hasAudioPermission) {
                                    startVoiceCapture()
                                } else {
                                    micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                }
                            },
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Text(
                                when {
                                    voiceInteractionPipeline == null -> "Dismiss"
                                    hasAudioPermission -> "Retry"
                                    else -> "Allow Mic"
                                }
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                VoicePulseHalo(
                    isListening = isListening,
                    rmsDb = voiceState.rmsDb,
                    haloSize = 48.dp,
                    pulseColor = CoralPrimary
                ) {
                    FilledIconButton(
                        onClick = {
                            if (isListening) {
                                voiceInteractionPipeline?.stopListening()
                            } else {
                                val granted = ContextCompat.checkSelfPermission(
                                    context,
                                    Manifest.permission.RECORD_AUDIO
                                ) == PackageManager.PERMISSION_GRANTED
                                if (granted) {
                                    startVoiceCapture()
                                } else {
                                    micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                }
                            }
                        },
                        shape = CircleShape,
                        colors = IconButtonDefaults.filledIconButtonColors(
                            containerColor = if (isListening) CoralPrimary else atmosphere.accentPrimary.copy(alpha = 0.22f),
                            contentColor = if (isListening) Color.White else atmosphere.accentPrimary
                        ),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("stage_voice_mic_button")
                    ) {
                        Icon(
                            imageVector = if (isListening) Icons.Rounded.Stop else Icons.Rounded.Mic,
                            contentDescription = if (isListening) "Stop Stage voice input" else "Speak to Sarah Stage"
                        )
                    }
                }

                OutlinedTextField(
                    value = draftText,
                    onValueChange = { draftText = it },
                    placeholder = {
                        Text(
                            text = if (targetMode == StageVoiceTargetMode.ACTIVE_SCENE_FIELD && supportsSceneFieldDictation) {
                                "Dictate text into ${activeScene.label}..."
                            } else {
                                "Ask Sarah or command ${activeScene.label}..."
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = { submitTranscript(draftText, fromVoice = false) }),
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = atmosphere.accentPrimary,
                        unfocusedBorderColor = atmosphere.border.copy(alpha = 0.65f)
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("stage_voice_text_input")
                )

                FilledIconButton(
                    onClick = { submitTranscript(draftText, fromVoice = false) },
                    enabled = draftText.isNotBlank(),
                    shape = CircleShape,
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = atmosphere.accentPrimary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    ),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("stage_voice_send_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.Send,
                        contentDescription = "Send to Stage"
                    )
                }
            }
        }
    }
}
