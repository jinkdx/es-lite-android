package com.eslite.android.util

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.ParagraphStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextIndent
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp

/**
 * 轻量语法高亮：手写单遍词法扫描器，零第三方依赖。
 * 相比初版扩展了 token 分类：键/属性名、布尔字面量、运算符、标点、XML 标签、函数名，
 * 解决 JSON 键值同为字符串导致颜色一致的问题。
 * 通过 VisualTransformation 叠加在可编辑文本上，OffsetMapping.Identity 保证光标位置不变。
 */

/** 语言定义 */
data class LangDef(
    val label: String,
    val keywords: Set<String>,
    val types: Set<String> = emptySet(),
    val lineComment: String? = null,      // 如 // 或 #
    val blockComment: Pair<String, String>? = null, // 如 /* */
    val caseSensitive: Boolean = true,
    val jsonMode: Boolean = false,        // 字符串后跟 ':' 视为键（JSON）
    val markupMode: Boolean = false,      // XML/HTML 标签与属性
    val propertyColon: Boolean = false,   // 标识符后跟 ':' 视为属性名（YAML/CSS）
    val functionCalls: Boolean = true,    // 标识符后跟 '(' 视为函数名
)

/** token 着色 */
data class HighlightPalette(
    val keyword: Color,
    val type: Color,
    val string: Color,
    val property: Color,
    val comment: Color,
    val number: Color,
    val boolean: Color,
    val annotation: Color,
    val operator: Color,
    val punctuation: Color,
    val tag: Color,
    val function: Color,
) {
    companion object {
        // 暗色主题（One Dark 风格）
        val DARK = HighlightPalette(
            keyword = Color(0xFFC678DD),
            type = Color(0xFF61AFEF),
            string = Color(0xFF98C379),
            property = Color(0xFFE5C07B),
            comment = Color(0xFF7F848E),
            number = Color(0xFFD19A66),
            boolean = Color(0xFFD19A66),
            annotation = Color(0xFF56B6C2),
            operator = Color(0xFF56B6C2),
            punctuation = Color(0xFFABB2BF),
            tag = Color(0xFFE06C75),
            function = Color(0xFF61AFEF),
        )
        // 亮色主题（对比度更高的深色字）
        val LIGHT = HighlightPalette(
            keyword = Color(0xFF9C27B0),
            type = Color(0xFF1565C0),
            string = Color(0xFF2E7D32),
            property = Color(0xFFB8860B),
            comment = Color(0xFF78909C),
            number = Color(0xFFEF6C00),
            boolean = Color(0xFFEF6C00),
            annotation = Color(0xFF00838F),
            operator = Color(0xFFC2185B),
            punctuation = Color(0xFF607D8B),
            tag = Color(0xFFC62828),
            function = Color(0xFF1565C0),
        )
    }
}

private enum class TokenKind {
    KEYWORD, TYPE, STRING, PROPERTY, COMMENT, NUMBER, BOOLEAN,
    ANNOTATION, OPERATOR, PUNCTUATION, TAG, FUNCTION
}

private val BOOLEAN_WORDS = setOf(
    "true", "false", "null", "nil", "none", "undefined", "yes", "no", "on", "off"
)

/** 语言注册表：按扩展名匹配 */
object Languages {
    private fun set(vararg words: String) = words.toSet()

