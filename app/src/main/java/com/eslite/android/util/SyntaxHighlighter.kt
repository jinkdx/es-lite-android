package com.eslite.android.util

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation

/**
 * 轻量语法高亮：手写单遍词法扫描器，零第三方依赖。
 * 只识别 5 类 token：关键字、类型/内置、字符串、注释、数字（外加注解）。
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
)

/** token 着色 */
data class HighlightPalette(
    val keyword: Color,
    val type: Color,
    val string: Color,
    val comment: Color,
    val number: Color,
    val annotation: Color,
) {
    companion object {
        // 暗色主题（One Dark 风格）
        val DARK = HighlightPalette(
            keyword = Color(0xFFC678DD),
            type = Color(0xFF61AFEF),
            string = Color(0xFF98C379),
            comment = Color(0xFF7F848E),
            number = Color(0xFFD19A66),
            annotation = Color(0xFFE5C07B),
        )
        // 亮色主题（对比度更高的深色字）
        val LIGHT = HighlightPalette(
            keyword = Color(0xFF9C27B0),
            type = Color(0xFF1565C0),
            string = Color(0xFF2E7D32),
            comment = Color(0xFF78909C),
            number = Color(0xFFEF6C00),
            annotation = Color(0xFF00838F),
        )
    }
}

private enum class TokenKind { KEYWORD, TYPE, STRING, COMMENT, NUMBER, ANNOTATION }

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
        types = emptySet(),
    )
    val XML = LangDef(
        "XML/HTML",
        keywords = emptySet(),
        blockComment = "<!--" to "-->",
    )
    val CSS = LangDef(
        "CSS",
        keywords = set("important", "inherit", "initial", "unset", "auto", "none"),
        blockComment = "/*" to "*/",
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
        lineComment = "#", caseSensitive = false,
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
        keywords = emptySet(),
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

            // 3) 字符串：支持单引号/双引号/反引号，处理转义；支持三引号（Kotlin/Python）
            if (c == '"' || c == '\'' || c == '`') {
                var end = i + 1
                if (end + 1 < n && source[end] == c && source[end + 1] == c) {
                    // 三引号
                    end += 2
                    val close = source.indexOf("$c$c$c", end)
                    end = if (close < 0) n else close + 3
                } else {
                    while (end < n) {
                        when (source[end]) {
                            '\\' -> end += 2              // 跳过转义字符
                            '\n' -> break                  // 字符串不跨行（三引号除外）
                            c -> { end += 1; break }
                            else -> end += 1
                        }
                    }
                }
                builder.addStyle(styleOf(TokenKind.STRING), i, end.coerceAtMost(n))
                i = end.coerceAtMost(n)
                continue
            }

            // 4) 注解（@ 开头，Java/Kotlin/Swift 等）
            if (c == '@' && i + 1 < n && isIdentStart(source[i + 1])) {
                var end = i + 2
                while (end < n && isIdentPart(source[end])) end++
                builder.addStyle(styleOf(TokenKind.ANNOTATION), i, end)
                i = end
                continue
            }

            // 5) 数字：0x 十六进制、普通整数/浮点、科学计数、下划线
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

            // 6) 标识符：关键字 / 类型 / 普通
            if (isIdentStart(c)) {
                var end = i + 1
                while (end < n && isIdentPart(source[end])) end++
                val word = source.substring(i, end)
                val key = if (lang.caseSensitive) word else word.lowercase()
                when {
                    word in lang.keywords -> builder.addStyle(styleOf(TokenKind.KEYWORD), i, end)
                    key in lang.keywords -> builder.addStyle(styleOf(TokenKind.KEYWORD), i, end)
                    word in lang.types -> builder.addStyle(styleOf(TokenKind.TYPE), i, end)
                    key in lang.types -> builder.addStyle(styleOf(TokenKind.TYPE), i, end)
                }
                i = end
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
        TokenKind.COMMENT -> SpanStyle(color = palette.comment, fontStyle = FontStyle.Italic)
        TokenKind.NUMBER -> SpanStyle(color = palette.number)
        TokenKind.ANNOTATION -> SpanStyle(color = palette.annotation)
    }

    private fun isIdentStart(c: Char) = c == '_' || c.isLetter()
    private fun isIdentPart(c: Char) = c == '_' || c.isLetterOrDigit()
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
