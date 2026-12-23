package com.example.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Functions
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.CodeBgDark
import com.example.ui.theme.CodeComment
import com.example.ui.theme.CodeKeyword
import com.example.ui.theme.CodeNumber
import com.example.ui.theme.CodeString
import com.example.ui.theme.JetBrainsMonoFamily

private sealed interface MdBlock {
    data class TextBlock(val line: String) : MdBlock
    data class Heading(val level: Int, val text: String) : MdBlock
    data class CodeBlock(val language: String, val code: String) : MdBlock
    data class MathBlock(val latex: String) : MdBlock
    data class Quote(val text: String) : MdBlock
    data class ChartBlock(val entries: List<Pair<String, Float>>) : MdBlock
}

private fun parseMarkdownBlocks(raw: String): List<MdBlock> {
    val lines = raw.replace("\r\n", "\n").lines()
    val blocks = mutableListOf<MdBlock>()
    var i = 0
    while (i < lines.size) {
        val line = lines[i]
        val trimmed = line.trim()
        when {
            trimmed.startsWith("```") -> {
                val lang = trimmed.removePrefix("```").trim().ifBlank { "text" }
                val sb = StringBuilder()
                i++
                while (i < lines.size && !lines[i].trim().startsWith("```")) {
                    if (sb.isNotEmpty()) sb.append("\n")
                    sb.append(lines[i])
                    i++
                }
                val code = sb.toString()
                if (lang.equals("chart", ignoreCase = true)) {
                    val entries = code.lines().mapNotNull { l ->
                        val parts = l.split(":", "=").map { it.trim() }
                        if (parts.size >= 2) {
                            parts[1].toFloatOrNull()?.let { v -> parts[0] to v }
                        } else null
                    }
                    if (entries.isNotEmpty()) blocks.add(MdBlock.ChartBlock(entries))
                    else blocks.add(MdBlock.CodeBlock(lang, code))
                } else {
                    blocks.add(MdBlock.CodeBlock(lang, code))
                }
            }
            trimmed.startsWith("$$") -> {
                val sb = StringBuilder(trimmed.removePrefix("$$").removeSuffix("$$"))
                if (!trimmed.endsWith("$$") || trimmed == "$$") {
                    i++
                    while (i < lines.size && !lines[i].trim().endsWith("$$")) {
                        if (sb.isNotEmpty()) sb.append("\n")
                        sb.append(lines[i])
                        i++
                    }
                    if (i < lines.size) sb.append(lines[i].trim().removeSuffix("$$"))
                }
                blocks.add(MdBlock.MathBlock(sb.toString().trim()))
            }
            trimmed.startsWith("### ") -> blocks.add(MdBlock.Heading(3, trimmed.removePrefix("### ")))
            trimmed.startsWith("## ") -> blocks.add(MdBlock.Heading(2, trimmed.removePrefix("## ")))
            trimmed.startsWith("# ") -> blocks.add(MdBlock.Heading(1, trimmed.removePrefix("# ")))
            trimmed.startsWith("> ") -> blocks.add(MdBlock.Quote(trimmed.removePrefix("> ")))
            trimmed.isNotEmpty() -> blocks.add(MdBlock.TextBlock(line))
        }
        i++
    }
    return blocks
}

private fun formatInlineMarkdown(
    text: String,
    primary: Color,
    codeBg: Color
): AnnotatedString {
    val latexClean = convertBasicLatexSymbols(text)
    return buildAnnotatedString {
        var idx = 0
        while (idx < latexClean.length) {
            when {
                latexClean.startsWith("**", idx) -> {
                    val end = latexClean.indexOf("**", idx + 2)
                    if (end != -1) {
                        withStyle(SpanStyle(fontWeight = FontWeight.Bold)) {
                            append(latexClean.substring(idx + 2, end))
                        }
                        idx = end + 2
                    } else {
                        append("**")
                        idx += 2
                    }
                }
                latexClean[idx] == '`' -> {
                    val end = latexClean.indexOf('`', idx + 1)
                    if (end != -1) {
                        withStyle(
                            SpanStyle(
                                fontFamily = JetBrainsMonoFamily,
                                fontSize = 12.5.sp,
                                color = primary,
                                background = codeBg
                            )
                        ) {
                            append(" ${latexClean.substring(idx + 1, end)} ")
                        }
                        idx = end + 1
                    } else {
                        append('`')
                        idx++
                    }
                }
                latexClean[idx] == '*' && idx + 1 < latexClean.length && latexClean[idx + 1] != ' ' -> {
                    val end = latexClean.indexOf('*', idx + 1)
                    if (end != -1) {
                        withStyle(SpanStyle(fontStyle = FontStyle.Italic)) {
                            append(latexClean.substring(idx + 1, end))
                        }
                        idx = end + 1
                    } else {
                        append('*')
                        idx++
                    }
                }
                else -> {
                    append(latexClean[idx])
                    idx++
                }
            }
        }
    }
}

