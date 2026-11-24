package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.example.ui.theme.CyanTertiary
import com.example.ui.theme.SarahAtmosphere

private sealed interface RichBlock {
    data class TextParagraph(val text: String) : RichBlock
    data class Heading(val text: String, val level: Int) : RichBlock
    data class BulletItem(val text: String) : RichBlock
    data class CodeFence(val language: String, val code: String) : RichBlock
}

/**
 * Rich Markdown + copyable fenced code block renderer for Sarah AI chat bubbles.
 */
@Composable
fun RichSarahMessageText(
    rawText: String,
    atmosphere: SarahAtmosphere,
    modifier: Modifier = Modifier,
    onInspectCodeInStage: ((String, String) -> Unit)? = null
) {
    val clipboard = LocalClipboardManager.current
    val blocks = remember(rawText) { parseMarkdownBlocks(rawText) }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        blocks.forEachIndexed { idx, block ->
            when (block) {
                is RichBlock.Heading -> {
                    Text(
                        text = renderInlineMarkdown(block.text, atmosphere),
                        style = if (block.level <= 2) {
                            MaterialTheme.typography.titleMedium
                        } else {
                            MaterialTheme.typography.titleSmall
                        },
                        fontWeight = FontWeight.Bold,
                        color = atmosphere.accentPrimary
                    )
                }
                is RichBlock.BulletItem -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Text(
                            text = "•",
                            style = MaterialTheme.typography.bodyLarge,
                            color = atmosphere.accentPrimary,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = renderInlineMarkdown(block.text, atmosphere),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                is RichBlock.CodeFence -> {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = atmosphere.bgBase.copy(alpha = 0.92f),
                        border = BorderStroke(1.dp, CyanTertiary.copy(alpha = 0.45f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("rich_code_block_$idx")
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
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
                                        Icons.Rounded.Code,
                                        contentDescription = null,
                                        tint = CyanTertiary,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Text(
                                        text = block.language.ifBlank { "code" }.uppercase(),
                                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                        color = CyanTertiary
                                    )
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    if (onInspectCodeInStage != null) {
                                        TextButton(
                                            onClick = { onInspectCodeInStage(block.language, block.code) },
                                            modifier = Modifier.minimumInteractiveComponentSize()
                                        ) {
                                            Text("Stage", style = MaterialTheme.typography.labelSmall)
                                        }
                                    }
                                    IconButton(
                                        onClick = { clipboard.setText(AnnotatedString(block.code)) },
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .testTag("copy_code_block_$idx")
                                    ) {
                                        Icon(
                                            Icons.Rounded.ContentCopy,
                                            contentDescription = "Copy code",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            }
                            Text(
                                text = block.code,
                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState())
                            )
                        }
                    }
                }
                is RichBlock.TextParagraph -> {
                    Text(
                        text = renderInlineMarkdown(block.text, atmosphere),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }
    }
}

private fun parseMarkdownBlocks(raw: String): List<RichBlock> {
    val lines = raw.lines()
    val result = mutableListOf<RichBlock>()
    val paraBuffer = StringBuilder()
    var inCode = false
    var codeLang = ""
    val codeBuffer = StringBuilder()

    fun flushPara() {
        val txt = paraBuffer.toString().trim()
        if (txt.isNotEmpty()) {
            result += RichBlock.TextParagraph(txt)
        }
        paraBuffer.clear()
    }

    lines.forEach { line ->
        val trimmed = line.trim()
        if (trimmed.startsWith("```")) {
            if (inCode) {
                result += RichBlock.CodeFence(codeLang, codeBuffer.toString().trimEnd())
                codeBuffer.clear()
                codeLang = ""
                inCode = false
            } else {
                flushPara()
                codeLang = trimmed.removePrefix("```").trim()
                inCode = true
            }
        } else if (inCode) {
            if (codeBuffer.isNotEmpty()) codeBuffer.append('\n')
            codeBuffer.append(line)
        } else if (trimmed.startsWith("### ")) {
            flushPara()
            result += RichBlock.Heading(trimmed.removePrefix("### ").trim(), 3)
        } else if (trimmed.startsWith("## ")) {
            flushPara()
            result += RichBlock.Heading(trimmed.removePrefix("## ").trim(), 2)
        } else if (trimmed.startsWith("# ")) {
            flushPara()
            result += RichBlock.Heading(trimmed.removePrefix("# ").trim(), 1)
        } else if (trimmed.startsWith("• ") || trimmed.startsWith("- ") || trimmed.startsWith("* ")) {
            flushPara()
            result += RichBlock.BulletItem(trimmed.drop(2).trim())
        } else if (trimmed.isEmpty()) {
            flushPara()
        } else {
            if (paraBuffer.isNotEmpty()) paraBuffer.append('\n')
            paraBuffer.append(line)
        }
    }
    if (inCode && codeBuffer.isNotEmpty()) {
        result += RichBlock.CodeFence(codeLang, codeBuffer.toString().trimEnd())
    }
    flushPara()
    return result
}

private fun renderInlineMarkdown(text: String, atmosphere: SarahAtmosphere): AnnotatedString {
    return buildAnnotatedString {
        var i = 0
        while (i < text.length) {
            when {
                text.startsWith("**", i) -> {
                    val end = text.indexOf("**", i + 2)
                    if (end > i + 2) {
                        withStyle(SpanStyle(fontWeight = FontWeight.Bold)) {
                            append(text.substring(i + 2, end))
                        }
                        i = end + 2
                    } else {
                        append("**")
                        i += 2
                    }
                }
                text[i] == '`' -> {
                    val end = text.indexOf('`', i + 1)
                    if (end > i + 1) {
                        withStyle(
                            SpanStyle(
                                fontFamily = FontFamily.Monospace,
                                color = CyanTertiary,
                                background = atmosphere.surfaceElevated
                            )
                        ) {
                            append(" ${text.substring(i + 1, end)} ")
                        }
                        i = end + 1
                    } else {
                        append('`')
                        i += 1
                    }
                }
                text[i] == '*' && (i + 1 >= text.length || text[i + 1] != '*') -> {
                    val end = text.indexOf('*', i + 1)
                    if (end > i + 1) {
                        withStyle(SpanStyle(fontStyle = FontStyle.Italic)) {
                            append(text.substring(i + 1, end))
                        }
                        i = end + 1
                    } else {
                        append('*')
                        i += 1
                    }
                }
                else -> {
                    append(text[i])
                    i += 1
                }
            }
        }
    }
}
