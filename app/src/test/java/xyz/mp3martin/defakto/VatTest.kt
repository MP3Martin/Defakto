package xyz.mp3martin.defakto

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import xyz.mp3martin.defakto.domain.TaxCalculator
import xyz.mp3martin.defakto.domain.TaxInput
import xyz.mp3martin.defakto.domain.TaxMode
import xyz.mp3martin.defakto.domain.TaxRules
import xyz.mp3martin.defakto.domain.VatCalculator
import xyz.mp3martin.defakto.domain.flatRateCapCzk

class VatTest {

    @Test
    fun `vat breakdown groups rates and sums gross`() {
        val b = VatCalculator.breakdown(
            listOf(100_000L to 21, 50_000L to 21, 10_000L to 12),
            isVatPayer = true,
        )
        assertEquals(160_000L, b.baseHalere)
        // 21 % of 150 000 = 31 500; 12 % of 10 000 = 1 200
        assertEquals(31_500L, b.perRate[21]?.second)
        assertEquals(1_200L, b.perRate[12]?.second)
        assertEquals(32_700L, b.vatHalere)
        assertEquals(192_700L, b.grossHalere)
        assertEquals(listOf(21, 12), b.perRate.keys.toList())
    }

    @Test
    fun `non payer breakdown has no vat`() {
        val b = VatCalculator.breakdown(listOf(100_000L to 21), isVatPayer = false)
        assertEquals(100_000L, b.baseHalere)
        assertEquals(0L, b.vatHalere)
        assertEquals(100_000L, b.grossHalere)
        assertTrue(b.perRate.isEmpty())
    }

    @Test
    fun `vat rounds half up per line`() {
        assertEquals(11L, VatCalculator.vatFor(50L, 21)) // 10.5 -> 11
        assertEquals(0L, VatCalculator.vatFor(100L, 0))
        assertEquals(21L, VatCalculator.vatFor(100L, 21))
    }

    @Test
    fun `flat rate caps by percent`() {
        val rules = TaxRules.forYear(2026)
        assertEquals(600_000L, flatRateCapCzk(30, rules))
        assertEquals(800_000L, flatRateCapCzk(40, rules))
        assertEquals(1_200_000L, flatRateCapCzk(60, rules))
        assertEquals(1_600_000L, flatRateCapCzk(80, rules))
        assertEquals(1_000_000L, flatRateCapCzk(50, rules))
    }

    private fun input(
        paidHalere: Long,
        percent: Int = 60,
        mode: TaxMode = TaxMode.FLAT_RATE,
        actualCzk: Long = 0,
    ) = TaxInput(
        paidRevenueHalere = paidHalere,
        issuedHalere = paidHalere,
        flatRatePercent = percent,
        mode = mode,
        actualExpensesCzk = actualCzk,
        rules = TaxRules.forYear(2026),
    )

    @Test
    fun `flat rate 80 percent caps at 1600000`() {
        val r = TaxCalculator.calculate(input(3_000_000_00, percent = 80))
        assertEquals(1_600_000L, r.expensesCzk)
        assertTrue(r.flatRateCapped)
        assertEquals(1_400_000L, r.taxBaseCzk)
    }

    @Test
    fun `actual expenses mode uses entered expenses`() {
        val r = TaxCalculator.calculate(input(100_000_00, mode = TaxMode.ACTUAL, actualCzk = 37_500))
        assertEquals(37_500L, r.expensesCzk)
        assertEquals(62_500L, r.taxBaseCzk)
        assertEquals(false, r.flatRateCapped)
    }

    @Test
    fun `overview mode has no insurance estimates`() {
        val r = TaxCalculator.calculate(input(1_000_000_00, mode = TaxMode.OVERVIEW, actualCzk = 200_000))
        assertEquals(200_000L, r.expensesCzk)
        assertEquals(800_000L, r.taxBaseCzk)
        assertEquals(0L, r.vzpEstimateCzk)
        assertEquals(0L, r.csszEstimateCzk)
    }
}
