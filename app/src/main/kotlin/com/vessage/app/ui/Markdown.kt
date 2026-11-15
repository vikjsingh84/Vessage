package com.vessage.app.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.sp

private val inline = Regex("""\[([^\]]+)]\((https?://[^)\s]+)\)|(https?://[^\s<>)\]]+)|`([^`]+)`|\*\*(.+?)\*\*|(?<![*\w])\*(?!\s)(.+?)(?<!\s)\*(?![*\w])""")
private val heading = Regex("""^(#{1,6})\s+(.*)$""")
private val bullet = Regex("""^(\s*)[-*+]\s+(.*)$""")
private val numbered = Regex("""^(\s*)(\d+)[.)]\s+(.*)$""")

fun renderMarkdown(source: String, linkColor: Color, codeBackground: Color): AnnotatedString = buildAnnotatedString {
    val linkStyle = TextLinkStyles(SpanStyle(color = linkColor, textDecoration = TextDecoration.Underline))
    var fenced = false
    source.lines().forEachIndexed { index, raw ->
        if (index > 0) append("\n")
        if (raw.trimStart().startsWith("```")) {
            fenced = !fenced
            return@forEachIndexed
        }
        if (fenced) {
            withStyle(SpanStyle(fontFamily = FontFamily.Monospace, fontSize = 14.sp, background = codeBackground)) { append(raw) }
            return@forEachIndexed
        }
        val h = heading.matchEntire(raw)
        val b = bullet.matchEntire(raw)
        val n = numbered.matchEntire(raw)
        when {
            h != null -> withStyle(SpanStyle(fontWeight = FontWeight.Bold, fontSize = (22 - h.groupValues[1].length * 1.5f).sp)) { inlineText(h.groupValues[2], linkStyle, codeBackground) }
            b != null -> { append(b.groupValues[1]); append("•  "); inlineText(b.groupValues[2], linkStyle, codeBackground) }
            n != null -> { append(n.groupValues[1]); append(n.groupValues[2]); append(".  "); inlineText(n.groupValues[3], linkStyle, codeBackground) }
            else -> inlineText(raw, linkStyle, codeBackground)
        }
    }
}

private fun AnnotatedString.Builder.inlineText(text: String, linkStyle: TextLinkStyles, codeBackground: Color) {
    var cursor = 0
    for (m in inline.findAll(text)) {
        append(text.substring(cursor, m.range.first))
        cursor = m.range.last + 1
        val g = m.groups
        when {
            g[1] != null -> withLink(LinkAnnotation.Url(g[2]!!.value, linkStyle)) { append(g[1]!!.value) }
            g[3] != null -> {
                val url = g[3]!!.value.trimEnd('.', ',', ';', ':', '!', '?')
                withLink(LinkAnnotation.Url(url, linkStyle)) { append(url) }
                append(g[3]!!.value.substring(url.length))
            }
            g[4] != null -> withStyle(SpanStyle(fontFamily = FontFamily.Monospace, background = codeBackground)) { append(g[4]!!.value) }
            g[5] != null -> withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(g[5]!!.value) }
            g[6] != null -> withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { append(g[6]!!.value) }
        }
    }
    append(text.substring(cursor))
}
