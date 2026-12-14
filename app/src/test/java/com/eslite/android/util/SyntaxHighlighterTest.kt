package com.eslite.android.util

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import org.junit.Assert.*
import org.junit.Test

class SyntaxHighlighterTest {
    private val palette = HighlightPalette.LIGHT
    private val kotlin = SyntaxHighlighter(Languages.KOTLIN, palette)

    /** 找出某个 token 对应的着色，用于断言分类 */
    private fun colorOf(out: AnnotatedString, token: String): Color? {
        val index = out.text.indexOf(token)
        if (index < 0) return null
        return out.spanStyles.firstOrNull { index in it.start until it.end }?.item?.color
    }

    @Test
    fun textIsPreservedExactly() {
        val src = "fun main() {\n  val x = 42 // hi\n}\n"
        val out = kotlin.highlight(src)
        assertEquals("高亮不应改变文本内容", src, out.text)
    }

    @Test
    fun detectsKotlinTokens() {
        val src = "fun main() { val name = \"hello\" }\n"
        val out = kotlin.highlight(src)
        assertTrue("应产生着色区间", out.spanStyles.isNotEmpty())
        val kinds = out.spanStyles.map { out.text.substring(it.start, it.end) }
        assertTrue("fun 应被着色", kinds.any { it == "fun" })
        assertTrue("val 应被着色", kinds.any { it == "val" })
        assertTrue("字符串应被着色", kinds.any { it == "\"hello\"" })
    }

    @Test
    fun detectsCommentSpan() {
        val src = "val x = 1 // 注释内容\n"
        val out = kotlin.highlight(src)
        val spans = out.spanStyles.map { out.text.substring(it.start, it.end) }
        assertTrue("整段行注释应被着色", spans.any { it.startsWith("//") && it.contains("注释") })
    }

    @Test
    fun detectsNumberAndType() {
        val src = "val n: Int = 255\n"
        val out = kotlin.highlight(src)
        val spans = out.spanStyles.map { out.text.substring(it.start, it.end) }
        assertTrue("数字应被着色", spans.any { it == "255" })
        assertTrue("类型 Int 应被着色", spans.any { it == "Int" })
    }

    @Test
    fun unknownLanguageIsPlain() {
        val src = "hello world"
        val plain = SyntaxHighlighter(null, palette).highlight(src)
        assertEquals(src, plain.text)
        assertTrue("未知语言不应着色", plain.spanStyles.isEmpty())
    }

    @Test
    fun extensionMapping() {
        assertEquals("Kotlin", Languages.forExtension("kt")?.label)
        assertEquals("Python", Languages.forExtension("py")?.label)
        assertEquals("JSON", Languages.forExtension("json")?.label)
        assertNull("未知扩展名应为 null", Languages.forExtension("xyzunknown"))
    }

    @Test
    fun caseInsensitiveSql() {
        val sql = SyntaxHighlighter(Languages.SQL, palette)
        val out = sql.highlight("SELECT * FROM t WHERE id = 1")
        val spans = out.spanStyles.map { out.text.substring(it.start, it.end) }
        assertTrue("SQL 小写关键字应被着色", spans.any { it.equals("select", true) })
    }

    @Test
    fun jsonKeyDiffersFromStringValue() {
        val json = SyntaxHighlighter(Languages.JSON, palette)
        val out = json.highlight("{\"name\": \"Tom\", \"age\": 18, \"ok\": true}")
        assertEquals("JSON 键应保留引号", "\"name\"", out.text.substring(out.text.indexOf("\"name\""), out.text.indexOf("\"name\"") + 6))
        val keyColor = colorOf(out, "\"name\"")
        val valueColor = colorOf(out, "\"Tom\"")
        assertNotNull("JSON 键应被着色", keyColor)
        assertNotNull("字符串值应被着色", valueColor)
        assertNotEquals("JSON 键与字符串值颜色应不同", valueColor, keyColor)
        assertEquals("布尔字面量应着色", palette.boolean, colorOf(out, "true"))
        assertEquals("数字应着色", palette.number, colorOf(out, "18"))
    }

    @Test
    fun detectsFunctionNameAndOperator() {
        val out = kotlin.highlight("fun square(x: Int): Int = x * x")
        assertEquals("函数名应着色", palette.function, colorOf(out, "square"))
        assertEquals("运算符应着色", palette.operator, colorOf(out, "*"))
    }

    @Test
    fun yamlKeyColoredAsProperty() {
        val yaml = SyntaxHighlighter(Languages.YAML, palette)
        val out = yaml.highlight("name: \"ES Lite\"\nenabled: true")
        assertEquals("YAML 键应着色为属性色", palette.property, colorOf(out, "name"))
        assertEquals("YAML 带引号的值应着色为字符串色", palette.string, colorOf(out, "\"ES Lite\""))
    }

    @Test
    fun lineNumbersPreserveTextAndMapCursor() {
        val upstream = HighlightTransformation(kotlin)
        val withLines = LineNumberTransformation(upstream, Color.Gray)
        val original = AnnotatedString("val a = 1\nval b = 2")
        val transformed = withLines.filter(original)

        // 文本被插入行号，但去掉行号前缀后每行内容仍完整
        assertTrue("第一行应带行号", transformed.text.text.startsWith("1 │ "))
        assertTrue("应包含第二行行号", transformed.text.text.contains("2 │ val b"))

        // 光标映射：原始行首 -> 转换后该行内容起点；反向再回到原偏移
        val line2Start = original.text.indexOf("val b")
        val mapped = transformed.offsetMapping.originalToTransformed(line2Start)
        assertEquals(line2Start, transformed.offsetMapping.transformedToOriginal(mapped))
    }
}
