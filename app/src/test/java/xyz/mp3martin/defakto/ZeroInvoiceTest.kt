package xyz.mp3martin.defakto

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import xyz.mp3martin.defakto.domain.CzFormat
import xyz.mp3martin.defakto.domain.CzechIban
import xyz.mp3martin.defakto.domain.Spayd
import xyz.mp3martin.defakto.domain.shouldRenderPaymentQr

class ZeroInvoiceTest {

    @Test
    fun `zero priced warranty service validates and pdf omits payment qr`() {
        assertTrue(CzFormat.isValidInvoiceItem("Záruční servis", "0"))
        assertTrue(CzFormat.isValidInvoiceItem("Záruční servis", "0,00"))
        assertTrue(CzFormat.isValidInvoiceItem("Záruční servis", "0.00"))
        assertEquals(0L, CzFormat.parseMoneyToHalere("0,00"))

        assertFalse(CzFormat.isValidInvoiceItem("Záruční servis", ""))
        assertFalse(CzFormat.isValidInvoiceItem("Záruční servis", "abc"))
        assertFalse(CzFormat.isValidInvoiceItem("Záruční servis", "-1"))
        assertFalse(CzFormat.isValidInvoiceItem("", "0"))

        val iban = CzechIban.toCzechIban("123456789/0100")!!
        assertFalse(shouldRenderPaymentQr(isInvoice = true, isBankTransfer = true, iban = iban, totalHalere = 0L))
        assertFalse(shouldRenderPaymentQr(isInvoice = true, isBankTransfer = true, iban = iban, totalHalere = -1L))
        assertTrue(shouldRenderPaymentQr(isInvoice = true, isBankTransfer = true, iban = iban, totalHalere = 1L))
        assertThrows(IllegalArgumentException::class.java) {
            Spayd.build(iban, 0L, "20260001", null)
        }
    }
}