private fun convertBasicLatexSymbols(input: String): String =
    input
        .replace("\\alpha", "α")
        .replace("\\beta", "β")
        .replace("\\gamma", "γ")
        .replace("\\delta", "δ")
        .replace("\\pi", "π")
        .replace("\\sigma", "σ")
        .replace("\\theta", "θ")
        .replace("\\lambda", "λ")
        .replace("\\sum", "∑")
        .replace("\\int", "∫")
        .replace("\\infty", "∞")
        .replace("\\sqrt", "√")
        .replace("\\times", "×")
        .replace("\\div", "÷")
        .replace("\\leq", "≤")
        .replace("\\geq", "≥")
        .replace("\\neq", "≠")
        .replace("\\approx", "≈")
        .replace("\\pm", "±")
        .replace("\\rightarrow", "→")
        .replace("\\Rightarrow", "⇒")
        .replace(Regex("\\\\frac\\{([^}]+)\\}\\{([^}]+)\\}"), "($1 / $2)")
        .replace(Regex("\\$([^$]+)\\$"), "$1")

private val CODE_KEYWORDS = setOf(
    "fun", "val", "var", "class", "object", "interface", "return", "if", "else", "when", "for",
    "while", "import", "package", "def", "from", "async", "await", "const", "let", "function",
    "try", "catch", "true", "false", "null", "None", "public", "private", "override", "suspend",
    "SELECT", "FROM", "WHERE", "INSERT", "UPDATE", "DELETE"
)

private fun highlightSyntax(code: String): AnnotatedString = buildAnnotatedString {
    code.lines().forEachIndexed { lineIdx, line ->
        if (lineIdx > 0) append("\n")
        val trimmed = line.trimStart()
        if (trimmed.startsWith("//") || trimmed.startsWith("#")) {
            withStyle(SpanStyle(color = CodeComment, fontStyle = FontStyle.Italic)) { append(line) }
        } else {
            var i = 0
            while (i < line.length) {
                val ch = line[i]
                when {
                    ch == '"' || ch == '\'' -> {
                        val end = line.indexOf(ch, i + 1).let { if (it == -1) line.length else it + 1 }
                        withStyle(SpanStyle(color = CodeString)) { append(line.substring(i, end)) }
                        i = end
                    }
                    ch.isDigit() -> {
                        var end = i
                        while (end < line.length && (line[end].isDigit() || line[end] == '.')) end++
                        withStyle(SpanStyle(color = CodeNumber)) { append(line.substring(i, end)) }
                        i = end
                    }
                    ch.isLetter() || ch == '_' -> {
                        var end = i
                        while (end < line.length && (line[end].isLetterOrDigit() || line[end] == '_')) end++
                        val word = line.substring(i, end)
                        if (word in CODE_KEYWORDS) {
                            withStyle(SpanStyle(color = CodeKeyword, fontWeight = FontWeight.SemiBold)) { append(word) }
                        } else {
                            append(word)
                        }
                        i = end
                    }
                    else -> {
                        append(ch)
                        i++
                    }
                }
            }
        }
    }
}

