package xyz.mp3martin.defakto

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import xyz.mp3martin.defakto.domain.CzechIban

class IbanTest {

    @Test
    fun `converts plain czech account to iban`() {
        val iban = CzechIban.toCzechIban("123456789/0100")
        assertNotNull(iban)
        assertTrue(CzechIban.isValidIban(iban!!))
        // CZ + check digits + 0100 + 000000 + 0123456789
        assertTrue(iban.replace(" ", "").startsWith("CZ"))
        assertEquals(24, iban.replace(" ", "").length)
        assertTrue(iban.replace(" ", "").contains("01000000000123456789"))
    }

    @Test
    fun `converts account with prefix`() {
        val iban = CzechIban.toCzechIban("123456-123456789/0100")
        assertNotNull(iban)
        assertTrue(CzechIban.isValidIban(iban!!))
        assertTrue(iban.replace(" ", "").contains("01001234560123456789"))
    }

    @Test
    fun `rejects invalid shapes`() {
        assertNull(CzechIban.toCzechIban("12345"))
        assertNull(CzechIban.toCzechIban("not-an-account"))
        assertNull(CzechIban.toCzechIban("123456789/010"))
        assertNull(CzechIban.toCzechIban("0000000000/0100"))
        assertNull(CzechIban.toCzechIban(""))
    }

    @Test
    fun `validates iban check digits`() {
        val good = CzechIban.bbanToIban("01000000000123456789")
        assertTrue(CzechIban.isValidIban(good))
        assertTrue(CzechIban.isValidIban(CzechIban.formatIban(good)))
        val bad = good.dropLast(1) + if (good.last() == '0') '1' else '0'
        assertFalse(CzechIban.isValidIban(bad))
        assertFalse(CzechIban.isValidIban("CZ001234"))
    }

    @Test
    fun `parses short account by zero padding`() {
        val parsed = CzechIban.parseCzechAccount("19/0300")
        assertNotNull(parsed)
        assertEquals("000019", parsed!!.account.takeLast(6))
        assertEquals("0300", parsed.bankCode)
    }
}
