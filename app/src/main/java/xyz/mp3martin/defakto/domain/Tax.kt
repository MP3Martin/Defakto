package xyz.mp3martin.defakto.domain

import kotlin.math.ceil

/** Bundled Czech tax rules. Editable in Settings; seeded into the database. */
data class TaxRules(
    val year: Int,
    val dpfoRevenueThresholdCzk: Long = 50_000,
    val csszSideActivityProfitLimitCzk: Long = 117_521,
    val vatTurnoverLimitCzk: Long = VAT_TURNOVER_FIRST_THRESHOLD_CZK,
    val basicTaxpayerCreditCzk: Long = 30_840,
    val flatRate60CapCzk: Long = 1_200_000,
    val vatTurnoverMandatoryLimitCzk: Long = VAT_TURNOVER_MANDATORY_THRESHOLD_CZK,
) {
    companion object {
        /** Verified rules: 2026 keeps the lower thresholds, 2027+ uses the new ones.
         *  Years beyond the last verified year (2027) reuse the 2027 values as an
         *  unverified fallback (see ResolvedTaxRules / fallback label). */
        fun forYear(year: Int): TaxRules = when {
            year <= 2026 -> TaxRules(
                year = year,
                dpfoRevenueThresholdCzk = 50_000,
                csszSideActivityProfitLimitCzk = 117_521,
            )
            else -> TaxRules(
                year = year,
                dpfoRevenueThresholdCzk = 100_000,
                csszSideActivityProfitLimitCzk = 123_991,
            )
        }
    }
}

/** Resolved tax rules for a selected year, including fallback handling for
 *  years without a verified database row. */
data class ResolvedTaxRules(
    val rules: TaxRules,
    val isFallback: Boolean = false,
    val sourceYear: Int = rules.year,
)

const val VAT_TURNOVER_FIRST_THRESHOLD_CZK = 2_000_000L
const val VAT_TURNOVER_MANDATORY_THRESHOLD_CZK = 2_536_500L

enum class VatThresholdStatus { BELOW_FIRST, BETWEEN_FIRST_AND_MANDATORY, AT_OR_ABOVE_MANDATORY }

data class VatThresholdAssessment(
    val turnoverCzk: Long,
    val firstThresholdCzk: Long,
    val mandatoryThresholdCzk: Long,
    val status: VatThresholdStatus,
    val firstThresholdCrossed: Boolean,
    val mandatoryThresholdCrossed: Boolean,
)

/** Calendar-year Czech VAT registration turnover assessment (§ 6 / § 94 ZDPH). */
fun assessVatTurnover(turnoverCzk: Long, rules: TaxRules): VatThresholdAssessment {
    val turnover = turnoverCzk.coerceAtLeast(0)
    val first = rules.vatTurnoverLimitCzk
    val mandatory = rules.vatTurnoverMandatoryLimitCzk
    val firstCrossed = turnover >= first
    val mandatoryCrossed = turnover >= mandatory
    val status = when {
        mandatoryCrossed -> VatThresholdStatus.AT_OR_ABOVE_MANDATORY
        firstCrossed -> VatThresholdStatus.BETWEEN_FIRST_AND_MANDATORY
        else -> VatThresholdStatus.BELOW_FIRST
    }
    return VatThresholdAssessment(
        turnoverCzk = turnover,
        firstThresholdCzk = first,
        mandatoryThresholdCzk = mandatory,
        status = status,
        firstThresholdCrossed = firstCrossed,
        mandatoryThresholdCrossed = mandatoryCrossed,
    )
}

/** Statutory flat-rate expense caps by percent (revenue cap 2 000 000 Kc). */
fun flatRateCapCzk(percent: Int, rules: TaxRules): Long = when (percent.coerceIn(0, 100)) {
    60 -> rules.flatRate60CapCzk
    80 -> 1_600_000
    40 -> 800_000
    30 -> 600_000
    else -> rules.vatTurnoverLimitCzk * percent.coerceIn(0, 100) / 100
}

