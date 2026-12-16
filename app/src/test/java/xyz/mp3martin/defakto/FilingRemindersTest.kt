package xyz.mp3martin.defakto

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import xyz.mp3martin.defakto.data.db.TaxYearStatus
import xyz.mp3martin.defakto.work.FilingReminders
import xyz.mp3martin.defakto.work.applicableFilingCategories
import xyz.mp3martin.defakto.work.pendingFilingCategories

class FilingRemindersTest {

    @Test
    fun `not submitted shows estimate`() {
        assertEquals("VZP (odhad 540 Kč)", FilingReminders.filingDetail("VZP", 540, submitted = false, paid = false))
        assertEquals("ČSSZ (odhad 0 Kč)", FilingReminders.filingDetail("ČSSZ", 0, submitted = false, paid = false))
    }

    @Test
    fun `submitted but unpaid with amount still pending`() {
        assertEquals(
            "VZP (podáno, zbývá zaplatit 540 Kč)",
            FilingReminders.filingDetail("VZP", 540, submitted = true, paid = false),
        )
    }

    @Test
    fun `submitted and settled is complete`() {
        assertNull(FilingReminders.filingDetail("VZP", 540, submitted = true, paid = true))
        assertNull(FilingReminders.filingDetail("DPFO", 0, submitted = true, paid = false))
    }

    @Test
    fun `applicable categories follow OSVC thresholds, DPFO requirement and VAT payer status`() {
        val sideBelow = applicableFilingCategories(
            isOsvc = true,
            isSecondaryActivity = true,
            isVatPayer = false,
            dpfoRequired = false,
        )
        assertEquals(listOf("ČSSZ", "VZP"), sideBelow)

        val main = applicableFilingCategories(
            isOsvc = true,
            isSecondaryActivity = false,
            isVatPayer = false,
            dpfoRequired = false,
        )
        assertEquals(listOf("ČSSZ", "VZP"), main)

        val vatPayerWithDpfo = applicableFilingCategories(
            isOsvc = true,
            isSecondaryActivity = true,
            isVatPayer = true,
            dpfoRequired = true,
        )
        assertEquals(listOf("DPFO", "ČSSZ", "VZP", "DPH"), vatPayerWithDpfo)
    }

    @Test
    fun `all submitted categories stop reminders including separate VAT status`() {
        val applicable = listOf("DPFO", "ČSSZ", "VZP", "DPH")
        val pending = TaxYearStatus(
            year = 2025,
            vzpSubmitted = true,
            csszSubmitted = true,
            dpfoSubmitted = false,
            dphSubmitted = false,
        )
        assertEquals(listOf("DPFO", "DPH"), pendingFilingCategories(pending, applicable))

        val allDone = pending.copy(dpfoSubmitted = true, dphSubmitted = true)
        assertTrue(pendingFilingCategories(allDone, applicable).isEmpty())
    }
}