    val KOTLIN = LangDef(
        "Kotlin",
        keywords = set("fun", "val", "var", "class", "object", "interface", "data", "sealed", "enum",
            "annotation", "typealias", "when", "if", "else", "for", "while", "do", "break", "continue",
            "return", "throw", "try", "catch", "finally", "import", "package", "override", "open",
            "private", "public", "internal", "protected", "abstract", "final", "companion", "init",
            "constructor", "by", "lazy", "lateinit", "vararg", "reified", "inline", "noinline",
            "crossinline", "tailrec", "operator", "infix", "suspend", "is", "in", "as", "null",
            "true", "false", "this", "super", "where", "expect", "actual"),
        types = set("String", "Int", "Long", "Float", "Double", "Boolean", "Unit", "Any", "List",
            "MutableList", "Map", "MutableMap", "Set", "MutableSet", "Array", "Char", "Byte", "Short",
            "UByte", "UShort", "UInt", "ULong", "Nothing"),
        lineComment = "//", blockComment = "/*" to "*/",
    )
    val JAVA = LangDef(
        "Java",
        keywords = set("public", "private", "protected", "class", "interface", "enum", "static", "final",
            "void", "return", "if", "else", "for", "while", "do", "break", "continue", "new", "import",
            "package", "extends", "implements", "this", "super", "null", "true", "false", "try", "catch",
            "finally", "throw", "throws", "switch", "case", "default", "abstract", "synchronized",
            "volatile", "transient", "instanceof", "assert"),
        types = set("String", "int", "long", "float", "double", "boolean", "char", "byte", "short",
            "Integer", "Long", "Double", "Boolean", "Object", "void"),
        lineComment = "//", blockComment = "/*" to "*/",
    )
    val JS = LangDef(
        "JavaScript",
        keywords = set("function", "var", "let", "const", "if", "else", "for", "while", "do", "break",
            "continue", "return", "class", "new", "import", "export", "from", "default", "async", "await",
            "this", "null", "undefined", "true", "false", "typeof", "instanceof", "switch", "case",
            "try", "catch", "finally", "throw", "delete", "in", "of", "yield", "static", "get", "set"),
        types = set("String", "Number", "Boolean", "Object", "Array", "Function", "Promise", "Map", "Set"),
        lineComment = "//", blockComment = "/*" to "*/",
    )
    val PYTHON = LangDef(
        "Python",
        keywords = set("def", "class", "if", "elif", "else", "for", "while", "return", "import", "from",
            "as", "with", "try", "except", "finally", "raise", "pass", "break", "continue", "lambda",
            "None", "True", "False", "and", "or", "not", "in", "is", "global", "nonlocal", "yield",
            "async", "await", "assert", "del"),
        types = set("int", "str", "float", "bool", "list", "dict", "set", "tuple", "bytes", "object"),
        lineComment = "#",
    )
    val JSON = LangDef(
        "JSON",
        keywords = set("true", "false", "null"),
        jsonMode = true, functionCalls = false,
    )
    val XML = LangDef(
        "XML/HTML",
        keywords = emptySet(),
        blockComment = "<!--" to "-->", markupMode = true, functionCalls = false,
    )
    val CSS = LangDef(
        "CSS",
        keywords = set("important", "inherit", "initial", "unset", "auto", "none"),
        blockComment = "/*" to "*/", propertyColon = true, functionCalls = false,
    )
    val SQL = LangDef(
        "SQL",
        keywords = set("select", "from", "where", "insert", "into", "values", "update", "set", "delete",
            "create", "table", "drop", "alter", "join", "left", "right", "inner", "outer", "on", "as",
            "and", "or", "not", "null", "is", "in", "like", "between", "order", "by", "group", "having",
            "limit", "offset", "distinct", "union", "all", "primary", "key", "foreign", "references",
            "default", "index", "view", "begin", "commit", "rollback"),
        types = set("int", "varchar", "text", "date", "datetime", "decimal", "float", "boolean", "blob"),
        lineComment = "--", blockComment = "/*" to "*/", caseSensitive = false,
    )
    val SHELL = LangDef(
        "Shell",
        keywords = set("if", "then", "else", "elif", "fi", "for", "in", "do", "done", "while", "case",
            "esac", "function", "return", "export", "local", "echo", "cd", "set", "source", "exit"),
        lineComment = "#",
    )
    val YAML = LangDef(
        "YAML",
        keywords = set("true", "false", "null", "yes", "no", "on", "off"),
        lineComment = "#", caseSensitive = false, propertyColon = true, functionCalls = false,
    )
    val C = LangDef(
        "C/C++",
        keywords = set("if", "else", "for", "while", "do", "break", "continue", "return", "switch",
            "case", "default", "struct", "union", "enum", "typedef", "static", "const", "void",
            "include", "define", "ifdef", "ifndef", "endif", "class", "public", "private", "protected",
            "namespace", "template", "typename", "new", "delete", "this", "virtual", "override", "nullptr",
            "true", "false", "auto", "sizeof"),
        types = set("int", "long", "float", "double", "char", "short", "unsigned", "signed", "bool",
            "string", "vector", "map", "size_t"),
        lineComment = "//", blockComment = "/*" to "*/",
    )
    val GO = LangDef(
        "Go",
        keywords = set("func", "var", "const", "type", "struct", "interface", "package", "import", "if",
            "else", "for", "range", "switch", "case", "default", "return", "defer", "go", "chan",
            "map", "nil", "true", "false", "break", "continue", "fallthrough"),
        types = set("string", "int", "int64", "float64", "bool", "byte", "rune", "error", "uint"),
        lineComment = "//", blockComment = "/*" to "*/",
    )
    val RUST = LangDef(
        "Rust",
        keywords = set("fn", "let", "mut", "const", "static", "struct", "enum", "impl", "trait", "mod",
            "use", "pub", "if", "else", "for", "while", "loop", "match", "return", "break", "continue",
            "as", "ref", "move", "self", "Self", "super", "crate", "true", "false", "where", "dyn"),
        types = set("String", "str", "i8", "i16", "i32", "i64", "u8", "u32", "u64", "f32", "f64", "bool", "usize", "Vec", "Option", "Result"),
        lineComment = "//", blockComment = "/*" to "*/",
    )
    val MARKDOWN = LangDef(
        "Markdown",
        keywords = emptySet(), functionCalls = false,
    )

