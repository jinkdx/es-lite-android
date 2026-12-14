package com.eslite.android.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** FileRepository ZIP 压缩/解压的本地单元测试（不依赖 Android 运行时） */
class ZipRepositoryTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val repo = FileRepository()

    private fun write(path: File, text: String) {
        path.parentFile?.mkdirs()
        path.writeText(text)
    }

    @Test
    fun compressListExtract_roundTrip() {
        val src = tmp.newFolder("src")
        write(File(src, "hello.txt"), "hello")
        val sub = File(src, "sub")
        write(File(sub, "nested.txt"), "nested")
        write(File(sub, "empty"), "")

        val zipPath = File(tmp.root, "out.zip").absolutePath
        val compressed = repo.compress(listOf(src.absolutePath), zipPath)
        assertTrue(compressed is OpResult.Success)
        assertTrue(File(zipPath).exists())

        val listed = repo.listZipEntries(zipPath)
        assertTrue(listed is OpResult.Success)
        val names = (listed as OpResult.Success).data.map { it.name }
        assertTrue(names.any { it == "src/hello.txt" })
        assertTrue(names.any { it == "src/sub/nested.txt" })

        val dest = tmp.newFolder("dest")
        val extracted = repo.extract(zipPath, dest.absolutePath)
        assertTrue(extracted is OpResult.Success)
        assertEquals(3, (extracted as OpResult.Success).data)
        assertEquals("hello", File(dest, "src/hello.txt").readText())
        assertEquals("nested", File(dest, "src/sub/nested.txt").readText())
    }

    @Test
    fun compress_multipleSources_haveDistinctTopEntries() {
        val dirA = tmp.newFolder("groupA", "same")
        write(File(dirA, "a.txt"), "A")
        val dirB = tmp.newFolder("groupB", "same")
        write(File(dirB, "b.txt"), "B")

        val zipPath = File(tmp.root, "multi.zip").absolutePath
        assertTrue(repo.compress(listOf(dirA.absolutePath, dirB.absolutePath), zipPath) is OpResult.Success)
        val listed = repo.listZipEntries(zipPath) as OpResult.Success
        val names = listed.data.map { it.name }
        assertTrue(names.any { it == "same/a.txt" })
        assertTrue(names.any { it == "same (2)/b.txt" })
    }

    @Test
    fun extract_zipSlip_isBlocked() {
        val dest = tmp.newFolder("safe")
        val zipFile = File(tmp.root, "evil.zip")
        ZipOutputStream(FileOutputStream(zipFile)).use { zos ->
            zos.putNextEntry(ZipEntry("../escaped.txt"))
            zos.write("pwned".toByteArray())
            zos.closeEntry()
        }

        val extracted = repo.extract(zipFile.absolutePath, dest.absolutePath)
        assertTrue(extracted is OpResult.Failure)
        assertFalse(File(tmp.root, "escaped.txt").exists())
    }

    @Test
    fun readZipEntryText_returnsContent() {
        val src = tmp.newFolder("res")
        write(File(src, "readme.txt"), "hello zip")
        val zipPath = File(tmp.root, "text.zip").absolutePath
        repo.compress(listOf(src.absolutePath), zipPath)

        val result = repo.readZipEntryText(zipPath, "res/readme.txt")
        assertTrue(result is OpResult.Success)
        assertEquals("hello zip", (result as OpResult.Success).data)
    }

    @Test
    fun readZipEntryText_missingEntry_fails() {
        val src = tmp.newFolder("res2")
        write(File(src, "a.txt"), "x")
        val zipPath = File(tmp.root, "text2.zip").absolutePath
        repo.compress(listOf(src.absolutePath), zipPath)
        assertTrue(repo.readZipEntryText(zipPath, "nope.txt") is OpResult.Failure)
    }

    @Test
    fun extract_existingFile_renamedInsteadOfOverwrite() {
        val src = tmp.newFolder("src2")
        write(File(src, "dup.txt"), "new")
        val zipPath = File(tmp.root, "dup.zip").absolutePath
        repo.compress(listOf(src.absolutePath), zipPath)

        val dest = tmp.newFolder("dest2")
        write(File(dest, "src2/dup.txt"), "original")

        assertTrue(repo.extract(zipPath, dest.absolutePath) is OpResult.Success)
        assertEquals("original", File(dest, "src2/dup.txt").readText())
        assertEquals("new", File(dest, "src2/dup (2).txt").readText())
    }
}
