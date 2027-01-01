package dev.spiegl.flyingcarpet

import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The parts of the file dialog that need no phone: paths, names, the order, the search. */
class FileDialogUnitTest {
    private val primary = "/storage/emulated/0"

    @Test fun aDocumentIdAndItsPathAreTheSamePlace() {
        assertEquals("$primary/tmp/a b", FileDialogFiles.pathOf("primary:tmp/a b", primary))
        assertEquals(primary, FileDialogFiles.pathOf("primary:", primary))
        assertEquals("/storage/1A2B-3C4D/Books", FileDialogFiles.pathOf("1A2B-3C4D:Books", primary))
        assertNull(FileDialogFiles.pathOf("msf:1234", primary))
        assertNull(FileDialogFiles.pathOf("primary:../../data", primary))
        for (path in listOf(primary, "$primary/tmp", "/storage/1A2B-3C4D", "/storage/1A2B-3C4D/x/y")) {
            assertEquals(path, FileDialogFiles.pathOf(FileDialogFiles.idOf(path, primary)!!, primary))
        }
        assertNull(FileDialogFiles.idOf("/data/local", primary))
    }

    @Test fun aTypedPathIsMadePlain() {
        assertEquals("$primary/tmp", FileDialogFiles.typed(" /sdcard/tmp/ ", primary)!!.path)
        assertEquals("$primary/tmp", FileDialogFiles.typed("file:///storage/self/primary/a/../tmp", primary)!!.path)
        assertEquals("/sdcard2", FileDialogFiles.typed("/sdcard2", primary)!!.path)
        assertNull(FileDialogFiles.typed("tmp", primary))
    }

    @Test fun directoriesUsedLastStandNewestFirstAndOnce() {
        assertEquals(listOf("/b", "/a", "/c"), FileDialogFiles.used(listOf("/a", "/b", "/c"), "/b"))
        assertEquals(12, FileDialogFiles.used((1..20).map { "/$it" }, "/x").size)
    }

    @Test fun aNameIsMadeStorableAsTheProviderDoes() {
        assertEquals("a_b_c_.txt", storableName("a:b?c\u0001.txt"))
        assertEquals("相撲 -- [227] (2019) 力士.pdf", storableName("相撲 -- [227] (2019) 力士.pdf"))
    }

    @Test fun aTakenNameGetsTheNextNumber() {
        val taken = setOf("a.txt", "(1) a.txt")
        assertEquals("(2) a.txt", firstFree("a.txt") { it !in taken })
        assertEquals("b.txt", firstFree("b.txt") { it !in taken })
    }

    @Test fun sizesAreShort() {
        assertEquals("0 B", FileDialogFiles.size(0))
        assertEquals("1.15 MB", FileDialogFiles.size(1_205_862))
    }

    private fun entry(name: String, size: Long, changed: Long, directory: Boolean = false) =
        FileDialogFiles.Entry(name, directory, name) { size to changed }

    @Test fun directoriesComeFirstInEveryOrder() {
        val all = listOf(entry("b.zip", 5, 1), entry("a.txt", 9, 3), entry("d", 0, 2, true), entry("c.txt", 1, 9))
        fun order(o: FileDialogFiles.Order) = FileDialogFiles.sorted(all, o).map { it.name }
        assertEquals(listOf("d", "a.txt", "b.zip", "c.txt"), order(FileDialogFiles.Order.NAME))
        assertEquals(listOf("d", "c.txt", "a.txt", "b.zip"), order(FileDialogFiles.Order.NEWEST))
        assertEquals(listOf("d", "a.txt", "b.zip", "c.txt"), order(FileDialogFiles.Order.SIZE))
        assertEquals(listOf("d", "a.txt", "c.txt", "b.zip"), order(FileDialogFiles.Order.KIND))
    }

    private fun <T> inTree(test: (File) -> T): T {
        val root = Files.createTempDirectory("dialog").toFile()
        try {
            File(root, "books/old").mkdirs()
            for (name in listOf(
                "Banzuke -- [227] (2019) 相撲.pdf", "books/Dohyō -- (2018~2020) 相撲 歴史.pdf",
                "books/old/Edo -- 歴史.txt", "books/IMG_2026.jpg", ".hidden.pdf",
            )) File(root, name).writeText(name)
            return test(root)
        } finally {
            root.deleteRecursively()
        }
    }

    private fun find(root: File, text: String, regex: Boolean = false, list: List<SkTag> = emptyList(), kind: SkFoundKind? = null): SkFound {
        val tree = SkFileTree(root, hidden = false)
        tree.walk { true }
        return tree.Finder(SkSearchSpec(text, regex, kind), list, FileDialogFiles.Order.NAME).more { true }!!
    }

    private fun SkFound.names() = groups.flatMap { it.second }.map { it.path }.toSet()

    @Test fun theSearchGoesBelowTheOpenDirectory() = inTree { root ->
        assertEquals(setOf("books/IMG_2026.jpg"), find(root, "img_").names())
        assertEquals(setOf("books/old/Edo -- 歴史.txt"), find(root, "-- 歴史 -相撲").names())
        assertEquals(2, find(root, "-- 2019").count)
        assertEquals(2, find(root, "\\.pdf$", regex = true).count)
        assertEquals(0, find(root, "hidden").count)
        assertTrue(find(root, "(", regex = true).error != null)
    }

    @Test fun theTagListLendsOtherWords() = inTree { root ->
        assertEquals(0, find(root, "-- sumo").count)
        assertEquals(2, find(root, "-- sumo", list = listOf(SkTag("相撲", listOf("sumo")))).count)
    }

    @Test fun aKindNarrowsWhatIsFoundButNotTheShares() = inTree { root ->
        val found = find(root, "e", kind = SkFoundKind.DOCUMENTS)
        assertTrue(found.names().none { it.endsWith(".jpg") })
        assertFalse(found.kinds.isEmpty())
    }

    @Test fun aNameCountsOnceForAHeadThatTwoOfItsTagsShare() {
        val counts = SkTagCounts()
        counts.add(SkTagName.split("x -- a_b a_c.txt"), true)
        assertEquals(1, counts.words["a"])
    }
}