    /** 按扩展名匹配语言，未知返回 null（纯文本） */
    fun forExtension(ext: String): LangDef? {
        if (ext.isBlank()) return null
        return when (ext.lowercase()) {
            "kt", "kts" -> KOTLIN
            "java" -> JAVA
            "js", "jsx", "mjs", "cjs" -> JS
            "ts", "tsx" -> JS
            "py", "pyw" -> PYTHON
            "json", "jsonc" -> JSON
            "xml", "html", "htm", "svg", "xhtml" -> XML
            "css", "scss", "less" -> CSS
            "sql" -> SQL
            "sh", "bash", "zsh" -> SHELL
            "yml", "yaml" -> YAML
            "c", "h", "cpp", "hpp", "cc", "cxx" -> C
            "go" -> GO
            "rs" -> RUST
            "md", "markdown" -> MARKDOWN
            else -> null
        }
    }
}

/** 词法扫描器 + 着色 */
class SyntaxHighlighter(
    private val lang: LangDef?,
    private val palette: HighlightPalette,
) {
    /** 单遍扫描：把纯文本转成带颜色的 AnnotatedString */
    fun highlight(source: String): AnnotatedString {
        if (lang == null || source.isEmpty()) return AnnotatedString(source)

        // 必须用文本初始化（Builder(text)），而非 capacity 构造，否则 text 为空、仅剩样式
        val builder = AnnotatedString.Builder(source)
        val n = source.length
        var i = 0
        var inTag = false

        while (i < n) {
            val c = source[i]

            // 1) 行注释
            if (lang.lineComment != null && source.startsWith(lang.lineComment, i)) {
                val end = source.indexOf('\n', i).let { if (it < 0) n else it }
                builder.addStyle(styleOf(TokenKind.COMMENT), i, end)
                i = end
                continue
            }

            // 2) 块注释
            val bc = lang.blockComment
            if (bc != null && source.startsWith(bc.first, i)) {
                val close = source.indexOf(bc.second, i + bc.first.length)
                val end = if (close < 0) n else close + bc.second.length
                builder.addStyle(styleOf(TokenKind.COMMENT), i, end)
                i = end
                continue
            }

            // 3) 字符串：单引号/双引号/反引号，处理转义与三引号。
            //    JSON 中后跟 ':' 的字符串是键，用 PROPERTY 色，与字符串值区分。
            if (c == '"' || c == '\'' || c == '`') {
                var end = i + 1
                if (end + 1 < n && source[end] == c && source[end + 1] == c) {
                    end += 2
                    val close = source.indexOf("$c$c$c", end)
                    end = if (close < 0) n else close + 3
                } else {
                    while (end < n) {
                        when (source[end]) {
                            '\\' -> end += 2
                            '\n' -> break
                            c -> { end += 1; break }
                            else -> end += 1
                        }
                    }
                }
                val safeEnd = end.coerceAtMost(n)
                val kind = if (lang.jsonMode && nextNonSpaceIs(source, safeEnd, n, ':'))
                    TokenKind.PROPERTY else TokenKind.STRING
                builder.addStyle(styleOf(kind), i, safeEnd)
                i = safeEnd
                continue
            }

            // 4) 注解（@ 开头）
            if (c == '@' && i + 1 < n && isIdentStart(source[i + 1])) {
                var end = i + 2
                while (end < n && isIdentPart(source[end])) end++
                builder.addStyle(styleOf(TokenKind.ANNOTATION), i, end)
                i = end
                continue
            }

            // 5) XML/HTML 标签开始与结束
            if (lang.markupMode && c == '<') {
                var end = i + 1
                if (end < n && source[end] == '/') end++
                while (end < n && (isIdentPart(source[end]) || source[end] == ':' || source[end] == '-')) end++
                builder.addStyle(styleOf(TokenKind.TAG), i, end)
                i = end
                inTag = true
                continue
            }
            if (lang.markupMode && inTag && (c == '>' || (c == '/' && i + 1 < n && source[i + 1] == '>'))) {
                val end = if (c == '/') i + 2 else i + 1
                builder.addStyle(styleOf(TokenKind.PUNCTUATION), i, end)
                i = end
                inTag = false
                continue
            }

            // 6) 数字
            if (c.isDigit() || (c == '.' && i + 1 < n && source[i + 1].isDigit())) {
                var end = i + 1
                while (end < n) {
                    val d = source[end]
                    if (d.isDigit() || d == '_' || d == '.' ||
                        (d in 'a'..'f') || (d in 'A'..'F') || d == 'x' || d == 'X' ||
                        d == 'e' || d == 'E' || d == 'p' || d == 'P' ||
                        ((d == '+' || d == '-') && end > i && source[end - 1] in "eEpP")) {
                        end += 1
                    } else break
                }
                builder.addStyle(styleOf(TokenKind.NUMBER), i, end)
                i = end
                continue
            }

            // 7) 标识符：布尔字面量 / 关键字 / 类型 / 属性名 / 函数名
            if (isIdentStart(c)) {
                var end = i + 1
                while (end < n && isIdentPart(source[end])) end++
                val word = source.substring(i, end)
                val key = if (lang.caseSensitive) word else word.lowercase()
                val colonFollow = nextNonSpaceIs(source, end, n, ':')
                val parenFollow = nextNonSpaceIs(source, end, n, '(')
                val eqFollow = nextNonSpaceIs(source, end, n, '=')
                val kind = when {
                    word.lowercase() in BOOLEAN_WORDS -> TokenKind.BOOLEAN
                    word in lang.keywords || key in lang.keywords -> TokenKind.KEYWORD
                    word in lang.types || key in lang.types -> TokenKind.TYPE
                    lang.markupMode && inTag && eqFollow -> TokenKind.PROPERTY
                    lang.propertyColon && colonFollow -> TokenKind.PROPERTY
                    lang.functionCalls && parenFollow -> TokenKind.FUNCTION
                    else -> null
                }
                if (kind != null) builder.addStyle(styleOf(kind), i, end)
                i = end
                continue
            }

            // 8) 运算符
            if (c in OPERATOR_CHARS) {
                var end = i + 1
                while (end < n && source[end] in OPERATOR_CHARS) end++
                builder.addStyle(styleOf(TokenKind.OPERATOR), i, end)
                i = end
                continue
            }

            // 9) 标点
            if (c in PUNCTUATION_CHARS) {
                builder.addStyle(styleOf(TokenKind.PUNCTUATION), i, i + 1)
                i += 1
                continue
            }

            i++
        }

        return builder.toAnnotatedString()
    }

    private fun styleOf(kind: TokenKind): SpanStyle = when (kind) {
        TokenKind.KEYWORD -> SpanStyle(color = palette.keyword)
        TokenKind.TYPE -> SpanStyle(color = palette.type)
        TokenKind.STRING -> SpanStyle(color = palette.string)
        TokenKind.PROPERTY -> SpanStyle(color = palette.property)
        TokenKind.COMMENT -> SpanStyle(color = palette.comment, fontStyle = FontStyle.Italic)
        TokenKind.NUMBER -> SpanStyle(color = palette.number)
        TokenKind.BOOLEAN -> SpanStyle(color = palette.boolean, fontStyle = FontStyle.Italic)
        TokenKind.ANNOTATION -> SpanStyle(color = palette.annotation)
        TokenKind.OPERATOR -> SpanStyle(color = palette.operator)
        TokenKind.PUNCTUATION -> SpanStyle(color = palette.punctuation)
        TokenKind.TAG -> SpanStyle(color = palette.tag)
        TokenKind.FUNCTION -> SpanStyle(color = palette.function)
    }

    private fun nextNonSpaceIs(source: String, from: Int, n: Int, expected: Char): Boolean {
        var k = from
        while (k < n && (source[k] == ' ' || source[k] == '\t')) k++
        return k < n && source[k] == expected
    }

    private fun isIdentStart(c: Char) = c == '_' || c.isLetter()
    private fun isIdentPart(c: Char) = c == '_' || c.isLetterOrDigit()

    private companion object {
        const val OPERATOR_CHARS = "=+-*/%<>!&|^~?"
        const val PUNCTUATION_CHARS = "{}[]();,.:"
    }
}

