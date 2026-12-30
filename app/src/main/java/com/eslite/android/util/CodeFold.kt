package com.eslite.android.util

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.ParagraphStyle
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextIndent
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp

/**
 * 代码折叠：按花括号 / 缩进识别可折叠块，并在视觉层隐藏折叠行。
 * 行号由上游 LineNumberTransformation 生成，因此折叠后仍保留原始行号（跳号可见）。
 * 提供完整双向 OffsetMapping，光标点击占位行会映射到该块标题行首（点击即展开）。
 */

/** 折叠区间：startLine 为标题行（显示占位），startLine+1..endLine 为隐藏行，均为 0-based */
data class FoldRegion(val startLine: Int, val endLine: Int) {
    val hiddenLines: Int get() = endLine - startLine
    fun containsLine(line: Int): Boolean = line in startLine..endLine
}

private val BRACE_EXTS = setOf(
    "kt", "kts", "java", "js", "jsx", "ts", "tsx", "json", "c", "h", "cpp", "hpp",
    "cc", "go", "rs", "swift", "dart", "css", "scss", "less", "gradle", "groovy",
    "php", "scala", "sql",
)
private val INDENT_EXTS = setOf("py", "yaml", "yml", "rb")

/** 根据扩展名计算可折叠块（纯逻辑，便于单测） */
internal fun computeFoldRegions(content: String, extension: String): List<FoldRegion> {
    if (content.isEmpty()) return emptyList()
    val lines = content.split('\n')
    return when (extension.lowercase()) {
        in INDENT_EXTS -> indentRegions(lines, colonOnly = true)
        in BRACE_EXTS -> innermost(braceRegions(content, lines))
        else -> emptyList() // 纯文本不做折叠，避免误伤
    }
}

/** 花括号配对扫描：跳过字符串与注释，只保留最内层块（保证区间互不重叠） */
private fun braceRegions(content: String, lines: List<String>): List<FoldRegion> {
    val stack = ArrayDeque<Int>()
    val raw = ArrayList<FoldRegion>()
    var line = 0
    var i = 0
    val n = content.length
    var quote: Char? = null
    var escaped = false

    while (i < n) {
        val c = content[i]
        if (c == '\n') {
            line++
            i++
            quote = null
            escaped = false
            continue
        }
        if (quote != null) {
            if (escaped) escaped = false
            else when (c) {
                '\\' -> escaped = true
                quote -> quote = null
            }
            i++
            continue
        }
        if (c == '"' || c == '\'' || c == '`') {
            quote = c
            i++
            continue
        }
        // 行注释
        if (c == '/' && i + 1 < n && content[i + 1] == '/') {
            while (i < n && content[i] != '\n') i++
            continue
        }
        // 块注释
        if (c == '/' && i + 1 < n && content[i + 1] == '*') {
            i += 2
            while (i + 1 < n && !(content[i] == '*' && content[i + 1] == '/')) {
                if (content[i] == '\n') line++
                i++
            }
            i = minOf(i + 2, n)
            continue
        }
        when (c) {
            '{' -> stack.addLast(line)
            '}' -> {
                val open = stack.removeLastOrNull()
                if (open != null && open < line) raw.add(FoldRegion(open, line))
            }
        }
        i++
    }
    return raw
}

/** 缩进块折叠（Python / YAML）：以 ':' 结尾的行，折叠其后缩进更深的连续行 */
private fun indentRegions(lines: List<String>, colonOnly: Boolean): List<FoldRegion> {
    val raw = ArrayList<FoldRegion>()
    val indents = lines.map { s -> s.takeWhile { it == ' ' || it == '\t' }.length }
    for (i in lines.indices) {
        val t = lines[i].trim()
        if (t.isEmpty() || t.startsWith("#") || t.startsWith("//")) continue
        val isHeader = if (colonOnly) t.endsWith(":") else t.endsWith(":") || t.endsWith("{")
        if (!isHeader) continue
        val base = indents[i]
        var j = i + 1
        while (j < lines.size) {
            if (lines[j].trim().isNotEmpty() && indents[j] <= base) break
            j++
        }
        val last = j - 1
        if (last > i) raw.add(FoldRegion(i, last))
    }
    return innermost(raw)
}

/** 去掉被其他区间完全包含的区间，只保留最内层，保证折叠区间互不重叠 */
private fun innermost(regions: List<FoldRegion>): List<FoldRegion> {
    if (regions.size <= 1) return regions.sortedBy { it.startLine }
    val drop = BooleanArray(regions.size)
    for (i in regions.indices) {
        val a = regions[i]
        for (j in regions.indices) {
            if (i == j) continue
            val b = regions[j]
            val strictlyInside = b.startLine >= a.startLine && b.endLine <= a.endLine &&
                (b.startLine > a.startLine || b.endLine < a.endLine || j < i)
            if (strictlyInside) {
                drop[i] = true
                break
            }
        }
    }
    return regions.filterIndexed { i, _ -> !drop[i] }.sortedBy { it.startLine }
}

private class FoldSegment(
    val displayStart: Int,
    val displayEnd: Int,
    val originalStart: Int,
    val originalEnd: Int,
    val isPlaceholder: Boolean,
    val placeholderTextEnd: Int = displayEnd,
)