@Composable
fun RichMarkdownContent(
    markdown: String,
    textColor: Color = MaterialTheme.colorScheme.onSurface,
    copyLabel: String = "Copy",
    copiedLabel: String = "Copied",
    modifier: Modifier = Modifier
) {
    val blocks = remember(markdown) { parseMarkdownBlocks(markdown) }
    val primary = MaterialTheme.colorScheme.primary
    val inlineCodeBg = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.8f)

    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        blocks.forEach { block ->
            when (block) {
                is MdBlock.Heading -> {
                    val style = when (block.level) {
                        1 -> MaterialTheme.typography.titleLarge
                        2 -> MaterialTheme.typography.titleMedium
                        else -> MaterialTheme.typography.labelLarge
                    }
                    Text(
                        text = formatInlineMarkdown(block.text, primary, inlineCodeBg),
                        style = style.copy(fontWeight = FontWeight.Bold),
                        color = primary
                    )
                }
                is MdBlock.Quote -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.25f), RoundedCornerShape(10.dp))
                            .padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .width(3.dp)
                                .height(28.dp)
                                .background(primary, RoundedCornerShape(2.dp))
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = formatInlineMarkdown(block.text, primary, inlineCodeBg),
                            style = MaterialTheme.typography.bodyMedium,
                            color = textColor.copy(alpha = 0.9f)
                        )
                    }
                }
                is MdBlock.CodeBlock -> {
                    CodeBlockCard(
                        language = block.language,
                        code = block.code,
                        copyLabel = copyLabel,
                        copiedLabel = copiedLabel
                    )
                }
                is MdBlock.MathBlock -> {
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.35f),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.3f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Rounded.Functions, contentDescription = "LaTeX", tint = MaterialTheme.colorScheme.secondary, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = convertBasicLatexSymbols(block.latex),
                                fontFamily = JetBrainsMonoFamily,
                                fontSize = 14.sp,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
                is MdBlock.ChartBlock -> {
                    MiniBarChartCard(entries = block.entries)
                }
                is MdBlock.TextBlock -> {
                    val trimmed = block.line.trimStart()
                    val displayLine = if (trimmed.startsWith("- ") || trimmed.startsWith("* ")) {
                        "• ${trimmed.drop(2)}"
                    } else block.line
                    Text(
                        text = formatInlineMarkdown(displayLine, primary, inlineCodeBg),
                        style = MaterialTheme.typography.bodyLarge,
                        color = textColor
                    )
                }
            }
        }
    }
}

@Composable
private fun CodeBlockCard(
    language: String,
    code: String,
    copyLabel: String,
    copiedLabel: String
) {
    val context = LocalContext.current
    var copied by remember { mutableStateOf(false) }

    Surface(
        color = CodeBgDark,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, Color(0xFF263554)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF111A2E))
                    .padding(horizontal = 12.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Code, contentDescription = null, tint = CodeKeyword, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = language.uppercase(),
                        fontFamily = JetBrainsMonoFamily,
                        fontSize = 11.sp,
                        color = Color(0xFF94A3B8)
                    )
                }
                IconButton(
                    onClick = {
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cm.setPrimaryClip(ClipData.newPlainText("code", code))
                        copied = true
                    }
                ) {
                    Icon(
                        imageVector = if (copied) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
                        contentDescription = if (copied) copiedLabel else copyLabel,
                        tint = if (copied) Color(0xFF34D399) else Color(0xFFCBD5E1),
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(12.dp)
            ) {
                Text(
                    text = highlightSyntax(code),
                    fontFamily = JetBrainsMonoFamily,
                    fontSize = 12.5.sp,
                    lineHeight = 18.sp,
                    color = Color(0xFFE2E8F0)
                )
            }
        }
    }
}

@Composable
private fun MiniBarChartCard(entries: List<Pair<String, Float>>) {
    val maxVal = (entries.maxOfOrNull { it.second } ?: 1f).coerceAtLeast(1f)
    val primary = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.secondary
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            entries.forEachIndexed { idx, (label, value) ->
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Text(label.take(14), style = MaterialTheme.typography.labelMedium, modifier = Modifier.width(88.dp))
                    Canvas(modifier = Modifier.weight(1f).height(14.dp)) {
                        drawRoundRect(
                            color = primary.copy(alpha = 0.14f),
                            size = Size(size.width, size.height),
                            cornerRadius = CornerRadius(7f, 7f)
                        )
                        val barW = (value / maxVal).coerceIn(0f, 1f) * size.width
                        drawRoundRect(
                            color = if (idx % 2 == 0) primary else secondary,
                            topLeft = Offset.Zero,
                            size = Size(barW, size.height),
                            cornerRadius = CornerRadius(7f, 7f)
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Text("${value.toInt()}", fontFamily = JetBrainsMonoFamily, fontSize = 11.sp)
                }
            }
        }
    }
}
