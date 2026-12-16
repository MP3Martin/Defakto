package xyz.mp3martin.defakto

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import xyz.mp3martin.defakto.data.remote.AresClient

class AresClientTest {

    @Test
    fun `parses city address with street name`() {
        val body = """
            {
              "ico": "27082440",
              "obchodniJmeno": "Testovací firma s.r.o.",
              "dic": "CZ27082440",
              "sidlo": {
                "nazevUlice": "Václavské náměstí",
                "cisloDomovni": "1",
                "cisloOrientacni": "5",
                "nazevObce": "Praha",
                "psc": "11000",
                "textovaAdresa": "Václavské náměstí 1/5, 110 00 Praha"
              }
            }
        """.trimIndent()

        val result = AresClient.parse(body, "27082440")

        assertEquals("27082440", result.ico)
        assertEquals("Testovací firma s.r.o.", result.name)
        assertEquals("CZ27082440", result.dic)
        assertEquals("Václavské náměstí 1/5", result.street)
        assertEquals("Praha", result.city)
        assertEquals("110 00", result.zip)
    }

    @Test
    fun `parses village address without street name`() {
        val body = """
            {
              "ico": "14292441",
              "obchodniJmeno": "Vesnická firma",
              "sidlo": {
                "nazevObce": "Chvalkovice",
                "cisloDomovni": "135",
                "psc": "55204",
                "textovaAdresa": "Chvalkovice 135, 552 04 Chvalkovice"
              }
            }
        """.trimIndent()

        val result = AresClient.parse(body, "14292441")

        assertEquals("14292441", result.ico)
        assertEquals("Vesnická firma", result.name)
        assertNull(result.dic)
        assertEquals("Chvalkovice 135", result.street)
        assertEquals("Chvalkovice", result.city)
        assertEquals("552 04", result.zip)
    }

    @Test
    fun `parses village part name when street is absent`() {
        val body = """
            {
              "ico": "14292441",
              "obchodniJmeno": "Vesnická firma",
              "sidlo": {
                "nazevCastiObce": "Chvalkovice",
                "nazevObce": "Chvalkovice",
                "cisloDomovni": "135",
                "psc": "55204"
              }
            }
        """.trimIndent()

        val result = AresClient.parse(body, "14292441")

        assertEquals("Chvalkovice 135", result.street)
        assertEquals("Chvalkovice", result.city)
        assertEquals("552 04", result.zip)
        assertEquals("", result.registryNote)
    }

    @Test
    fun `registry note for OSVC legal form`() {
        val body = """
            {
              "ico": "12345678",
              "obchodniJmeno": "Jan Novak",
              "pravniForma": "101",
              "sidlo": { "nazevObce": "Praha", "psc": "11000" }
            }
        """.trimIndent()

        val result = AresClient.parse(body, "12345678")

        assertEquals("Fyzická osoba zapsaná v živnostenském rejstříku.", result.registryNote)
    }

    @Test
    fun `registry note for company with known registry court`() {
        val body = """
            {
              "ico": "27082440",
              "obchodniJmeno": "Testovací firma s.r.o.",
              "pravniForma": "121",
              "dalsiUdaje": { "spisovaZnacka": "C 12345/KSHK" },
              "sidlo": { "nazevObce": "Praha", "psc": "11000" }
            }
        """.trimIndent()

        val result = AresClient.parse(body, "27082440")

        assertEquals(
            "Společnost zapsaná v obchodním rejstříku vedeném u Krajského soudu v Hradci Králové, oddíl C, vložka 12345.",
            result.registryNote,
        )
    }

    @Test
    fun `registry note falls back to file reference for unknown court`() {
        val body = """
            {
              "ico": "27082440",
              "obchodniJmeno": "Testovací firma s.r.o.",
              "pravniForma": "121",
              "dalsiUdaje": { "spisovaZnacka": "C 999/XXXX" },
              "sidlo": { "nazevObce": "Praha", "psc": "11000" }
            }
        """.trimIndent()

        val result = AresClient.parse(body, "27082440")

        assertEquals("Společnost zapsaná v obchodním rejstříku, sp. zn. C 999/XXXX.", result.registryNote)
    }
}
