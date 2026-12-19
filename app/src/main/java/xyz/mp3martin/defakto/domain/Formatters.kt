package xyz.mp3martin.defakto.domain

import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

object CzFormat {
    private val dateFmt: DateTimeFormatter = DateTimeFormatter.ofPattern("d. M. yyyy", Locale.forLanguageTag("cs-CZ"))
    private val grouping = java.text.DecimalFormat("#,##0", java.text.DecimalFormatSymbols(Locale.forLanguageTag("cs-CZ")).apply {
        groupingSeparator = '\u00A0'
        decimalSeparator = ','
    })

    fun date(date: LocalDate?): String = date?.format(dateFmt) ?: ""

    /** Same as [date] but with non-breaking spaces so a date stays one unbreakable token. */
    fun dateNbsp(date: LocalDate?): String = date(date).replace(' ', '\u00A0')
    /** Whole Kc with Czech grouping: `12 500 Kc` (without suffix when [withSuffix] is false). */
    fun czkWhole(halere: Long, withSuffix: Boolean = true): String {
        val value = halere / 100
        val grouped = grouping.format(value)
        return if (withSuffix) "$grouped Kč" else grouped
    }

    fun czkLong(wholeCzk: Long, withSuffix: Boolean = true): String {
        val grouped = grouping.format(wholeCzk)
        return if (withSuffix) "$grouped Kč" else grouped
    }

    /** Halere rendered as `1 250,00 Kc` for invoice tables. */
    fun czkMoney(halere: Long): String {
        val whole = halere / 100
        val frac = kotlin.math.abs(halere % 100)
        val grouped = grouping.format(whole)
        return "$grouped,${frac.toString().padStart(2, '0')}"
    }

    fun czkMoneyWithSuffix(halere: Long): String = "${czkMoney(halere)} Kč"

    fun quantity(q: Double): String {
        return if (q == q.toLong().toDouble()) q.toLong().toString()
        else String.format(Locale.forLanguageTag("cs-CZ"), "%,.2f", q).trimEnd('0').trimEnd(',')
    }

    /** Parses user input like `1 250,00` / `1250.5` into halere. */
    fun parseMoneyToHalere(raw: String): Long? {
        val cleaned = raw.replace("\u00A0", "").replace(" ", "").replace("Kč", "").trim()
        if (cleaned.isEmpty()) return null
        val normalized = cleaned.replace(',', '.')
        val value = normalized.toDoubleOrNull() ?: return null
        return kotlin.math.round(value * 100).toLong()
    }

    /** Parses a non-negative numeric unit price; accepts `0` / `0,00`, rejects blank, invalid and negative values. */
    fun parseUnitPrice(raw: String): Double? {
        val cleaned = raw.replace("\u00A0", "").replace(" ", "").replace("Kč", "").trim()
        if (cleaned.isEmpty()) return null
        val value = cleaned.replace(',', '.').toDoubleOrNull() ?: return null
        return if (value.isFinite() && value >= 0.0) value else null
    }

    fun isValidInvoiceItem(description: String, priceRaw: String): Boolean =
        description.isNotBlank() && parseUnitPrice(priceRaw) != null

    fun parseQuantity(raw: String): Double? {
        val cleaned = raw.replace("\u00A0", "").replace(" ", "").trim()
        if (cleaned.isEmpty()) return null
        val normalized = cleaned.replace(',', '.')
        val v = normalized.toDoubleOrNull() ?: return null
        return if (v < 0) null else v
    }

    fun zip(raw: String): String {
        val digits = raw.filter { it.isDigit() }
        return if (digits.length == 5) "${digits.substring(0, 3)} ${digits.substring(3)}" else raw.trim()
    }

    /** Formats Czech numbers as `+420 XXX XXX XXX`; other/unparseable values are returned untouched. */
    fun phone(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return raw
        if (trimmed.any { !(it.isDigit() || it in "+ -().") }) return raw
        val digits = trimmed.filter { it.isDigit() }
        val local = when {
            trimmed.startsWith("+") -> {
                if (digits.length == 12 && digits.startsWith("420")) digits.substring(3) else return raw
            }
            trimmed.startsWith("00420") -> {
                if (digits.length == 14 && digits.startsWith("00420")) digits.substring(5) else return raw
            }
            digits.length == 9 -> digits
            digits.length == 12 && digits.startsWith("420") -> digits.substring(3)
            else -> return raw
        }
        return "+420 ${local.substring(0, 3)} ${local.substring(3, 6)} ${local.substring(6)}"
    }

    fun ico(raw: String): String = raw.filter { it.isDigit() }.take(8).padStart(8, '0').let {
        if (it.length == 8 && it != "00000000") it else raw.filter { it.isDigit() }
    }
}
