package com.eslite.android.data

import org.junit.Assert.assertEquals
import org.junit.Test

class FileSorterTest {
    private fun item(
        name: String,
        size: Long = 0L,
        modified: Long = 0L,
        isDirectory: Boolean = false,
    ) = FileItem(
        name = name,
        path = "/storage/$name",
        isDirectory = isDirectory,
        size = size,
        lastModified = modified,
    )

    private val sample = listOf(
        item("b.txt", size = 300, modified = 3000),
        item("a.json", size = 100, modified = 1000),
        item("z.zip", size = 200, modified = 2000),
        item("docs", isDirectory = true),
        item("A.txt", size = 100, modified = 5000),
    )

    @Test
    fun nameAscendingWithFoldersFirst() {
        val sorted = FileSorter.sort(sample, SortBy.NAME, ascending = true, foldersFirst = true)
        assertEquals(listOf("docs", "a.json", "A.txt", "b.txt", "z.zip"), sorted.map { it.name })
    }

    @Test
    fun nameDescendingKeepsFoldersFirst() {
        val sorted = FileSorter.sort(sample, SortBy.NAME, ascending = false, foldersFirst = true)
        assertEquals(listOf("docs", "z.zip", "b.txt", "A.txt", "a.json"), sorted.map { it.name })
    }

    @Test
    fun foldersFirstCanBeDisabled() {
        val sorted = FileSorter.sort(sample, SortBy.NAME, ascending = true, foldersFirst = false)
        assertEquals(listOf("a.json", "A.txt", "b.txt", "docs", "z.zip"), sorted.map { it.name })
    }

    @Test
    fun sizeAndModifiedSorting() {
        val bySize = FileSorter.sort(sample, SortBy.SIZE, ascending = true)
        assertEquals(listOf("docs", "a.json", "A.txt", "z.zip", "b.txt"), bySize.map { it.name })
        val byTimeDesc = FileSorter.sort(sample, SortBy.MODIFIED, ascending = false)
        assertEquals(listOf("docs", "A.txt", "b.txt", "z.zip", "a.json"), byTimeDesc.map { it.name })
    }

    @Test
    fun typeSortingAndStableTieBreak() {
        val byType = FileSorter.sort(sample, SortBy.TYPE, ascending = true, foldersFirst = false)
        assertEquals("ARCHIVE", byType.first().category.name)
        val bySizeDesc = FileSorter.sort(sample, SortBy.SIZE, ascending = false, foldersFirst = false)
        assertEquals(listOf("b.txt", "z.zip", "A.txt", "a.json", "docs"), bySizeDesc.map { it.name })
    }
}
