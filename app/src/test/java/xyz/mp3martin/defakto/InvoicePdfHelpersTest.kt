package xyz.mp3martin.defakto

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import xyz.mp3martin.defakto.data.db.AppSettings
import xyz.mp3martin.defakto.data.db.Entry
import xyz.mp3martin.defakto.data.db.toSupplierSettings
import xyz.mp3martin.defakto.data.pdf.invoiceTitleText
import xyz.mp3martin.defakto.data.pdf.resolveIssuerName
import xyz.mp3martin.defakto.data.pdf.wrapPdfText
import xyz.mp3martin.defakto.data.pdf.invoiceItemRowHeight
import xyz.mp3martin.defakto.data.pdf.invoiceItemTextBlockHeight
import xyz.mp3martin.defakto.data.pdf.invoiceItemFirstBaselineOffset

class InvoicePdfHelpersTest {

    @Test
    fun `supplier snapshot maps its issuer to effective supplier settings`() {
        val base = AppSettings(name = "Current Name", issuerName = "Current Issuer")
        val snapshotted = Entry(
            supplierName = "Snapshot s.r.o.",
            supplierIssuerName = "Snapshot Issuer",
        ).toSupplierSettings(base)
        assertEquals("Snapshot s.r.o.", snapshotted.name)
        assertEquals("Snapshot Issuer", snapshotted.issuerName)

        val legacy = Entry().toSupplierSettings(base)
        assertEquals("Current Name", legacy.name)
        assertEquals("Current Issuer", legacy.issuerName)
    }

    @Test
    fun `invoice title switches for VAT payer in Czech and English`() {
        assertEquals(
            "FAKTURA \u2013 DA\u0147OV\u00dd DOKLAD \u010d. 20260001",
            invoiceTitleText(isInvoice = true, isVatPayer = true, displayNumber = "20260001", english = false),
        )
        assertEquals(
            "FAKTURA \u010d. 20260001",
            invoiceTitleText(isInvoice = true, isVatPayer = false, displayNumber = "20260001", english = false),
        )
        assertEquals(
            "INVOICE \u2013 TAX DOCUMENT No. 20260001",
            invoiceTitleText(isInvoice = true, isVatPayer = true, displayNumber = "20260001", english = true),
        )
        assertEquals(
            "INVOICE No. 20260001",
            invoiceTitleText(isInvoice = true, isVatPayer = false, displayNumber = "20260001", english = true),
        )
        assertEquals(
            "FAKTURA \u2013 DA\u0147OV\u00dd DOKLAD \u010d. 20260001 (pokra\u010dov\u00e1n\u00ed)",
            invoiceTitleText(
                isInvoice = true,
                isVatPayer = true,
                displayNumber = "20260001",
                english = false,
                continuation = true,
            ),
        )
    }

    @Test
    fun `issuer fallback prioritizes override then snapshot then resolved name`() {
        assertEquals(
            "Ing. Jan Novak",
            resolveIssuerName(
                entryIssuerName = "Ing. Jan Novak",
                entrySupplierName = "Firma s.r.o.",
                supplierIssuerName = "Snapshot Issuer",
                resolvedSupplierName = "Firma s.r.o.",
                legacySettingsIssuerName = "Current Default",
            ),
        )
        assertEquals(
            "Snapshot Issuer",
            resolveIssuerName(
                entryIssuerName = "",
                entrySupplierName = "Firma s.r.o.",
                supplierIssuerName = "Snapshot Issuer",
                resolvedSupplierName = "Firma s.r.o.",
                legacySettingsIssuerName = "Current Default",
            ),
        )
        assertEquals(
            "Firma s.r.o.",
            resolveIssuerName(
                entryIssuerName = "",
                entrySupplierName = "Firma s.r.o.",
                supplierIssuerName = "",
                resolvedSupplierName = "Firma s.r.o.",
                legacySettingsIssuerName = "Current Default",
            ),
        )
        assertEquals(
            "Current Default",
            resolveIssuerName(
                entryIssuerName = "",
                entrySupplierName = "",
                supplierIssuerName = "",
                resolvedSupplierName = "Legacy Firma",
                legacySettingsIssuerName = "Current Default",
            ),
        )
        assertEquals(
            "Legacy Firma",
            resolveIssuerName(
                entryIssuerName = "",
                entrySupplierName = "",
                supplierIssuerName = "",
                resolvedSupplierName = "Legacy Firma",
                legacySettingsIssuerName = "",
            ),
        )
    }

    @Test
    fun `wrap keeps all characters and character-breaks unspaced words`() {
        val targetLength = 10
        val measure: (String) -> Float = { it.length.toFloat() }
        val longWord = "A".repeat(53)
        val lines = wrapPdfText(longWord, targetLength.toFloat(), measure)
        assertEquals(6, lines.size)
        assertTrue(lines.all { it.length <= targetLength })
        assertEquals(longWord, lines.joinToString(""))

        val phrase = "Faktura pro velmi dlouheho odberatele"
        val phraseLines = wrapPdfText(phrase, 12f, measure)
        assertTrue(phraseLines.all { it.length <= 12 })
        assertEquals(phrase, phraseLines.joinToString(" "))

        val mixed = "Faktura " + "B".repeat(25) + " konec"
        val mixedLines = wrapPdfText(mixed, 10f, measure)
        assertTrue(mixedLines.all { it.length <= 10 })
        assertEquals(mixed.replace(" ", ""), mixedLines.joinToString("").replace(" ", ""))
    }

    @Test
    fun `invoice item row height keeps equal top and bottom padding`() {
        val ascent = -10f
        val descent = 3f
        val lines = 2
        val textBlock = invoiceItemTextBlockHeight(lines, ascent, descent, 15f)
        val rowHeight = invoiceItemRowHeight(lines, ascent, descent, 15f, 6f)
        assertEquals(textBlock + 12f, rowHeight, 0.001f)
        assertEquals(16f, invoiceItemFirstBaselineOffset(ascent, 6f), 0.001f)
    }
}
