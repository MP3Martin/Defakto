package xyz.mp3martin.defakto

import org.junit.Assert.assertEquals
import org.junit.Test
import xyz.mp3martin.defakto.domain.TaxAggregation
import xyz.mp3martin.defakto.domain.TaxCalculator
import xyz.mp3martin.defakto.domain.TaxInput
import xyz.mp3martin.defakto.domain.TaxInvoiceInput
import xyz.mp3martin.defakto.domain.TaxRules
import java.time.LocalDate

class TaxAggregationTest {

    private fun invoice(
        issue: LocalDate,
        paid: LocalDate? = null,
        duzp: LocalDate? = null,
        isPaid: Boolean = paid != null,
        baseHalere: Long = 100_000_00, // 100 000 Kc bez DPH
        declared: Boolean = true,
    ) = TaxInvoiceInput(
        isDeclared = declared,
        issueDate = issue,
        duzpDate = duzp,
        paidDate = paid,
        isPaid = isPaid,
        baseAmountHalere = baseHalere,
    )

    @Test
    fun `issued Dec 2026 paid Jan 2027 - income in 2027, turnover in 2026`() {
        val inv = invoice(
            issue = LocalDate.of(2026, 12, 20),
            paid = LocalDate.of(2027, 1, 15),
        )
        val y2026 = TaxAggregation.aggregate(listOf(inv), 2026)
        assertEquals(0L, y2026.paidRevenueHalere)
        assertEquals(100_000_00L, y2026.issuedHalere)

        val y2027 = TaxAggregation.aggregate(listOf(inv), 2027)
        assertEquals(100_000_00L, y2027.paidRevenueHalere)
        assertEquals(0L, y2027.issuedHalere)
    }

    @Test
    fun `unpaid invoice is turnover but never income`() {
        val inv = invoice(issue = LocalDate.of(2026, 5, 10), isPaid = false)
        val y2026 = TaxAggregation.aggregate(listOf(inv), 2026)
        assertEquals(0L, y2026.paidRevenueHalere)
        assertEquals(100_000_00L, y2026.issuedHalere)
        assertEquals(0L, TaxAggregation.aggregate(listOf(inv), 2027).paidRevenueHalere)
    }

    @Test
    fun `paid flag without paidDate falls back to issue year`() {
        val inv = invoice(issue = LocalDate.of(2026, 3, 1), paid = null, isPaid = true)
        assertEquals(100_000_00L, TaxAggregation.aggregate(listOf(inv), 2026).paidRevenueHalere)
    }

    @Test
    fun `VAT turnover follows DUZP not issue date`() {
        // Supply in Dec 2026 (DUZP), invoiced Jan 2027, paid Feb 2027.
        val inv = invoice(
            issue = LocalDate.of(2027, 1, 31),
            duzp = LocalDate.of(2026, 12, 15),
            paid = LocalDate.of(2027, 2, 10),
        )
        assertEquals(100_000_00L, TaxAggregation.aggregate(listOf(inv), 2026).issuedHalere)
        assertEquals(0L, TaxAggregation.aggregate(listOf(inv), 2027).issuedHalere)
        assertEquals(0L, TaxAggregation.aggregate(listOf(inv), 2026).paidRevenueHalere)
        assertEquals(100_000_00L, TaxAggregation.aggregate(listOf(inv), 2027).paidRevenueHalere)
    }

    @Test
    fun `jobs excluded and amounts summed across invoices`() {
        val a = invoice(
            issue = LocalDate.of(2026, 2, 1), paid = LocalDate.of(2026, 2, 20),
            baseHalere = 30_000_00,
        )
        val b = invoice(
            issue = LocalDate.of(2026, 12, 20), paid = LocalDate.of(2027, 1, 15),
            baseHalere = 70_000_00,
        )
        val job = invoice(
            issue = LocalDate.of(2026, 4, 1), paid = LocalDate.of(2026, 4, 2),
            baseHalere = 999_000_00, declared = false,
        )
        val y2026 = TaxAggregation.aggregate(listOf(a, b, job), 2026)
        assertEquals(30_000_00L, y2026.paidRevenueHalere)
        assertEquals(100_000_00L, y2026.issuedHalere)
        val y2027 = TaxAggregation.aggregate(listOf(a, b, job), 2027)
        assertEquals(70_000_00L, y2027.paidRevenueHalere)
    }

    @Test
    fun `dec-issued jan-paid invoice creates no 2026 tax base but full 2027 income`() {
        val inv = invoice(
            issue = LocalDate.of(2026, 12, 20),
            paid = LocalDate.of(2027, 1, 15),
        )
        fun taxFor(year: Int): xyz.mp3martin.defakto.domain.TaxResult {
            val agg = TaxAggregation.aggregate(listOf(inv), year)
            return TaxCalculator.calculate(
                TaxInput(
                    paidRevenueHalere = agg.paidRevenueHalere,
                    issuedHalere = agg.issuedHalere,
                    rules = TaxRules.forYear(year),
                )
            )
        }
        val t2026 = taxFor(2026)
        assertEquals(0L, t2026.paidRevenueCzk)
        assertEquals(0L, t2026.taxBaseCzk)
        assertEquals(100_000L, t2026.issuedCzk)

        val t2027 = taxFor(2027)
        assertEquals(100_000L, t2027.paidRevenueCzk)
        assertEquals(40_000L, t2027.taxBaseCzk) // 60 % pausal
        assertEquals(0L, t2027.issuedCzk)
    }
}
