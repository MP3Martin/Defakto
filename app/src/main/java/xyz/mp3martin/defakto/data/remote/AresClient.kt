package xyz.mp3martin.defakto.data.remote

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import xyz.mp3martin.defakto.domain.CzFormat
import java.io.IOException
import java.util.concurrent.TimeUnit

data class AresResult(
    val ico: String,
    val name: String,
    val dic: String?,
    val street: String,
    val city: String,
    val zip: String,
    val registryNote: String = "",
)

/** Keyless ARES REST API v1.4 client. Parsing uses org.json string keys, so R8 minification cannot break it. */
class AresClient(
    private val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build(),
) {
    suspend fun lookup(icoRaw: String, lang: String = "cs"): Result<AresResult> = runCatching {
        val en = lang == "en"
        val digits = icoRaw.filter { it.isDigit() }
        require(digits.isNotEmpty()) { if (en) "IČO must have 8 digits" else "IČO musí mít 8 číslic" }
        val ico = digits.takeLast(8).padStart(8, '0')
        val request = Request.Builder()
            .url("https://ares.gov.cz/ekonomicke-subjekty-v-be/rest/ekonomicke-subjekty/$ico")
            .header("Accept", "application/json")
            .header("User-Agent", "Defakto-Android/1.0")
            .get()
            .build()
        withContext(Dispatchers.IO) {
            try {
                http.newCall(request).execute().use { response ->
                    val body = response.body.string()
                    check(response.isSuccessful) {
                        if (response.code == 404) {
                            if (en) "No subject with this IČO was found in ARES. Please check the IČO, or fill in the details manually."
                            else "V ARES jsme nenašli subjekt s tímto IČO. Zkontroluj prosím IČO, nebo údaje vyplň ručně."
                        } else {
                            if (en) "ARES is not responding right now (error ${response.code}). Please try again later, or fill in the details manually."
                            else "ARES právě neodpovídá (chyba ${response.code}). Zkus to prosím později, nebo údaje vyplň ručně."
                        }
                    }
                    parse(body, ico, lang)
                }
            } catch (e: IOException) {
                throw IllegalStateException(
                    if (en) "Could not connect to ARES. Please check your internet connection, or fill in the details manually."
                    else "Nepodařilo se připojit k ARES. Zkontroluj prosím internet, nebo údaje vyplň ručně",
                    e,
                )
            }
        }
    }

    companion object {
        const val OSVC_REGISTER_NOTE: String = "Fyzická osoba zapsaná v živnostenském rejstříku."
        const val SRO_REGISTER_NOTE: String =
            "Společnost zapsaná v obchodním rejstříku vedeném u Krajského soudu v [Město], oddíl C, vložka [číslo]."

        private val REGISTRY_COURTS = mapOf(
            "MSPH" to "Městského soudu v Praze",
            "KSBR" to "Krajského soudu v Brně",
            "KSOS" to "Krajského soudu v Ostravě",
            "KSHK" to "Krajského soudu v Hradci Králové",
            "KSPL" to "Krajského soudu v Plzni",
            "KSCB" to "Krajského soudu v Českých Budějovicích",
            "KSUL" to "Krajského soudu v Ústí nad Labem",
        )

        /**
         * Builds the invoice registry note from the ARES legal form and file
         * reference (`spisovaZnacka`, e.g. "C 12345/KSHK"). OSVČ forms
         * 101/105/107 get the trade-register note, subjects with a file
         * reference get the commercial-register note with the registry court
         * decoded from the suffix, anything else gets no note.
         */
        fun buildRegistryNote(pravniForma: String?, spisovaZnacka: String?): String {
            val forma = pravniForma?.trim()?.removeSuffix(".0")
            if (forma in setOf("101", "105", "107")) return OSVC_REGISTER_NOTE
            val spis = spisovaZnacka?.trim().orEmpty()
            if (spis.isEmpty()) return ""
            val courtCode = if (spis.contains('/')) spis.substringAfterLast('/').trim().uppercase() else ""
            val court = REGISTRY_COURTS[courtCode]
            val leftPart = spis.substringBeforeLast('/').trim()
            val match = Regex("""^([A-Za-z]{1,3})\s+(\d+)""").find(leftPart)
            return if (court != null && match != null) {
                "Společnost zapsaná v obchodním rejstříku vedeném u $court, " +
                    "oddíl ${match.groupValues[1].uppercase()}, vložka ${match.groupValues[2]}."
            } else {
                "Společnost zapsaná v obchodním rejstříku, sp. zn. $spis."
            }
        }

        fun parse(body: String, fallbackIco: String, lang: String = "cs"): AresResult {
            val en = lang == "en"
            val root = try {
                JSONObject(body)
            } catch (e: org.json.JSONException) {
                throw IllegalStateException(
                    if (en) "ARES returned an unexpected response. Please try again later, or fill in the details manually."
                    else "ARES odpověděl neočekávaně. Zkuste to prosím později, nebo údaje vyplňte ručně.",
                    e,
                )
            }
            fun optStr(obj: JSONObject?, key: String): String? =
                obj?.optString(key)?.trim()?.takeIf { it.isNotEmpty() && it != "null" }

            val sidlo = root.optJSONObject("sidlo")
            val domovni = optStr(sidlo, "cisloDomovni")
            val orientacni = optStr(sidlo, "cisloOrientacni")
            val numberPart = when {
                domovni != null && orientacni != null -> "$domovni/$orientacni"
                domovni != null -> domovni
                else -> orientacni.orEmpty()
            }
            // ARES sidlo keys: nazevUlice (street name, absent for villages),
            // nazevCastiObce (village part), nazevObce (municipality).
            val streetBase = optStr(sidlo, "nazevUlice")
                ?: optStr(sidlo, "nazevCastiObce")
                ?: optStr(sidlo, "nazevObce")
            val streetFromParts = listOfNotNull(
                streetBase,
                numberPart.takeIf { it.isNotBlank() },
            ).joinToString(" ").trim()
            val street = streetFromParts.ifBlank { optStr(sidlo, "textovaAdresa").orEmpty() }
            val icoDigits = root.optString("ico").filter { it.isDigit() }
            val dalsiUdaje = root.optJSONObject("dalsiUdaje")
            return AresResult(
                ico = if (icoDigits.isEmpty()) fallbackIco else icoDigits.takeLast(8).padStart(8, '0'),
                name = optStr(root, "obchodniJmeno").orEmpty(),
                dic = optStr(root, "dic"),
                street = street,
                city = optStr(sidlo, "nazevObce").orEmpty(),
                zip = CzFormat.zip(optStr(sidlo, "psc").orEmpty()),
                registryNote = buildRegistryNote(
                    pravniForma = optStr(root, "pravniForma"),
                    spisovaZnacka = optStr(dalsiUdaje, "spisovaZnacka"),
                ),
            )
        }
    }
}