/**
 * 折叠视觉变换：
 * - upstream 应已生成行号与语法高亮（行数与原文一致）
 * - 折叠块首行替换为「▶ ⋯ N 行 ⋯」占位（保留原行号），其余行隐藏
 * - 光标落在占位行时映射回标题行行首，UI 据此自动展开
 * - 续行缩进由 restLineIndent 透传，避免自动换行时与行号栏重叠
 */
class FoldTransformation(
    private val upstream: VisualTransformation,
    private val folded: List<FoldRegion>,
    private val placeholderStyle: SpanStyle,
    private val includeLineNumbers: Boolean = true,
    private val restLineIndent: TextUnit = 0.sp,
) : VisualTransformation {

    override fun filter(text: AnnotatedString): TransformedText {
        val up = upstream.filter(text)
        val src = up.text
        val n = src.length
        if (folded.isEmpty() || n == 0) return up

        val starts = ArrayList<Int>()
        starts.add(0)
        for (i in 0 until n) if (src[i] == '\n') starts.add(i + 1)
        val lineCount = starts.size
        val width = lineCount.toString().length

        val foldByStart = folded.filter { it.startLine in 0 until lineCount }
            .associateBy { it.startLine }
        val hiddenLines = HashSet<Int>()
        foldByStart.values.forEach { r ->
            for (li in (r.startLine + 1)..minOf(r.endLine, lineCount - 1)) hiddenLines.add(li)
        }
        if (foldByStart.isEmpty()) return up

        val lineContentEnd: (Int) -> Int = { li ->
            if (li < lineCount - 1) starts[li + 1] - 1 else n
        }
        val lineFullEnd: (Int) -> Int = { li ->
            if (li < lineCount - 1) starts[li + 1] else n
        }

        val builder = AnnotatedString.Builder()
        val segments = ArrayList<FoldSegment>()

        for (li in 0 until lineCount) {
            val region = foldByStart[li]
            when {
                region != null -> {
                    val hidden = minOf(region.endLine, lineCount - 1) - li
                    val label = if (includeLineNumbers) {
                        "${(li + 1).toString().padStart(width)} │ ▶ ⋯ $hidden 行 ⋯"
                    } else {
                        "▶ ⋯ $hidden 行 ⋯"
                    }
                    val dStart = builder.length
                    builder.append(label)
                    builder.addStyle(placeholderStyle, dStart, builder.length)
                    val textEnd = builder.length
                    if (li < lineCount - 1) builder.append('\n')
                    segments.add(
                        FoldSegment(
                            displayStart = dStart,
                            displayEnd = builder.length,
                            originalStart = starts[li],
                            originalEnd = lineFullEnd(minOf(region.endLine, lineCount - 1)),
                            isPlaceholder = true,
                            placeholderTextEnd = textEnd,
                        )
                    )
                }
                li in hiddenLines -> {
                    // 隐藏行：不输出到显示文本
                }
                else -> {
                    val dStart = builder.length
                    val lStart = starts[li]
                    val lEnd = lineContentEnd(li)
                    builder.append(src.text, lStart, lEnd)
                    val shift = dStart - lStart
                    for (sp in src.spanStyles) {
                        if (sp.end > lStart && sp.start < lEnd) {
                            val s = maxOf(sp.start, lStart) + shift
                            val e = minOf(sp.end, lEnd) + shift
                            builder.addStyle(sp.item, s, e)
                        }
                    }
                    if (li < lineCount - 1) builder.append('\n')
                    segments.add(
                        FoldSegment(
                            displayStart = dStart,
                            displayEnd = builder.length,
                            originalStart = lStart,
                            originalEnd = lineFullEnd(li),
                            isPlaceholder = false,
                        )
                    )
                }
            }
        }

        // 折叠重建文本会丢弃上游 paragraphStyles，需重新施加续行缩进
        if (restLineIndent.value > 0f && builder.length > 0) {
            builder.addStyle(
                ParagraphStyle(textIndent = TextIndent(firstLine = 0.sp, restLine = restLineIndent)),
                0,
                builder.length,
            )
        }

        val displayLen = builder.length
        val displayToUp = IntArray(displayLen + 1)
        val upToDisplay = IntArray(n + 1)
        for (seg in segments) {
            if (seg.isPlaceholder) {
                for (d in seg.displayStart..seg.displayEnd) displayToUp[d] = seg.originalStart
                for (u in seg.originalStart..seg.originalEnd) upToDisplay[u] = seg.placeholderTextEnd
            } else {
                val len = seg.displayEnd - seg.displayStart
                for (k in 0..len) {
                    displayToUp[seg.displayStart + k] = seg.originalStart + k
                    upToDisplay[seg.originalStart + k] = seg.displayStart + k
                }
            }
        }
        val foldMapping = object : OffsetMapping {
            override fun originalToTransformed(offset: Int): Int =
                upToDisplay[offset.coerceIn(0, n)]
            override fun transformedToOriginal(offset: Int): Int =
                displayToUp[offset.coerceIn(0, displayLen)]
        }
        val upMapping = up.offsetMapping
        val composed = object : OffsetMapping {
            override fun originalToTransformed(offset: Int): Int =
                foldMapping.originalToTransformed(upMapping.originalToTransformed(offset))
            override fun transformedToOriginal(offset: Int): Int =
                upMapping.transformedToOriginal(foldMapping.transformedToOriginal(offset))
        }
        return TransformedText(builder.toAnnotatedString(), composed)
    }
}
