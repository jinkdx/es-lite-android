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
    fun addFiles_appendsAndDeduplicatesByPath() {
        val a = tmp.newFile("a.txt")
        val b = tmp.newFile("b.txt")
        val server = TransferServer(listOf(a), tmp.newFolder("upload"), { })
        // 重复 a 不再计入，b 新增；目录内文件也会展开追加
        val dir = tmp.newFolder("more")
        File(dir, "c.txt").writeText("c")
        assertEquals(2, server.addFiles(listOf(a, b, dir)))
        // 再次追加全部，均已在列表 -> 0
        assertEquals(0, server.addFiles(listOf(a, b, dir)))
    }

    @Suppress("UNCHECKED_CAST")
    private fun snapshotOf(server: TransferServer): List<File> {
        val m = TransferServer::class.java.getDeclaredMethod("snapshot")
        m.isAccessible = true
        return m.invoke(server) as List<File>
    }

    @Test
    fun removeFiles_expandsDirectoryAndDeduplicates() {
        val a = tmp.newFile("a.txt")
        val b = tmp.newFile("b.txt")
        val dir = tmp.newFolder("dir")
        File(dir, "c.txt").writeText("c")
        val server = TransferServer(listOf(a, b, dir), tmp.newFolder("upload"), { })
        assertEquals(3, snapshotOf(server).size)

        // 移除目录：展开其内文件后按路径移除，应移除 c.txt 一项
        assertEquals(1, server.removeFiles(listOf(dir)))
        assertEquals(setOf("a.txt", "b.txt"), snapshotOf(server).map { it.name }.toSet())
        // 重复移除：已无对应文件 -> 0
        assertEquals(0, server.removeFiles(listOf(dir)))
        // 移除单个文件
        assertEquals(1, server.removeFiles(listOf(a)))
        assertEquals(listOf("b.txt"), snapshotOf(server).map { it.name })
    }

    @Test
    fun clearFiles_emptiesSharedList() {
        val a = tmp.newFile("a.txt")
        val b = tmp.newFile("b.txt")
        val server = TransferServer(listOf(a, b), tmp.newFolder("upload"), { })
        assertEquals(2, server.clearFiles())
        assertTrue(snapshotOf(server).isEmpty())
        assertEquals(0, server.clearFiles())
    }

    @Test
    fun downloadKey_matchesWebPageFormat() {
        assertEquals("报告.pdf|12345", downloadKey("报告.pdf", 12345))
        assertEquals("a.txt|0", downloadKey("a.txt", 0))
        // 文件名含 | 时仍与网页 keyOf（f.n+'|'+f.s）拼接方式一致
        assertEquals("a|b.txt|7", downloadKey("a|b.txt", 7))
    }

    @Test
    fun downloadMark_keyUsesOnceDecodedName_evenWithPlusSign() {
        // 发送端 URLEncoder 会把 "+" 编成 %2B，filename*=UTF-8'' 里空格编成 %20。
        // 接收端只解码一次应还原为原始名 a+b.txt；若二次解码会把 + 变空格导致与网页 key 不符。
        val originalName = "a+b.txt"
        val disposition = "attachment; filename=\"a_b.txt\"; filename*=UTF-8''a%2Bb.txt"
        val onceDecoded = fileNameFromContentDisposition(disposition)
        assertEquals(originalName, onceDecoded)
        // 网页 keyOf(f) = f.n + '|' + f.s，f.n 即发送端原始名
        assertEquals("$originalName|99", downloadKey(onceDecoded!!, 99))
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
