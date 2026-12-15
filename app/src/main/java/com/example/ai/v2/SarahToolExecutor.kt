package com.example.ai.v2

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.net.Uri
import android.os.Build
import android.provider.AlarmClock
import android.provider.CalendarContract
import android.provider.Settings
import java.util.Calendar
import java.util.Locale

data class ToolExecutionOutcome(
    val summary: String,
    val androidIntent: Intent? = null,
    val chooserTitle: String? = null
)

/**
 * Wires SarahToolRegistry validated JSON calls to real Android system Intents and providers
 * while staying strictly Google-Play-compliant (zero broad permissions required).
 */
object SarahToolExecutor {

    fun executeSystemTool(context: Context, call: ValidatedToolCall): ToolExecutionOutcome {
        return when (call.tool.name) {
            "set_alarm" -> {
                val rawTime = call.args["time"] ?: "7:00 AM"
                val label = call.args["label"] ?: "Sarah Alarm"
                val (hour24, minute) = parseTimeOfDay(rawTime)
                val intent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
                    putExtra(AlarmClock.EXTRA_HOUR, hour24)
                    putExtra(AlarmClock.EXTRA_MINUTES, minute)
                    putExtra(AlarmClock.EXTRA_MESSAGE, label)
                    putExtra(AlarmClock.EXTRA_SKIP_UI, false)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                ToolExecutionOutcome(
                    summary = "Alarm scheduled for ${formatHourMinute(hour24, minute)} ($label) via Android Clock.",
                    androidIntent = intent
                )
            }

            "set_timer" -> {
                val secs = call.args["seconds"]?.toIntOrNull()?.coerceIn(1, 86400) ?: 300
                val label = call.args["label"] ?: "Sarah Timer"
                val intent = Intent(AlarmClock.ACTION_SET_TIMER).apply {
                    putExtra(AlarmClock.EXTRA_LENGTH, secs)
                    putExtra(AlarmClock.EXTRA_MESSAGE, label)
                    putExtra(AlarmClock.EXTRA_SKIP_UI, false)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                ToolExecutionOutcome(
                    summary = "Countdown timer (${secs}s • $label) armed on Stage & Android Clock.",
                    androidIntent = intent
                )
            }

            "dial" -> {
                val target = call.args["contact"].orEmpty().trim()
                val digits = target.filter { it.isDigit() || it == '+' }
                val uri = if (digits.isNotEmpty()) Uri.parse("tel:$digits") else Uri.parse("tel:")
                val intent = Intent(Intent.ACTION_DIAL, uri).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                ToolExecutionOutcome(
                    summary = if (digits.isNotEmpty()) "Opening system dialer for $digits." else "Opening system dialer for $target.",
                    androidIntent = intent
                )
            }

            "draft_message", "send_sms" -> {
                val to = call.args["to"].orEmpty().trim()
                val body = call.args["body"].orEmpty().trim()
                val digits = to.filter { it.isDigit() || it == '+' }
                val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:$digits")).apply {
                    putExtra("sms_body", body)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                ToolExecutionOutcome(
                    summary = "Prepared message draft to $to for your final tap.",
                    androidIntent = intent
                )
            }

            "create_event", "calendar_event" -> {
                val title = call.args["title"] ?: "Sarah Focus Event"
                val now = System.currentTimeMillis()
                val whenText = call.args["when"].orEmpty().trim()
                val parsedStart = EventTimeParser.parseStartMillis(whenText, now)
                val startMs = parsedStart ?: (now + 30 * 60_000L)
                val durationMinutes = EventTimeParser.parseDurationMinutes(call.args["duration"]) ?: 45
                val endMs = startMs + durationMinutes * 60_000L
                val intent = Intent(Intent.ACTION_INSERT).apply {
                    data = CalendarContract.Events.CONTENT_URI
                    putExtra(CalendarContract.Events.TITLE, title)
                    putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, startMs)
                    putExtra(CalendarContract.EXTRA_EVENT_END_TIME, endMs)
                    call.args["location"]?.takeIf { it.isNotBlank() }?.let {
                        putExtra(CalendarContract.Events.EVENT_LOCATION, it)
                    }
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                val startLabel = java.text.SimpleDateFormat("EEE d MMM, HH:mm", Locale.US).format(java.util.Date(startMs))
                ToolExecutionOutcome(
                    summary = if (parsedStart != null) {
                        "Prepared Calendar event '$title' for $startLabel (${durationMinutes} min) for confirmation in your Calendar app."
                    } else {
                        "Prepared Calendar event '$title', but I couldn't read the time '$whenText', " +
                            "so it starts $startLabel. Adjust the date and time in your Calendar app."
                    },
                    androidIntent = intent
                )
            }

            "open_app" -> {
                val appQuery = (call.args["name"] ?: call.args["app_name"]).orEmpty().trim()
                val pkg = resolveKnownPackage(context, appQuery)
                val launchIntent = pkg?.let { context.packageManager.getLaunchIntentForPackage(it) }?.apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                if (launchIntent != null) {
                    ToolExecutionOutcome(
                        summary = "Launching $appQuery.",
                        androidIntent = launchIntent
                    )
                } else {
                    ToolExecutionOutcome(
                        summary = "Could not resolve an installed app matching '$appQuery'."
                    )
                }
            }

            "share_text" -> {
                val text = call.args["text"].orEmpty()
                val intent = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, text)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                ToolExecutionOutcome(
                    summary = "Opening Android share sheet.",
                    androidIntent = intent,
                    chooserTitle = "Share from Sarah"
                )
            }

            "clipboard_copy" -> {
                val text = call.args["text"].orEmpty()
                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                cm?.setPrimaryClip(ClipData.newPlainText("Sarah AI", text))
                ToolExecutionOutcome(summary = "Copied ${text.length} characters to clipboard.")
            }

            "toggle_bluetooth" -> {
                val intent = Intent(Settings.ACTION_BLUETOOTH_SETTINGS).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                ToolExecutionOutcome(
                    summary = "Opened Android Bluetooth settings.",
                    androidIntent = intent
                )
            }

            "toggle_wifi" -> {
                val action = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    Settings.Panel.ACTION_INTERNET_CONNECTIVITY
                } else {
                    Settings.ACTION_WIFI_SETTINGS
                }
                val intent = Intent(action).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                ToolExecutionOutcome(
                    summary = "Opened Android Connectivity panel.",
                    androidIntent = intent
                )
            }

            "navigate" -> {
                val destination = call.args["destination"].orEmpty().trim()
                val url = TaskLinks.navigationUrl(destination, call.args["mode"])
                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                ToolExecutionOutcome(
                    summary = "Opening directions to $destination.",
                    androidIntent = intent
                )
            }

            "compose_email" -> {
                val addresses = TaskLinks.parseEmailAddresses(call.args["to"].orEmpty())
                if (addresses == null) {
                    ToolExecutionOutcome(summary = "That doesn't look like a valid email address, so I didn't open a draft.")
                } else {
                    val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:")).apply {
                        putExtra(Intent.EXTRA_EMAIL, addresses.toTypedArray())
                        call.args["subject"]?.let { putExtra(Intent.EXTRA_SUBJECT, it) }
                        call.args["body"]?.let { putExtra(Intent.EXTRA_TEXT, it) }
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    ToolExecutionOutcome(
                        summary = "Prepared an email draft to ${addresses.joinToString(", ")} for your final tap.",
                        androidIntent = intent
                    )
                }
            }

            "open_url" -> {
                val url = TaskLinks.normalizeWebUrl(call.args["url"].orEmpty())
                if (url == null) {
                    ToolExecutionOutcome(summary = "I only open plain http(s) web links, so I didn't open that one.")
                } else {
                    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    ToolExecutionOutcome(summary = "Opening $url.", androidIntent = intent)
                }
            }

            "open_settings" -> {
                val page = call.args["page"].orEmpty()
                val action = TaskLinks.settingsAction(page)
                if (action == null) {
                    ToolExecutionOutcome(
                        summary = "I can open these settings pages: ${TaskLinks.supportedSettingsPages.sorted().joinToString(", ")}."
                    )
                } else {
                    val intent = Intent(action).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
                    ToolExecutionOutcome(summary = "Opening ${page.trim()} settings.", androidIntent = intent)
                }
            }

            "flashlight" -> {
                val on = TaskLinks.parseOnOff(call.args["enabled"])
                if (on == null) {
                    ToolExecutionOutcome(summary = "Say \"turn the flashlight on\" or \"turn it off\".")
                } else {
                    ToolExecutionOutcome(summary = setTorch(context, on))
                }
            }

            "calculate" -> {
                val expression = call.args["expression"].orEmpty()
                val result = SafeCalculator.evaluate(expression)
                ToolExecutionOutcome(
                    summary = result.fold(
                        onSuccess = { "${expression.trim()} = ${SafeCalculator.format(it)}" },
                        onFailure = { "I couldn't calculate that: ${it.message}" }
                    )
                )
            }

            "convert_units" -> {
                val value = call.args["value"].orEmpty().replace(',', '.').trim().toDoubleOrNull()
                val from = call.args["from"].orEmpty()
                val to = call.args["to"].orEmpty()
                if (value == null) {
                    ToolExecutionOutcome(summary = "I couldn't read '${call.args["value"]}' as a number.")
                } else {
                    ToolExecutionOutcome(
                        summary = UnitConverter.convert(value, from, to).fold(
                            onSuccess = { "${SafeCalculator.format(value)} ${from.trim()} = ${SafeCalculator.format(it)} ${to.trim()}" },
                            onFailure = { "I couldn't convert that: ${it.message}" }
                        )
                    )
                }
            }

            else -> ToolExecutionOutcome(summary = "Executed ${call.tool.name}.")
        }
    }

    internal fun parseTimeOfDay(raw: String): Pair<Int, Int> {
        val clean = raw.trim().lowercase(Locale.US)
        val match = Regex("""(\d{1,2})(?::(\d{2}))?\s*(am|pm)?""").find(clean)
        if (match == null) {
            val cal = Calendar.getInstance()
            return cal.get(Calendar.HOUR_OF_DAY) to cal.get(Calendar.MINUTE)
        }
        var hour = match.groupValues[1].toIntOrNull()?.coerceIn(0, 23) ?: 7
        val min = match.groupValues[2].toIntOrNull()?.coerceIn(0, 59) ?: 0
        val meridiem = match.groupValues[3]
        if (meridiem == "pm" && hour in 1..11) hour += 12
        if (meridiem == "am" && hour == 12) hour = 0
        return hour to min
    }

    private fun setTorch(context: Context, on: Boolean): String {
        val manager = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager
            ?: return "This phone doesn't report a flashlight I can control."
        return try {
            val cameraId = manager.cameraIdList.firstOrNull { id ->
                val chars = manager.getCameraCharacteristics(id)
                chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true &&
                    chars.get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK
            } ?: return "This phone doesn't report a flashlight I can control."
            manager.setTorchMode(cameraId, on)
            if (on) "Flashlight on." else "Flashlight off."
        } catch (e: Exception) {
            "I couldn't switch the flashlight: ${e.message ?: "the camera is busy"}."
        }
    }

    private fun formatHourMinute(hour24: Int, minute: Int): String =
        String.format(Locale.US, "%02d:%02d", hour24, minute)

    private fun resolveKnownPackage(context: Context, query: String): String? {
        val lower = query.lowercase(Locale.US)
        val aliases = mapOf(
            "camera" to "com.android.camera2",
            "chrome" to "com.android.chrome",
            "browser" to "com.android.chrome",
            "maps" to "com.google.android.apps.maps",
            "youtube" to "com.google.android.youtube",
            "calendar" to "com.google.android.calendar",
            "gmail" to "com.google.android.gm",
            "clock" to "com.google.android.deskclock",
            "settings" to "com.android.settings",
            "spotify" to "com.spotify.music",
            "github" to "com.github.android"
        )
        aliases.entries.firstOrNull { lower.contains(it.key) }?.let { candidate ->
            if (context.packageManager.getLaunchIntentForPackage(candidate.value) != null) {
                return candidate.value
            }
        }
        val installed = runCatching {
            context.packageManager.getInstalledApplications(0)
        }.getOrDefault(emptyList())
        return installed.firstOrNull { info ->
            val label = runCatching { context.packageManager.getApplicationLabel(info).toString() }.getOrDefault("")
            label.contains(query, ignoreCase = true) || info.packageName.contains(query, ignoreCase = true)
        }?.packageName
    }
}