data class TaxInput(
    /** Paid declared invoices in the year, in halere (bez DPH for VAT payers). */
    val paidRevenueHalere: Long,
    /** All issued declared invoices in the year, in halere (for VAT turnover limit). */
    val issuedHalere: Long,
    val flatRatePercent: Int = 60,
    val mode: TaxMode = TaxMode.FLAT_RATE,
    /** Skutečné výdaje for the year, Kc (ACTUAL / OVERVIEW modes). */
    val actualExpensesCzk: Long = 0,
    val isSecondaryActivity: Boolean = true,
    val activeMonths: Int = 12,
    val paidVzpAdvancesCzk: Long = 0,
    val paidCsszAdvancesCzk: Long = 0,
    val rules: TaxRules,
)

data class TaxResult(
    val paidRevenueCzk: Long,
    val issuedCzk: Long,
    val expensesCzk: Long,
    val taxBaseCzk: Long,
    val dpfoBeforeCreditCzk: Long,
    val dpfoEstimateCzk: Long,
    val vzpGrossCzk: Long,
    val vzpEstimateCzk: Long,
    val csszGrossCzk: Long,
    val csszEstimateCzk: Long,
    val csszProfitLimitCzk: Long,
    val dpfoRequired: Boolean,
    val flatRateCapped: Boolean,
)

/** Czech OSVC tax estimates. All money in whole Kc except the halere inputs. */
object TaxCalculator {

    private fun halereToCzk(halere: Long): Long = halere / 100

    private fun ceilDiv(a: Long, b: Long): Long = if (a <= 0) 0 else (a + b - 1) / b

    fun calculate(input: TaxInput): TaxResult {
        val paid = halereToCzk(input.paidRevenueHalere)
        val issued = halereToCzk(input.issuedHalere)
        val rules = input.rules

        val percent = input.flatRatePercent.coerceIn(0, 100)
        val cap = flatRateCapCzk(percent, rules)
        val rawExpenses = paid * percent / 100
        val capped = input.mode == TaxMode.FLAT_RATE && rawExpenses > cap
        val expenses = when (input.mode) {
            TaxMode.FLAT_RATE -> minOf(rawExpenses, cap)
            TaxMode.ACTUAL, TaxMode.OVERVIEW -> input.actualExpensesCzk.coerceAtLeast(0)
        }
        val base = (paid - expenses).coerceAtLeast(0)

        // DPFO: 15 % of base rounded down to whole hundreds, minus basic credit.
        val roundedBase = (base / 100) * 100
        val dpfoBeforeCredit = roundedBase * 15 / 100
        val dpfo = maxOf(0L, dpfoBeforeCredit - rules.basicTaxpayerCreditCzk)

        // VZP: 13.5 % of half the base = base * 27 / 400, rounded up.
        // No OSVČ insurance estimates in OVERVIEW mode.
        val overview = input.mode == TaxMode.OVERVIEW
        val vzpGross = if (overview) 0L else ceilDiv(base * 27, 400)
        val vzp = if (overview) 0L else maxOf(0L, vzpGross - input.paidVzpAdvancesCzk.coerceAtLeast(0))

        // CSSZ: prorated side-activity limit for partial first years.
        val months = input.activeMonths.coerceIn(1, 12)
        val proratedLimit = ceil(rules.csszSideActivityProfitLimitCzk.toDouble() * months / 12.0).toLong()
        val csszApplies = !overview && !(input.isSecondaryActivity && base < proratedLimit)
        val csszGross = if (csszApplies) ceilDiv(base * 803, 5000) else 0L // base * 0.55 * 0.292, rounded up
        val cssz = if (csszApplies) maxOf(0L, csszGross - input.paidCsszAdvancesCzk.coerceAtLeast(0)) else 0L

        return TaxResult(
            paidRevenueCzk = paid,
            issuedCzk = issued,
            expensesCzk = expenses,
            taxBaseCzk = base,
            dpfoBeforeCreditCzk = dpfoBeforeCredit,
            dpfoEstimateCzk = dpfo,
            vzpGrossCzk = vzpGross,
            vzpEstimateCzk = vzp,
            csszGrossCzk = csszGross,
            csszEstimateCzk = cssz,
            csszProfitLimitCzk = proratedLimit,
            dpfoRequired = paid > rules.dpfoRevenueThresholdCzk,
            flatRateCapped = capped,
        )
    }
}