/** 把高亮叠加到可编辑文本上，光标偏移保持不变 */
class HighlightTransformation(
    private val highlighter: SyntaxHighlighter?,
) : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        if (highlighter == null || text.text.isEmpty()) {
            return TransformedText(text, OffsetMapping.Identity)
        }
        return TransformedText(highlighter.highlight(text.text), OffsetMapping.Identity)
    }
}

/**
 * 行号转换器：在（可选的上游高亮）文本每行前插入 "行号 │ "。
 * 与高亮处于同一文本布局，滚动/换行天然对齐；提供 OffsetMapping 保证光标落点正确。
 */
class LineNumberTransformation(
    private val upstream: VisualTransformation? = null,
    private val gutterColor: Color = Color.Gray,
    private val restLineIndent: TextUnit = 0.sp,
) : VisualTransformation {
    private val gutterStyle = SpanStyle(color = gutterColor, fontFamily = FontFamily.Monospace)

    override fun filter(text: AnnotatedString): TransformedText {
        val up = upstream?.filter(text) ?: TransformedText(text, OffsetMapping.Identity)
        val src = up.text
        val n = src.length

        val starts = mutableListOf(0)
        for (i in 0 until n) if (src[i] == '\n') starts.add(i + 1)
        val lineCount = starts.size
        val last = lineCount - 1
        val width = lineCount.toString().length
        val prefixLen = width + 3 // "12 │ "
        val prefix: (Int) -> String = { (it + 1).toString().padStart(width) + " │ " }

        val builder = AnnotatedString.Builder()
        val transformedStarts = IntArray(lineCount)
        for (li in 0 until lineCount) {
            transformedStarts[li] = builder.length
            val ps = builder.length
            builder.append(prefix(li))
            builder.addStyle(gutterStyle, ps, builder.length)

            val lineStart = starts[li]
            val lineEnd = if (li < last) starts[li + 1] - 1 else n
            val shift = builder.length
            builder.append(src.text, lineStart, lineEnd)
            // 复制上游 spanStyles 并按当前行裁剪、平移
            for (sp in src.spanStyles) {
                if (sp.end > lineStart && sp.start < lineEnd) {
                    val s = maxOf(sp.start, lineStart) - lineStart + shift
                    val e = minOf(sp.end, lineEnd) - lineStart + shift
                    builder.addStyle(sp.item, s, e)
                }
            }
            if (li < last) builder.append('\n')
        }
        // 软换行的续行缩进一个行号栏宽度，避免长行内容与左侧行号重叠
        if (restLineIndent.value > 0f && builder.length > 0) {
            builder.addStyle(
                ParagraphStyle(textIndent = TextIndent(firstLine = 0.sp, restLine = restLineIndent)),
                0,
                builder.length,
            )
        }

        val output = builder.toAnnotatedString()
        val mapping = object : OffsetMapping {
            override fun originalToTransformed(offset: Int): Int {
                if (offset <= 0) return prefixLen
                if (offset >= n) return transformedStarts[last] + prefixLen + (n - starts[last])
                val li = lineIndexOf(starts, offset)
                return transformedStarts[li] + prefixLen + (offset - starts[li])
            }

            override fun transformedToOriginal(offset: Int): Int {
                if (offset <= 0) return 0
                val li = transformedLineIndexOf(transformedStarts, offset)
                val local = offset - transformedStarts[li]
                if (local <= prefixLen) return starts[li]
                val lineEnd = if (li < last) starts[li + 1] - 1 else n
                val contentLen = lineEnd - starts[li]
                return starts[li] + minOf(local - prefixLen, contentLen)
            }
        }

        // 组合上游映射：外部输入是原始文本偏移，先经上游，再经行号
        val upMapping = up.offsetMapping
        val composed = object : OffsetMapping {
            override fun originalToTransformed(offset: Int) =
                mapping.originalToTransformed(upMapping.originalToTransformed(offset))
            override fun transformedToOriginal(offset: Int) =
                upMapping.transformedToOriginal(mapping.transformedToOriginal(offset))
        }
        return TransformedText(output, composed)
    }

    private fun lineIndexOf(starts: List<Int>, offset: Int): Int {
        var lo = 0
        var hi = starts.lastIndex
        while (lo < hi) {
            val mid = (lo + hi + 1) / 2
            if (starts[mid] <= offset) lo = mid else hi = mid - 1
        }
        return lo
    }

    private fun transformedLineIndexOf(tstarts: IntArray, offset: Int): Int {
        var lo = 0
        var hi = tstarts.lastIndex
        while (lo < hi) {
            val mid = (lo + hi + 1) / 2
            if (tstarts[mid] <= offset) lo = mid else hi = mid - 1
        }
        return lo
    }
}

