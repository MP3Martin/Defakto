package xyz.mp3martin.defakto

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import xyz.mp3martin.defakto.domain.HealthInsurer

class HealthInsurerTest {

    @Test
    fun `registry contains all seven czech public health insurers`() {
        assertEquals(7, HealthInsurer.entries.size)
        val expected = mapOf(
            "111" to "VZP" to "https://point.vzp.cz",
            "211" to "ZPMV" to "https://eforms.zpmvcr.cz",
            "205" to "ČPZP" to "https://portal.cpzp.cz",
            "207" to "OZP" to "https://www.vitakarta.cz",
            "201" to "VoZP" to "https://www.vozp.cz/klientsky-portal",
            "213" to "RBP" to "https://www.my213.cz",
            "209" to "ZPŠ" to "https://www.zpskoda.cz/podani-prehledu",
        )
        for ((pair, url) in expected) {
            val (code, shortName) = pair
            val insurer = HealthInsurer.fromCode(code)
            assertEquals(code, insurer.code)
            assertEquals(shortName, insurer.shortName)
            assertEquals(url, insurer.portalUrl)
            assertTrue(insurer.fullName.isNotBlank())
        }
    }

    @Test
    fun `unknown or missing codes fall back to VZP`() {
        assertEquals(HealthInsurer.VZP, HealthInsurer.fromCode(null))
        assertEquals(HealthInsurer.VZP, HealthInsurer.fromCode(""))
        assertEquals(HealthInsurer.VZP, HealthInsurer.fromCode("999"))
        assertEquals("111 – VZP", HealthInsurer.VZP.selectorLabel)
        assertEquals("VZP Point (111)", HealthInsurer.VZP.portalLinkLabel)
        assertEquals("eKomunikace ZPMV (211)", HealthInsurer.ZPMV.portalLinkLabel)
    }
}
