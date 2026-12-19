package xyz.mp3martin.defakto

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import xyz.mp3martin.defakto.domain.Numbering
import java.time.LocalDate

class NumberingTest {

    @Test
    fun `default mask formats year and sequence`() {
        assertEquals("20260001", Numbering.formatInvoiceNumber("RRRRNNNN", 2026, 1))
        assertEquals("20260042", Numbering.formatInvoiceNumber("RRRRNNNN", 2026, 42))
        assertEquals("20270001", Numbering.formatInvoiceNumber("RRRRNNNN", 2027, 1))
        assertEquals("2026-001", Numbering.formatInvoiceNumber("RRRR-NNN", 2026, 1))
        assertEquals("260001", Numbering.formatInvoiceNumber("RRNNNN", 2026, 1))
        assertEquals("202612345", Numbering.formatInvoiceNumber("RRRRNNNN", 2026, 12345))
    }

    @Test
    fun `two digit year and custom width`() {
        assertEquals("26-001", Numbering.formatInvoiceNumber("RR-NNN", 2026, 1))
        assertEquals("FV2026007", Numbering.formatInvoiceNumber("FVRRRRNNN", 2026, 7))
    }

    @Test
    fun `mask without N run appends sequence`() {
        assertEquals("202610001", Numbering.formatInvoiceNumber("RRRR", 2026, 10001))
        assertEquals("20260007", Numbering.formatInvoiceNumber("RRRR", 2026, 7))
    }

    @Test
    fun `job numbers`() {
        assertEquals("JOB-001", Numbering.formatJobNumber(1))
        assertEquals("JOB-042", Numbering.formatJobNumber(42))
        assertEquals("JOB-1000", Numbering.formatJobNumber(1000))
    }

    @Test
    fun `variable symbol from invoice number only`() {
        assertEquals("20260001", Numbering.variableSymbolFor("20260001", true))
        assertEquals("20260007", Numbering.variableSymbolFor("FV20260007", true))
        assertEquals("", Numbering.variableSymbolFor("JOB-001", false))
    }

    @Test
    fun `subfolder names are chronological and sanitized`() {
        assertEquals(
            "2026-12-15_20260001_SVJ-Kamenna",
            Numbering.subfolderName(LocalDate.of(2026, 12, 15), "20260001", "SVJ Kamenna")
        )
        assertEquals(
            "2026-12-18_JOB-001_Souseda-Notebook",
            Numbering.subfolderName(LocalDate.of(2026, 12, 18), "JOB-001", "Souseda: Notebook")
        )
        assertEquals(
            "2026-12-18_JOB-001",
            Numbering.subfolderName(LocalDate.of(2026, 12, 18), "JOB-001", "")
        )
    }

    @Test
    fun `promotion renames subfolder number`() {
        assertEquals(
            "2026-12-18_20260003_Souseda-Notebook",
            Numbering.promotedSubfolderName("2026-12-18_JOB-001_Souseda-Notebook", "JOB-001", "20260003")
        )
    }
    @Test
    fun `long client segment is capped at 60 chars preserving date and number`() {
        val longClient = "Velmi dlouhy klientsky nazev s.r.o. " + "A".repeat(100)
        val name = Numbering.subfolderName(LocalDate.of(2026, 12, 15), "20260001", longClient)
        val prefix = "2026-12-15_20260001_"
        assertTrue(name.startsWith(prefix))
        val clientPart = name.removePrefix(prefix)
        assertEquals(60, clientPart.length)
        assertTrue(!clientPart.endsWith("-"))

        val hyphenAtCut = "A".repeat(59) + "-BBBB"
        val capped = Numbering.subfolderName(LocalDate.of(2026, 12, 15), "20260001", hyphenAtCut)
        assertEquals("A".repeat(59), capped.removePrefix(prefix))
    }

}
