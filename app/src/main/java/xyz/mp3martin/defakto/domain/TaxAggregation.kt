package xyz.mp3martin.defakto.domain

import java.time.LocalDate

/**
 * Minimal invoice view needed for yearly tax aggregation.
 * Amounts are bez DPH (tax base) in halere.
 */
data class TaxInvoiceInput(
    val isDeclared: Boolean,
    val issueDate: LocalDate,
    val duzpDate: LocalDate? = null,
    val paidDate: LocalDate? = null,
    val isPaid: Boolean = false,
    val baseAmountHalere: Long = 0,
)

data class YearAggregation(
    /** Příjmy uhrazené v roce (cash basis: paid date, bez DPH). */
    val paidRevenueHalere: Long,
    /** Obrat pro limit DPH: taxable supplies by DUZP in the year (bez DPH). */
    val issuedHalere: Long,
)

/**
 * Czech-law aggregation for a selected calendar year:
 * - Income (příjmy) for daň z příjmů under daňová evidence / paušál is cash-basis:
 *   an invoice counts in the year it was PAID ((paidDate ?: issueDate).year),
 *   and only when actually paid. Issued in Dec 2026, paid in Jan 2027 means
 *   zero income in 2026 and full income in 2027.
 * - VAT turnover (obrat, § 4a ZDPH) is accrual by DUZP (date of the taxable
 *   supply), bez DPH, regardless of payment. DUZP falls back to the issue
 *   date when not set separately, which is the common case.
 */
object TaxAggregation {
    fun aggregate(invoices: List<TaxInvoiceInput>, year: Int): YearAggregation {
        val declared = invoices.filter { it.isDeclared }
        val paid = declared
            .filter { e -> e.isPaid && (e.paidDate ?: e.issueDate).year == year }
            .sumOf { it.baseAmountHalere }
        val issued = declared
            .filter { (it.duzpDate ?: it.issueDate).year == year }
            .sumOf { it.baseAmountHalere }
        return YearAggregation(paidRevenueHalere = paid, issuedHalere = issued)
    }
}
