package com.j1939monitor.playground

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.StringReader
import java.io.StringWriter

class LibraryTest {
    @get:Rule val tmp = TemporaryFolder()

    private val e = LibEntry("IC Bus", 65280, 33, "Door open", "front door\twith tab\nand newline \\ slash", "byte 2 bit 1", byteArrayOf(1, 2, 3), false)

    @Test fun makeFromVin() {
        assertEquals("IC Bus", Makes.fromVin("4DRBUC8N7LB123456"))
        assertEquals("Freightliner", Makes.fromVin("1FUJGLDR5CLBP1234"))
        assertEquals("Unknown", Makes.fromVin(null))
        assertEquals("Unknown", Makes.fromVin("ZZZ"))
    }

    @Test fun roundTripWithEscapes() {
        val w = StringWriter(); LibraryFile.write(listOf(e, e.copy(name = "Horn", confirmed = true)), w)
        val back = LibraryFile.read(StringReader(w.toString()))
        assertEquals(2, back.size); assertEquals(e, back[0]); assertEquals(true, back[1].confirmed)
    }

    @Test fun importMergesWithoutDuplicates() {
        val lib = Library(File(tmp.root, "library.tsv"))
        lib.add(e)
        val other = File(tmp.root, "other.tsv")
        other.writer().use { LibraryFile.write(listOf(e, e.copy(name = "Horn")), it) }
        assertEquals(1, lib.importFrom(other))
        assertEquals(2, Library(File(tmp.root, "library.tsv")).entries.size)
    }

    @Test fun badLinesSkipped() {
        val text = "# j1939-library v1\nnot\tenough\n" + StringWriter().also { LibraryFile.write(listOf(e), it) }.toString().lines().drop(1).joinToString("\n")
        assertEquals(1, LibraryFile.read(StringReader(text)).size)
    }

    @Test fun unreadableLinesKeptOnSave() {
        val f = File(tmp.root, "library.tsv")
        f.writeText("# j1939-library v1\nfuture\tformat\twith\tnine\tfields\tand\tmore\tthan\twe\tknow\n")
        Library(f).add(e)
        assertTrue(f.readText().contains("future\tformat"))
        assertEquals(1, Library(f).entries.size)
    }

    @Test fun failedLoadRefusesToOverwrite() {
        val f = File(tmp.root, "library.tsv"); f.mkdirs()   // a directory: reading it fails
        val lib = Library(f)
        assertTrue(lib.loadError != null)
        try { lib.add(e); org.junit.Assert.fail("saved over an unreadable library") } catch (_: java.io.IOException) {}
    }
}
