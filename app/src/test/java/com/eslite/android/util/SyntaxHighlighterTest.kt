package com.eslite.android.util

import org.junit.Assert.*
import org.junit.Test

class SyntaxHighlighterTest {
    private val palette = HighlightPalette.LIGHT
    private val kotlin = SyntaxHighlighter(Languages.KOTLIN, palette)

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
}
