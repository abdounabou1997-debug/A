package com.example.appscli

import java.util.Locale

data class SecureScreenCheck(
    val blocked: Boolean,
    val reason: String? = null
)

data class ActionConfirmationCheck(
    val requiresConfirmation: Boolean,
    val category: String? = null,
    val reason: String? = null
)

/**
 * Safety & privacy guardrails for Sarah Apps CLI:
 * 1. Never reads or acts on secure screens (banking, wallets, password managers, lockscreens, password fields).
 * 2. Requires explicit user confirmation before send, delete, pay, or install actions.
 */
object ScreenSafetyGuard {

    private val exactSecurePackages: Set<String> = setOf(
        "com.android.keyguard",
        "com.android.settings.password",
        "com.google.android.apps.walletnfcrel",
        "com.google.android.apps.nbu.paisa.user",
        "com.paypal.android.p2pmobile",
        "com.venmo",
        "com.squareup.cash",
        "com.coinbase.android",
        "com.chase.sig.android",
        "com.infonow.bofa",
        "com.wf.wellsfargomobile",
        "com.citi.citimobile",
        "com.konylabs.capitalone",
        "com.revolut.revolut",
        "com.transferwise.android",
        "com.x8bit.bitwarden",
        "com.agilebits.onepassword",
        "com.lastpass.lpandroid",
        "com.dashlane",
        "keepass2android.keepass2android",
        "com.google.android.apps.authenticator2",
        "com.authy.authy",
        "com.duo.security.mobile"
    )

    private val securePackageKeywords: List<String> = listOf(
        "bank",
        "banking",
        "wallet",
        "keyguard",
        "password",
        "bitwarden",
        "onepassword",
        "1password",
        "keepass",
        "lastpass",
        "dashlane",
        "authenticator",
        "coinbase",
        "metamask",
        "binance",
        "kraken",
        "ledger",
        "paypal",
        "venmo",
        "cashapp",
        "zelle",
        "biometric",
        "lockscreen"
    )

    private val sensitiveScreenTextRegex = Regex(
        """\b(enter\s+(your\s+)?(pin|passcode|password|master\s+password)|cvv|cvc|card\s+number|routing\s+number|seed\s+phrase|recovery\s+phrase|one[- ]time\s+passcode|2fa\s+code|biometric\s+prompt|unlock\s+vault|account\s+balance|bank\s+transfer)\b""",
        RegexOption.IGNORE_CASE
    )

    private val sendVerbRegex = Regex(
        """\b(send|send\s+now|post|submit|reply|forward|publish|tweet|broadcast)\b""",
        RegexOption.IGNORE_CASE
    )

    private val deleteVerbRegex = Regex(
        """\b(delete|remove|erase|uninstall|wipe|destroy|empty\s+trash|discard\s+permanently|clear\s+all)\b""",
        RegexOption.IGNORE_CASE
    )

    private val payVerbRegex = Regex(
        """\b(pay|buy|purchase|checkout|transfer|send\s+money|donate|subscribe|place\s+order|confirm\s+order|confirm\s+payment)\b""",
        RegexOption.IGNORE_CASE
    )

    private val installVerbRegex = Regex(
        """\b(install|update\s+app|allow\s+from\s+this\s+source|sideload)\b""",
        RegexOption.IGNORE_CASE
    )

    private val packageInstallerPackages: Set<String> = setOf(
        "com.android.packageinstaller",
        "com.google.android.packageinstaller",
        "com.samsung.android.packageinstaller"
    )

    fun isSecurePackage(packageName: String?): Boolean {
        val pkg = packageName?.trim()?.lowercase(Locale.US) ?: return false
        if (pkg in exactSecurePackages) return true
        return securePackageKeywords.any { kw -> pkg.contains(kw) }
    }

    fun assessSecureScreen(snapshot: ScreenSnapshot?): SecureScreenCheck {
        if (snapshot == null) {
            return SecureScreenCheck(blocked = true, reason = "No active window root available.")
        }
        if (snapshot.isSecureScreen) {
            return SecureScreenCheck(
                blocked = true,
                reason = snapshot.secureReason ?: "Screen marked secure by system."
            )
        }
        val pkg = snapshot.activePackage
        if (isSecurePackage(pkg)) {
            return SecureScreenCheck(
                blocked = true,
                reason = "Blocked on protected banking/wallet/password/lockscreen app ($pkg)."
            )
        }
        if (snapshot.nodes.any { it.isPassword }) {
            return SecureScreenCheck(
                blocked = true,
                reason = "Blocked on screen containing password input field(s)."
            )
        }
        val title = snapshot.windowTitle.orEmpty()
        if (sensitiveScreenTextRegex.containsMatchIn(title)) {
            return SecureScreenCheck(
                blocked = true,
                reason = "Blocked on sensitive credential or financial screen ($title)."
            )
        }
        val sensitiveNode = snapshot.nodes.firstOrNull { node ->
            val combined = "${node.text.orEmpty()} ${node.contentDescription.orEmpty()}"
            sensitiveScreenTextRegex.containsMatchIn(combined)
        }
        if (sensitiveNode != null) {
            return SecureScreenCheck(
                blocked = true,
                reason = "Blocked on sensitive credential/payment screen."
            )
        }
        return SecureScreenCheck(blocked = false)
    }

