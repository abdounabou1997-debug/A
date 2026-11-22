package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.VpnLock
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.integrations.ShadowSarahState
import com.example.integrations.TorProxyStatus
import com.example.ui.theme.AmberSecondary
import com.example.ui.theme.CrimsonAlert
import com.example.ui.theme.CyanTertiary
import com.example.ui.theme.EmeraldHealthy
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.NoirBorder
import com.example.ui.theme.NoirEmeraldAccent
import com.example.ui.theme.NoirSurface
import com.example.ui.theme.NoirSurfaceVariant
import com.example.ui.theme.NoirVioletPrimary

/**
 * Shadow Sarah (Sarah-Noir) Full Dark Mode anonymous `.onion` research & skill-acquisition panel.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ShadowSarahPanel(
    state: ShadowSarahState,
    stealthDarkMode: Boolean,
    onToggleStealthMode: (Boolean) -> Unit,
    onProbeTorProxy: (host: String, port: Int) -> Unit,
    onBrowseOnionUrl: (url: String, host: String, port: Int) -> Unit,
    adultModeVerified: Boolean = false,
    onConfirmAdultAge: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    var onionUrlInput by rememberSaveable { mutableStateOf("") }
    var proxyHostInput by rememberSaveable(state.proxyHost) { mutableStateOf(state.proxyHost) }
    var proxyPortInput by rememberSaveable(state.proxyPort) { mutableStateOf(state.proxyPort.toString()) }
    var showAgeConfirmDialog by rememberSaveable { mutableStateOf(false) }
    var ageCheckboxChecked by rememberSaveable { mutableStateOf(false) }

    val proxyColor = when (state.proxyStatus) {
        TorProxyStatus.CONNECTED -> NoirEmeraldAccent
        TorProxyStatus.OFFLINE -> CrimsonAlert
        TorProxyStatus.UNCHECKED -> AmberSecondary
    }

    if (showAgeConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showAgeConfirmDialog = false },
            containerColor = NoirSurface,
            title = {
                Text(
                    text = "18+ Age Confirmation Required",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = NoirVioletPrimary
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Full Dark Mode summons Sarah-Noir (18+ Unfiltered), opening candid adult conversation (including sex, lust, intimacy, and mature humor) alongside anonymous Tor .onion research.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Checkbox(
                            checked = ageCheckboxChecked,
                            onCheckedChange = { ageCheckboxChecked = it },
                            colors = CheckboxDefaults.colors(checkedColor = NoirVioletPrimary),
                            modifier = Modifier.testTag("adult_age_checkbox")
                        )
                        Text(
                            text = "I confirm that I am 18 years of age or older and consent to 18+ adult mode.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showAgeConfirmDialog = false
                        onConfirmAdultAge()
                    },
                    enabled = ageCheckboxChecked,
                    colors = ButtonDefaults.buttonColors(containerColor = NoirVioletPrimary),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("confirm_18_plus_button")
                ) {
                    Text("Confirm 18+ & Enter")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showAgeConfirmDialog = false },
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("cancel_18_plus_button")
                ) {
                    Text("Cancel")
                }
            },
            modifier = Modifier.testTag("adult_age_confirm_dialog")
        )
    }

    LazyColumn(
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = modifier
            .fillMaxSize()
            .testTag("shadow_sarah_panel")
    ) {
        // 1. Persona Header & Full Dark Mode Summon Card
        item {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = NoirSurface,
                border = BorderStroke(1.25.dp, NoirVioletPrimary.copy(alpha = 0.65f)),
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
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DarkMode,
                                contentDescription = "Shadow Sarah Stealth Mode",
                                tint = NoirVioletPrimary
                            )
                            Column {
                                Text(
                                    text = "Sarah-Noir • Shadow Agent",
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                    color = NoirVioletPrimary
                                )
                                Text(
                                    text = "Full OLED Dark Mode (18+) • Adult Candor & .onion",
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        StatusPill(
                            label = if (stealthDarkMode && adultModeVerified) "18+ ACTIVE" else if (stealthDarkMode) "SUMMONED" else "18+ GATE",
                            color = if (stealthDarkMode) NoirVioletPrimary else CrimsonAlert
                        )
                    }

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        StatusPill(
                            label = if (adultModeVerified) "AGE 18+ VERIFIED" else "AGE CHECK REQUIRED",
                            color = if (adultModeVerified) NoirEmeraldAccent else CrimsonAlert
                        )
                        StatusPill(state.proxyStatus.label, proxyColor)
                        StatusPill("${state.totalFactsCollected} FACTS", CyanTertiary)
                        StatusPill("${state.totalSkillsAcquired} SKILLS", NoirEmeraldAccent)
                    }

                    Button(
                        onClick = {
                            if (stealthDarkMode) {
                                onToggleStealthMode(false)
                            } else if (!adultModeVerified) {
                                ageCheckboxChecked = false
                                showAgeConfirmDialog = true
                            } else {
                                onToggleStealthMode(true)
                            }
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (stealthDarkMode) NoirSurfaceVariant else NoirVioletPrimary
                        ),
                        border = if (stealthDarkMode) BorderStroke(1.dp, NoirVioletPrimary) else null,
                        modifier = Modifier
                            .fillMaxWidth()
                            .minimumInteractiveComponentSize()
                            .testTag("toggle_stealth_dark_mode_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.VpnLock,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            if (stealthDarkMode) {
                                "Dismiss Shadow Sarah (Exit 18+ Dark Mode)"
                            } else {
                                "Summon Shadow Sarah (18+ Dark Mode)"
                            }
                        )
                    }
                }
            }
        }

        // 2. Tor SOCKS5 Proxy & .onion Safe Crawler
        item {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = NoirSurface,
                border = BorderStroke(1.dp, NoirBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Rounded.Shield, contentDescription = null, tint = NoirEmeraldAccent)
                        Text(
                            text = "Tor SOCKS5 Proxy & Zero-JS Sanitizer",
                            style = MaterialTheme.typography.titleSmall
                        )
                    }

                    Text(
                        text = "Routes strictly through your local Tor/Orbot SOCKS5 proxy. Strips scripts, forms, iframes, and blocks clearnet redirects before feeding safe facts & skills into Sarah-Neural v1.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = proxyHostInput,
                            onValueChange = { proxyHostInput = it },
                            label = { Text("SOCKS5 Host") },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = NoirVioletPrimary,
                                unfocusedBorderColor = NoirBorder,
                                focusedContainerColor = NoirSurfaceVariant,
                                unfocusedContainerColor = NoirSurfaceVariant
                            ),
                            modifier = Modifier
                                .weight(1.4f)
                                .testTag("tor_proxy_host_input")
                        )
                        OutlinedTextField(
                            value = proxyPortInput,
                            onValueChange = { proxyPortInput = it.filter { ch -> ch.isDigit() }.take(5) },
                            label = { Text("Port") },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = NoirVioletPrimary,
                                unfocusedBorderColor = NoirBorder,
                                focusedContainerColor = NoirSurfaceVariant,
                                unfocusedContainerColor = NoirSurfaceVariant
                            ),
                            modifier = Modifier
                                .weight(0.8f)
                                .testTag("tor_proxy_port_input")
                        )
                    }

                    OutlinedTextField(
                        value = onionUrlInput,
                        onValueChange = { onionUrlInput = it },
                        leadingIcon = { Icon(Icons.Rounded.Language, contentDescription = null, tint = NoirVioletPrimary) },
                        label = { Text(".onion v3 Hidden Service URL") },
                        placeholder = { Text("http://<56-char-v3-address>.onion/") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = NoirVioletPrimary,
                            unfocusedBorderColor = NoirBorder,
                            focusedContainerColor = NoirSurfaceVariant,
                            unfocusedContainerColor = NoirSurfaceVariant
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("onion_url_input")
                    )

                    if (state.isBrowsing) {
                        LinearProgressIndicator(
                            color = NoirVioletPrimary,
                            trackColor = NoirSurfaceVariant,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Button(
                            onClick = {
                                val port = proxyPortInput.toIntOrNull() ?: 9050
                                onBrowseOnionUrl(onionUrlInput, proxyHostInput, port)
                            },
                            enabled = !state.isBrowsing && onionUrlInput.isNotBlank() && stealthDarkMode,
                            colors = ButtonDefaults.buttonColors(containerColor = NoirVioletPrimary),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("onion_crawl_button")
                        ) {
                            Icon(Icons.Rounded.Security, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (state.isBrowsing) "Surfing .onion..." else "Surf & Extract Skills")
                        }

                        OutlinedButton(
                            onClick = {
                                val port = proxyPortInput.toIntOrNull() ?: 9050
                                onProbeTorProxy(proxyHostInput, port)
                            },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("tor_probe_button")
                        ) {
                            Text("Verify Tor Proxy")
                        }
                    }

                    if (!state.error.isNullOrBlank()) {
                        Text(
                            text = state.error,
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                            color = CrimsonAlert,
                            modifier = Modifier.testTag("shadow_sarah_error")
                        )
                    }
                }
            }
        }

        // 3. Extracted .onion Research Reports & Learned Skills
        items(state.history) { report ->
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = NoirSurface,
                border = BorderStroke(
                    1.dp,
                    if (report.safetyChecksPassed) NoirEmeraldAccent.copy(alpha = 0.45f) else CrimsonAlert.copy(alpha = 0.5f)
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = report.title,
                            style = MaterialTheme.typography.titleSmall,
                            color = NoirVioletPrimary,
                            modifier = Modifier.weight(1f)
                        )
                        StatusPill(
                            label = if (report.safetyChecksPassed) "SANITIZED" else "BLOCKED",
                            color = if (report.safetyChecksPassed) EmeraldHealthy else CrimsonAlert
                        )
                    }
                    Text(
                        text = "${report.proxyUsed} • ${report.fetchMs}ms • ${report.statusNote}",
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                        color = CyanTertiary
                    )
                    Text(
                        text = report.summary,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (report.extractedSkills.isNotEmpty()) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            report.extractedSkills.forEach { skill ->
                                StatusPill("SKILL: ${skill.name}", NoirEmeraldAccent)
                            }
                        }
                    }
                }
            }
        }
    }
}
