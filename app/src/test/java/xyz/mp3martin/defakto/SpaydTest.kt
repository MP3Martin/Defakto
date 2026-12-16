package xyz.mp3martin.defakto

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import xyz.mp3martin.defakto.domain.CzechIban
import xyz.mp3martin.defakto.domain.Spayd
import java.time.LocalDate

class SpaydTest {

    private val iban = CzechIban.toCzechIban("123456789/0100")!!

    @Test
    fun `builds spd payload with all fields`() {
        val payload = Spayd.build(
            iban = iban,
            amountHalere = 125050,
            variableSymbol = "20260001",
            dueDate = LocalDate.of(2026, 12, 27),
            message = "Faktura 20260001",
            constantSymbol = "0308",
        )
        assertTrue(payload.startsWith("SPD*1.0*ACC:"))
        assertTrue(payload.contains("*AM:1250.50*"))
        assertTrue(payload.contains("*CC:CZK*"))
        assertTrue(payload.contains("*X-VS:20260001*"))
        assertTrue(payload.contains("*X-KS:0308*"))
        assertTrue(payload.contains("*DT:20261227*"))
        assertTrue(payload.contains("*MSG:Faktura 20260001"))
        assertEquals("CZ", iban.replace(" ", "").substring(0, 2))
    }

    @Test
    fun `strips asterisks from message`() {
        val payload = Spayd.build(iban, 10000, "123", null, message = "a*b")
        assertTrue(payload.endsWith("*MSG:ab"))
    }

    @Test
    fun `omits empty variable symbol and due date`() {
        val payload = Spayd.build(iban, 10000, "", null)
        assertTrue(!payload.contains("X-VS"))
        assertTrue(!payload.contains("*DT:"))
    }
}
