package com.eslite.android.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** 快传 HTTP 服务纯逻辑单测（不依赖 Android 运行时） */
class TransferServerTest {
    @get:Rule
    val tmp = TemporaryFolder()

    @Test
    fun parseQuery_decodesUtf8AndHandlesBadEncoding() {
        val map = parseQuery("name=%E4%B8%AD%E6%96%87.txt&i=3&bad=%ZZ")
        assertEquals("中文.txt", map["name"])
        assertEquals("3", map["i"])
        assertEquals("%ZZ", map["bad"]) // 坏编码不抛异常，原样返回
        assertTrue(parseQuery(null).isEmpty())
    }

    @Test
    fun sanitizeName_stripsPathTraversal() {
        assertEquals("file.txt", sanitizeName("../../etc/passwd/file.txt"))
        assertEquals("ab.txt", sanitizeName("..a..b.txt"))
        assertEquals("upload.bin", sanitizeName("   "))
    }

    @Test
    fun sanitizeName_limitsLength() {
        val long = "a".repeat(300) + ".txt"
        assertTrue(sanitizeName(long).length <= 180)
    }

    @Test
    fun expandShareFiles_flattensDirectoryRecursively() {
        val root = tmp.newFolder("root")
        val sub = File(root, "sub").apply { mkdirs() }
        File(root, "a.txt").writeText("a")
        File(sub, "b.txt").writeText("b")
        File(sub, "c.txt").writeText("c")

        val files = expandShareFiles(listOf(root))
        val names = files.map { it.name }.sorted()
        assertEquals(listOf("a.txt", "b.txt", "c.txt"), names)
    }

    @Test
    fun expandShareFiles_includesSingleFileAndSkipsMissing() {
        val f = tmp.newFile("single.bin")
        val missing = File(tmp.root, "nope")
        assertEquals(listOf(f), expandShareFiles(listOf(f, missing)))
    }

    @Test
    fun expandShareFiles_respectsMaxLimit() {
        val root = tmp.newFolder("many")
        repeat(10) { File(root, "f$it.txt").writeText("x") }
        assertEquals(3, expandShareFiles(listOf(root), max = 3).size)
    }

    @Test
    fun fileNameFromContentDisposition_parsesRfc5987AndPlain() {
        assertEquals(
            "报告 2024.pdf",
            fileNameFromContentDisposition("attachment; filename=\"_\"; filename*=UTF-8''%E6%8A%A5%E5%91%8A%202024.pdf")
        )
        assertEquals("a.txt", fileNameFromContentDisposition("attachment; filename=\"a.txt\""))
        assertEquals("notes.txt", fileNameFromContentDisposition("inline; filename=notes.txt; size=3"))
        assertTrue(fileNameFromContentDisposition(null) == null)
    }
}
