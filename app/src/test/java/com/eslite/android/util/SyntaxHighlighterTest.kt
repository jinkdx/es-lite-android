package com.eslite.android.util

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.unit.sp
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

    @Test
    fun editorChainAddsRestLineIndentWhenEnabled() {
        val src = "val a = 1\nval b = 2"
        val result = buildEditorTransformation(
            lang = Languages.KOTLIN,
            palette = palette,
            matches = emptyList(),
            searchColor = Color(0x44FFD54F),
            gutterColor = Color.Gray,
            showLineNumbers = true,
            folded = emptyList(),
            placeholderStyle = SpanStyle(color = Color.Blue),
            restLineIndent = 14.sp,
        ).filter(AnnotatedString(src))

        val indent = result.text.paragraphStyles.firstOrNull()?.item?.textIndent
        assertNotNull("自动换行时应设置续行缩进", indent)
        assertEquals(14.sp, indent!!.restLine)
        assertEquals(0.sp, indent.firstLine)
    }

    /** 找出索引处第一个带颜色的样式（搜索背景样式不带 color，需跳过） */
    private fun colorAt(out: AnnotatedString, index: Int): Color? =
        out.spanStyles.firstOrNull { index in it.start until it.end && it.item.color != Color.Unspecified }
            ?.item?.color

    private fun backgroundAt(out: AnnotatedString, index: Int): Color? =
        out.spanStyles.firstOrNull { index in it.start until it.end && it.item.background != Color.Unspecified }
            ?.item?.background

    private fun hasBackgroundAt(out: AnnotatedString, index: Int): Boolean =
        backgroundAt(out, index) != null

    private fun chain(
        matches: List<TextMatch> = emptyList(),
        currentMatchIndex: Int = -1,
        showLineNumbers: Boolean = true,
        folded: List<FoldRegion> = emptyList(),
    ) = buildEditorTransformation(
        lang = Languages.KOTLIN,
        palette = palette,
        matches = matches,
        searchColor = Color(0x44FFD54F),
        currentMatchColor = Color(0x99FFA000),
        currentMatchIndex = currentMatchIndex,
        gutterColor = Color.Gray,
        showLineNumbers = showLineNumbers,
        folded = folded,
        placeholderStyle = SpanStyle(color = Color.Blue),
    )

    @Test
    fun editorChainKeepsSyntaxColorsWithSearchAndLineNumbers() {
        val src = "fun main() {\n  val x = 42\n}"
        val matches = findMatches(src, SearchOptions("val"))
        val out = chain(matches = matches, currentMatchIndex = 0).filter(AnnotatedString(src)).text

        assertTrue("应显示行号", out.text.startsWith("1 │ "))
        val funIdx = out.text.indexOf("fun")
        val valIdx = out.text.indexOf("val")
        val numIdx = out.text.indexOf("42")
        assertEquals("关键字 fun 应保留语法高亮", palette.keyword, colorAt(out, funIdx))
        assertEquals("关键字 val 应保留语法高亮", palette.keyword, colorAt(out, valIdx))
        assertEquals("数字 42 应保留语法高亮", palette.number, colorAt(out, numIdx))
        assertTrue("搜索命中 val 应带背景高亮", hasBackgroundAt(out, valIdx))
    }

    @Test
    fun editorChainMarksCurrentMatchDifferently() {
        val src = "val a = 1\nval b = 2"
        val matches = findMatches(src, SearchOptions("val"))
        val out = chain(matches = matches, currentMatchIndex = 1, showLineNumbers = false)
            .filter(AnnotatedString(src)).text
        val firstBg = backgroundAt(out, 0)
        val secondIdx = out.text.lastIndexOf("val")
        val secondBg = backgroundAt(out, secondIdx)
        assertNotEquals("当前命中应有区别于其他命中的背景色", firstBg, secondBg)
    }

    @Test
    fun editorChainKeepsSyntaxColorsWhenFolded() {
        val src = "fun main() {\n  val x = 42\n}\nfun other() {\n  val y = 7\n}"
        val folded = computeFoldRegions(src, "kt")
        assertEquals(listOf(FoldRegion(0, 2), FoldRegion(3, 5)), folded)
        val out = chain(folded = listOf(FoldRegion(3, 5)))
            .filter(AnnotatedString(src)).text

        assertTrue("应显示折叠占位行", out.text.contains("⋯ 2 行 ⋯"))
        assertTrue("应保留原始行号", out.text.contains("4 │"))
        assertEquals("可见行的关键字应保留语法高亮", palette.keyword, colorAt(out, out.text.indexOf("fun")))
        assertEquals("可见行的数字应保留语法高亮", palette.number, colorAt(out, out.text.indexOf("42")))
    }

    @Test
    fun editorChainExposesMappingOnlyForCurrentText() {
        val t = chain(showLineNumbers = true)
        assertNull("布局未发生时不应提供映射", t.mappingFor("val x = 1"))
        val src = "val x = 1\nval y = 2"
        val out = t.filter(AnnotatedString(src))
        assertSame("应复用本次布局的偏移映射", out.offsetMapping, t.mappingFor(src))
        assertNull("文本换帧后旧映射必须失效", t.mappingFor("$src\nval z = 3"))
        val mapping = t.mappingFor(src)!!
        assertEquals(
            "光标映射应与变换后文本一致",
            out.text.text.indexOf("val y"),
            mapping.originalToTransformed(src.indexOf("val y")),
        )
    }
}
