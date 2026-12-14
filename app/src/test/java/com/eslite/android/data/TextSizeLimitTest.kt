package com.eslite.android.data

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 内置文本编辑器大小上限的纯逻辑单测（不依赖 Android 运行时） */
class TextSizeLimitTest {
    @Test
    fun isTextTooLarge_boundary() {
        assertFalse(isTextTooLarge(0))
        assertFalse(isTextTooLarge(MAX_TEXT_BYTES))
        assertFalse(isTextTooLarge(MAX_TEXT_BYTES - 1))
        assertTrue(isTextTooLarge(MAX_TEXT_BYTES + 1))
        assertTrue(isTextTooLarge(MAX_TEXT_BYTES * 10))
    }

    @Test
    fun maxTextBytes_isTwoMiB() {
        assertTrue(MAX_TEXT_BYTES == 2L * 1024 * 1024)
    }
}
