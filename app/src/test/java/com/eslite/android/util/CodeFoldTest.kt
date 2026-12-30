package com.eslite.android.util

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.sp
import org.junit.Assert.*
import org.junit.Test

class CodeFoldTest {

    @Test
    fun computeFoldRegions_braces_skipStringsAndComments() {
        val src = """
            fun main() {
              val s = "{ not a brace }"
              // { commented brace
              if (true) {
                println("hi")
              }
            }
        """.trimIndent()
        val regions = computeFoldRegions(src, "kt")
        // 最内层 if 块（第 4~6 行）应可折叠；字符串/注释内的花括号不算
        assertEquals(listOf(FoldRegion(3, 5)), regions)
    }

    @Test
    fun computeFoldRegions_pythonIndent() {
        val src = """
            class A:
                def f(self):
                    x = 1
                    return x
                def g(self):
                    return 2
        """.trimIndent()
        val regions = computeFoldRegions(src, "py")
        assertEquals(listOf(FoldRegion(1, 3), FoldRegion(4, 5)), regions)
    }

    @Test
    fun computeFoldRegions_plainTextNoFold() {
        assertTrue(computeFoldRegions("hello\nworld\nfoo", "txt").isEmpty())
    }

    /** 模拟上游行号变换，校验折叠后的占位行与偏移映射 */
    @Test
    fun foldTransformation_hidesLinesKeepsLineNumbersAndOffsetMapping() {
        val src = "fun a() {\n  x()\n  y()\n}\nval b = 1"
        val lineNumbers = LineNumberTransformation(gutterColor = Color.Gray)
        val folded = listOf(FoldRegion(0, 3))
        val style = SpanStyle(color = Color.Blue, fontStyle = FontStyle.Italic)
        val result = FoldTransformation(lineNumbers, folded, style, includeLineNumbers = true)
            .filter(AnnotatedString(src))

        // 折叠后只剩 2 行：占位行 + 最后一行
        val outLines = result.text.text.split('\n')
        assertEquals(2, outLines.size)
        assertTrue(outLines[0].contains("▶ ⋯ 3 行 ⋯"))
        assertTrue(outLines[0].startsWith("1 │"))
        assertEquals("5 │ val b = 1", outLines[1])

        // 占位的存在不应破坏可见行光标往返
        val lastLineOrigStart = src.lastIndexOf("val b")
        val lastLineDispStart = result.text.text.lastIndexOf("val b")
        assertEquals(
            lastLineOrigStart,
            result.offsetMapping.transformedToOriginal(lastLineDispStart),
        )
        assertEquals(
            lastLineDispStart,
            result.offsetMapping.originalToTransformed(lastLineOrigStart),
        )
        // 点击折叠占位行任意位置，映射回标题行首
        assertEquals(0, result.offsetMapping.transformedToOriginal(0))
    }

    @Test
    fun foldTransformationKeepsRestLineIndent() {
        val src = "fun a() {\n  x()\n}\nval b = 1"
        val lineNumbers = LineNumberTransformation(gutterColor = Color.Gray, restLineIndent = 12.sp)
        val result = FoldTransformation(
            lineNumbers,
            listOf(FoldRegion(0, 2)),
            SpanStyle(color = Color.Blue),
            includeLineNumbers = true,
            restLineIndent = 12.sp,
        ).filter(AnnotatedString(src))

        val indent = result.text.paragraphStyles.firstOrNull()?.item?.textIndent
        assertNotNull("折叠后应保留续行缩进", indent)
        assertEquals(12.sp, indent!!.restLine)
        assertEquals(0.sp, indent.firstLine)
    }
}
