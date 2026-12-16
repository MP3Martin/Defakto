package xyz.mp3martin.defakto.domain

/** How the tax base (expenses) is calculated. */
enum class TaxMode {
    /** Výdajový paušál at the selected percent (30/40/60/80 or custom). */
    FLAT_RATE,

    /** Skutečné výdaje entered per year. */
    ACTUAL,

    /** Plain revenue/profit overview, no OSVČ insurance estimates. */
    OVERVIEW,
}

/** VAT breakdown derived from item line totals (bez DPH when the supplier is a VAT payer). */
data class VatBreakdown(
    val baseHalere: Long,
    val vatHalere: Long,
    val grossHalere: Long,
    /** rate percent -> (base, vat) in halere, sorted by rate descending. */
    val perRate: Map<Int, Pair<Long, Long>>,
)

object VatCalculator {

    /** Rounds half away from zero (line totals are non-negative here). */
    fun vatFor(baseHalere: Long, ratePercent: Int): Long =
        (baseHalere * ratePercent.coerceAtLeast(0) + 50) / 100

    /**
     * @param lines (lineTotalHalere bez DPH, vatRatePercent) pairs.
     * Non-VAT payers always get a flat breakdown with zero VAT.
     */
    fun breakdown(lines: List<Pair<Long, Int>>, isVatPayer: Boolean): VatBreakdown {
        val base = lines.sumOf { it.first }
        if (!isVatPayer) return VatBreakdown(base, 0, base, emptyMap())
        val perRate = lines.groupBy { it.second }
            .mapValues { (_, ls) ->
                val b = ls.sumOf { it.first }
                b to ls.sumOf { vatFor(it.first, it.second) }
            }
            .toSortedMap(compareByDescending { it })
        val vat = perRate.values.sumOf { it.second }
        return VatBreakdown(base, vat, base + vat, perRate)
    }
}
