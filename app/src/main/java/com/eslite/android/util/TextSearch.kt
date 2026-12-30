package com.eslite.android.util

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation

/**
 * 文本查找/替换纯逻辑 + 搜索命中高亮转换器（零依赖，便于 JVM 单测）。
 * 匹配区间均为 [start, end) 半开区间。
 */
data class TextMatch(val start: Int, val end: Int)

internal data class SearchOptions(
    val query: String = "",
    val caseSensitive: Boolean = false,
    val wholeWord: Boolean = false,
)

private fun isWordChar(c: Char?): Boolean = c != null && (c.isLetterOrDigit() || c == '_')

/** 查找所有匹配，超过 maxMatches 后停止，防止超大文本卡顿 */
internal fun findMatches(
    text: String,
    options: SearchOptions,
    maxMatches: Int = 5000,
): List<TextMatch> {
    val q = options.query
    if (q.isEmpty() || text.isEmpty()) return emptyList()
    val ignoreCase = !options.caseSensitive
    val out = ArrayList<TextMatch>()
    var from = 0
    while (out.size < maxMatches) {
        val idx = text.indexOf(q, from, ignoreCase = ignoreCase)
        if (idx < 0) break
        val end = idx + q.length
        if (!options.wholeWord ||
            (!isWordChar(text.getOrNull(idx - 1)) && !isWordChar(text.getOrNull(end)))
        ) {
            out.add(TextMatch(idx, end))
        }
        from = idx + maxOf(1, q.length)
    }
    return out
}

/** 替换指定下标的单个匹配，返回新文本 */
internal fun replaceMatch(text: String, match: TextMatch, replacement: String): String =
    text.substring(0, match.start) + replacement + text.substring(match.end)

/** 批量替换所有匹配（按原区间从后往前替换，避免偏移错乱） */
internal fun replaceAllMatches(text: String, matches: List<TextMatch>, replacement: String): String {
    if (matches.isEmpty()) return text
    val sb = StringBuilder(text)
    for (m in matches.asReversed()) {
        sb.replace(m.start, m.end, replacement)
    }
    return sb.toString()
}

/**
 * 搜索命中背景高亮：叠加在语法高亮 / 行号 / 折叠链路上，保留上游 spanStyles。
 * OffsetMapping 为 Identity，不影响光标。
 */
class SearchHighlightTransformation(
    private val matches: List<TextMatch>,
    private val color: Color,
    private val upstream: VisualTransformation? = null,
    private val currentMatchIndex: Int = -1,
    private val currentColor: Color = color,
) : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val up = upstream?.filter(text) ?: TransformedText(text, OffsetMapping.Identity)
        if (matches.isEmpty()) return up
        val builder = AnnotatedString.Builder(up.text)
        val style = SpanStyle(background = color)
        val currentStyle = SpanStyle(background = currentColor)
        val limit = up.text.length
        for (i in matches.indices) {
            val m = matches[i]
            if (m.start >= 0 && m.end <= limit && m.start < m.end) {
                builder.addStyle(if (i == currentMatchIndex) currentStyle else style, m.start, m.end)
            }
        }
        return TransformedText(builder.toAnnotatedString(), up.offsetMapping)
    }
}