/**
 * 包装变换链并缓存最近一次 filter 的偏移映射，供编辑器在 onTextLayout 中
 * 获取与当前布局同源的映射，避免为只读光标重复执行全量语法高亮。
 */
class EditorVisualTransformation(
    private val delegate: VisualTransformation,
) : VisualTransformation {
    @Volatile
    private var lastOriginal: String? = null
    @Volatile
    private var lastMapping: OffsetMapping = OffsetMapping.Identity

    override fun filter(text: AnnotatedString): TransformedText {
        val out = delegate.filter(text)
        lastOriginal = text.text
        lastMapping = out.offsetMapping
        return out
    }

    /** 仅当缓存映射对应的原文与当前原文一致时返回，否则应等待下一次布局 */
    fun mappingFor(original: String): OffsetMapping? =
        if (original == lastOriginal) lastMapping else null
}

/**
 * 编辑器统一视觉变换链：语法高亮 → 搜索命中 → 行号 → 折叠。
 * 语法高亮必须在链首，后续转换器均保留上游 spanStyles，避免颜色丢失。
 */
fun buildEditorTransformation(
    lang: LangDef?,
    palette: HighlightPalette,
    matches: List<TextMatch>,
    searchColor: Color,
    gutterColor: Color,
    showLineNumbers: Boolean,
    folded: List<FoldRegion>,
    placeholderStyle: SpanStyle,
    currentMatchIndex: Int = -1,
    currentMatchColor: Color = searchColor,
    restLineIndent: TextUnit = 0.sp,
): EditorVisualTransformation {
    val highlight = HighlightTransformation(lang?.let { SyntaxHighlighter(it, palette) })
    val withSearch = SearchHighlightTransformation(
        matches = matches,
        color = searchColor,
        upstream = highlight,
        currentMatchIndex = currentMatchIndex,
        currentColor = currentMatchColor,
    )
    val base: VisualTransformation = if (showLineNumbers) {
        LineNumberTransformation(
            upstream = withSearch,
            gutterColor = gutterColor,
            restLineIndent = restLineIndent,
        )
    } else {
        withSearch
    }
    val chain: VisualTransformation = if (folded.isEmpty()) {
        base
    } else {
        FoldTransformation(
            upstream = base,
            folded = folded,
            placeholderStyle = placeholderStyle,
            includeLineNumbers = showLineNumbers,
            restLineIndent = restLineIndent,
        )
    }
    return EditorVisualTransformation(chain)
}
