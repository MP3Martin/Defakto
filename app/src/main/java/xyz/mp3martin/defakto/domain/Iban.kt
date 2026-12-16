package xyz.mp3martin.defakto.domain

/** Czech IBAN conversion and validation. Pure Kotlin, unit-testable. */
object CzechIban {

    data class ParsedAccount(
        val prefix: String,      // 6 digits, zero padded
        val account: String,     // 10 digits, zero padded
        val bankCode: String,    // 4 digits
    ) {
        val bban: String get() = bankCode + prefix + account
        val czechFormat: String
            get() {
                val p = prefix.trimStart('0')
                val a = account.trimStart('0').ifEmpty { "0" }
                return if (p.isEmpty()) "$a/$bankCode" else "$p-$a/$bankCode"
            }
    }

    /**
     * Parses `[prefix-]account/bankCode`. Accepts spaces and common separators.
     * Returns null when the shape is not a plausible Czech account number.
     */
    fun parseCzechAccount(raw: String): ParsedAccount? {
        val cleaned = raw.trim().replace(" ", "")
        if (cleaned.isEmpty()) return null
        val slash = cleaned.lastIndexOf('/')
        if (slash <= 0 || slash == cleaned.length - 1) return null
        val bankCode = cleaned.substring(slash + 1)
        val before = cleaned.substring(0, slash)
        if (!bankCode.all { it.isDigit() } || bankCode.length != 4) return null
        val parts = before.split('-', '_')
        if (parts.size > 2) return null
        val prefixRaw = if (parts.size == 2) parts[0] else ""
        val accountRaw = parts.last()
        if (!accountRaw.all { it.isDigit() } || accountRaw.isEmpty() || accountRaw.length > 10) return null
        if (prefixRaw.isNotEmpty() && (!prefixRaw.all { it.isDigit() } || prefixRaw.length > 6)) return null
        // An account number must not be all zeros.
        if (accountRaw.all { it == '0' }) return null
        return ParsedAccount(
            prefix = prefixRaw.padStart(6, '0'),
            account = accountRaw.padStart(10, '0'),
            bankCode = bankCode,
        )
    }

    /** Computes a valid Czech IBAN (with check digits and space grouping) or null. */
    fun toCzechIban(rawAccount: String): String? {
        val parsed = parseCzechAccount(rawAccount) ?: return null
        return formatIban(bbanToIban(parsed.bban))
    }

    fun bbanToIban(bban: String): String {
        require(bban.length == 20 && bban.all { it.isDigit() }) { "BBAN must be 20 digits" }
        // CZ = 12,35 ; check digits placeholder 00 ; mod-97 == 1
        val rearranged = bban + "1235" + "00"
        val check = 98 - mod97(rearranged)
        val checkStr = check.toString().padStart(2, '0')
        return "CZ$checkStr$bban"
    }

    fun formatIban(iban: String): String =
        iban.replace(" ", "").uppercase().chunked(4).joinToString(" ")

    fun isValidIban(raw: String): Boolean {
        val iban = raw.replace(" ", "").uppercase()
        if (iban.length != 24) return false
        if (!iban.startsWith("CZ")) return false
        if (!iban.substring(2).all { it.isDigit() }) return false
        val rearranged = iban.substring(4) + iban.substring(0, 4).map { ch ->
            if (ch.isDigit()) ch.toString() else (ch - 'A' + 10).toString()
        }.joinToString("")
        return mod97(rearranged) == 1
    }

    private fun mod97(numeric: String): Int {
        var remainder = 0
        for (ch in numeric) {
            if (ch.isDigit()) {
                remainder = (remainder * 10 + (ch - '0')) % 97
            } else {
                val v = ch - 'A' + 10
                remainder = (remainder * 10 + v / 10) % 97
                remainder = (remainder * 10 + v % 10) % 97
            }
        }
        return remainder
    }
}