    fun assessTapAction(
        selector: String,
        matchedNode: ScreenNodeInfo?,
        activePackage: String?
    ): ActionConfirmationCheck {
        val combined = buildString {
            append(selector)
            if (matchedNode != null) {
                append(' ')
                append(matchedNode.text.orEmpty())
                append(' ')
                append(matchedNode.contentDescription.orEmpty())
                append(' ')
                append(matchedNode.viewId.orEmpty())
            }
        }
        val pkgLower = activePackage?.lowercase(Locale.US).orEmpty()

        if (pkgLower in packageInstallerPackages || installVerbRegex.containsMatchIn(combined)) {
            return ActionConfirmationCheck(
                requiresConfirmation = true,
                category = "install",
                reason = "Installing or modifying apps requires your confirmation."
            )
        }
        if (payVerbRegex.containsMatchIn(combined)) {
            return ActionConfirmationCheck(
                requiresConfirmation = true,
                category = "pay",
                reason = "Payment or purchase action ('${matchedNode?.primaryLabel ?: selector}') requires your confirmation."
            )
        }
        if (deleteVerbRegex.containsMatchIn(combined)) {
            return ActionConfirmationCheck(
                requiresConfirmation = true,
                category = "delete",
                reason = "Delete/remove/uninstall action ('${matchedNode?.primaryLabel ?: selector}') requires your confirmation."
            )
        }
        if (sendVerbRegex.containsMatchIn(combined)) {
            return ActionConfirmationCheck(
                requiresConfirmation = true,
                category = "send",
                reason = "Send/submit action ('${matchedNode?.primaryLabel ?: selector}') requires your confirmation."
            )
        }
        return ActionConfirmationCheck(requiresConfirmation = false)
    }

    fun assessIntentAction(action: String, extras: List<String>, targetPkg: String): ActionConfirmationCheck {
        val lowerAction = action.lowercase(Locale.US)
        val joined = extras.joinToString(" ")
        if (lowerAction == "send") {
            return ActionConfirmationCheck(
                requiresConfirmation = true,
                category = "send",
                reason = "Sending content via $targetPkg requires your confirmation."
            )
        }
        if (payVerbRegex.containsMatchIn(joined)) {
            return ActionConfirmationCheck(
                requiresConfirmation = true,
                category = "pay",
                reason = "Payment intent to $targetPkg requires your confirmation."
            )
        }
        if (installVerbRegex.containsMatchIn(joined) || targetPkg.lowercase(Locale.US) in packageInstallerPackages) {
            return ActionConfirmationCheck(
                requiresConfirmation = true,
                category = "install",
                reason = "Install action via $targetPkg requires your confirmation."
            )
        }
        return ActionConfirmationCheck(requiresConfirmation = false)
    }

    fun assessNotificationOpen(snapshot: NotificationSnapshot): ActionConfirmationCheck {
        val combined = "${snapshot.title} ${snapshot.text}"
        if (payVerbRegex.containsMatchIn(combined)) {
            return ActionConfirmationCheck(
                requiresConfirmation = true,
                category = "pay",
                reason = "Notification mentions a payment/purchase action (${snapshot.appLabel}). Confirm before opening."
            )
        }
        if (deleteVerbRegex.containsMatchIn(combined)) {
            return ActionConfirmationCheck(
                requiresConfirmation = true,
                category = "delete",
                reason = "Notification mentions a delete/removal action (${snapshot.appLabel}). Confirm before opening."
            )
        }
        if (installVerbRegex.containsMatchIn(combined)) {
            return ActionConfirmationCheck(
                requiresConfirmation = true,
                category = "install",
                reason = "Notification mentions an install/update (${snapshot.appLabel}). Confirm before opening."
            )
        }
        return ActionConfirmationCheck(requiresConfirmation = false)
    }
}
