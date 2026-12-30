package com.eslite.android.util

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import org.junit.Assert.*
import org.junit.Test

class TextSearchTest {

    @Test
    fun findMatches_caseInsensitiveAndSensitive() {
        val text = "Foo foo FOO"
        assertEquals(listOf(TextMatch(0, 3), TextMatch(4, 7), TextMatch(8, 11)),
            findMatches(text, SearchOptions("foo")))
        assertEquals(listOf(TextMatch(4, 7)),
            findMatches(text, SearchOptions("foo", caseSensitive = true)))
    }

    @Test
    fun findMatches_wholeWord() {
        val text = "cat category scat cat."
        assertEquals(listOf(TextMatch(0, 3), TextMatch(18, 21)),
            findMatches(text, SearchOptions("cat", wholeWord = true)))
    }

    @Test
    fun findMatches_emptyQueryReturnsEmpty() {
        assertTrue(findMatches("anything", SearchOptions("")).isEmpty())
    }

    @Test
    fun replaceMatch_and_replaceAllMatches() {
        val text = "a-b-a-b"
        val matches = findMatches(text, SearchOptions("a"))
        assertEquals("X-b-a-b", replaceMatch(text, matches[0], "X"))
        assertEquals("X-b-X-b", replaceAllMatches(text, matches, "X"))
        assertEquals(text, replaceAllMatches(text, emptyList(), "X"))
    }

    @Test
    fun searchHighlightTransformation_keepsTextAndAddsBackground() {
        val src = AnnotatedString("hello world")
        val out = SearchHighlightTransformation(listOf(TextMatch(6, 11)), Color.Yellow)
            .filter(src)
        assertEquals("hello world", out.text.text)
        assertEquals(1, out.text.spanStyles.size)
        assertEquals(6, out.text.spanStyles[0].start)
        assertEquals(11, out.text.spanStyles[0].end)
        assertEquals(Color.Yellow, out.text.spanStyles[0].item.background)
        assertEquals(6, out.offsetMapping.originalToTransformed(6))
        assertEquals(11, out.offsetMapping.transformedToOriginal(11))
    }
}
