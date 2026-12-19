package xyz.mp3martin.defakto

import org.junit.Assert.assertEquals
import org.junit.Test
import xyz.mp3martin.defakto.domain.CzFormat

class PhoneFormatTest {

    @Test
    fun `formats Czech mobile numbers with 3-digit groups`() {
        assertEquals("+420 775 684 498", CzFormat.phone("+420775684498"))
        assertEquals("+420 775 684 498", CzFormat.phone("775684498"))
        assertEquals("+420 775 684 498", CzFormat.phone("+420 775 684 498"))
        assertEquals("+420 775 684 498", CzFormat.phone("00420 775 684 498"))
        assertEquals("+420 123 456 789", CzFormat.phone("123 456 789"))
    }

    @Test
    fun `leaves non-Czech or unparseable numbers untouched`() {
        assertEquals("+1 415 555 2671", CzFormat.phone("+1 415 555 2671"))
        assertEquals("123", CzFormat.phone("123"))
        assertEquals("+420 775 684", CzFormat.phone("+420 775 684"))
        assertEquals("775-684-498 ext. 2", CzFormat.phone("775-684-498 ext. 2"))
        assertEquals("", CzFormat.phone(""))
    }
}
