package xyz.mp3martin.defakto

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import xyz.mp3martin.defakto.domain.TaxCalculator
import xyz.mp3martin.defakto.domain.TaxInput
import xyz.mp3martin.defakto.domain.TaxRules

class TaxTest {

    private fun input(
        paidHalere: Long = 0,
        issuedHalere: Long = 0,
        secondary: Boolean = true,
        activeMonths: Int = 12,
        paidVzp: Long = 0,
        paidCssz: Long = 0,
        year: Int = 2026,
    ) = TaxInput(
        paidRevenueHalere = paidHalere,
        issuedHalere = issuedHalere,
        flatRatePercent = 60,
        isSecondaryActivity = secondary,
        activeMonths = activeMonths,
        paidVzpAdvancesCzk = paidVzp,
        paidCsszAdvancesCzk = paidCssz,
        rules = TaxRules.forYear(year),
    )

    @Test
    fun `flat rate 60 percent and tax base`() {
        val r = TaxCalculator.calculate(input(paidHalere = 100_000_00, issuedHalere = 100_000_00))
        assertEquals(100_000L, r.paidRevenueCzk)
        assertEquals(60_000L, r.expensesCzk)
        assertEquals(40_000L, r.taxBaseCzk)
        // DPFO: 40 000 * 15 % = 6 000 - 30 840 credit -> 0
        assertEquals(0L, r.dpfoEstimateCzk)
        // VZP: ceil(40 000 * 27 / 400) = 2 700
        assertEquals(2_700L, r.vzpEstimateCzk)
    }

    @Test
    fun `dpfo above basic credit`() {
        // base 400 000 -> 60 000 - 30 840 = 29 160
        val r = TaxCalculator.calculate(input(paidHalere = 1_000_000_00, issuedHalere = 1_000_000_00))
        assertEquals(400_000L, r.taxBaseCzk)
        assertEquals(29_160L, r.dpfoEstimateCzk)
        assertTrue(r.dpfoRequired)
    }

    @Test
    fun `dpfo rounds base down to hundreds`() {
        // paid 1 000 250 -> expenses 600 150 -> base 400 100 -> rounded 400 100 (already hundred)
        // paid 999 999 -> expenses 599 999 (int div) -> base 400 000
        val r = TaxCalculator.calculate(input(paidHalere = 999_999_00, issuedHalere = 999_999_00))
        assertEquals(400_000L, r.taxBaseCzk)
        assertEquals(29_160L, r.dpfoEstimateCzk)
    }

    @Test
    fun `cssz side activity below prorated limit is zero`() {
        // base 40 000 < 117 521 (2026, 12 months)
        val r = TaxCalculator.calculate(input(paidHalere = 100_000_00, issuedHalere = 100_000_00))
        assertEquals(117_521L, r.csszProfitLimitCzk)
        assertEquals(0L, r.csszEstimateCzk)
    }

    @Test
    fun `cssz side activity prorated for december start`() {
        // activeMonths = 1 -> ceil(117 521 / 12) = 9 794
        val r = TaxCalculator.calculate(input(paidHalere = 100_000_00, issuedHalere = 100_000_00, activeMonths = 1))
        assertEquals(9_794L, r.csszProfitLimitCzk)
        // base 40 000 >= 9 794 -> ceil(40 000 * 803 / 5000) = 6 425 (6424.0)
        assertEquals(6_424L, r.csszEstimateCzk)
    }

    @Test
    fun `cssz main activity always applies`() {
        val r = TaxCalculator.calculate(input(paidHalere = 100_000_00, issuedHalere = 100_000_00, secondary = false))
        assertEquals(6_424L, r.csszEstimateCzk)
    }

    @Test
    fun `paid advances reduce estimates but not below zero`() {
        val r = TaxCalculator.calculate(
            input(paidHalere = 1_000_000_00, issuedHalere = 1_000_000_00, paidVzp = 999_999, paidCssz = 999_999, secondary = false)
        )
        assertEquals(0L, r.vzpEstimateCzk)
        assertEquals(0L, r.csszEstimateCzk)
    }

    @Test
    fun `flat rate cap applies`() {
        // paid 3 000 000 -> raw expenses 1 800 000 capped at 1 200 000
        val r = TaxCalculator.calculate(input(paidHalere = 3_000_000_00, issuedHalere = 3_000_000_00))
        assertEquals(1_200_000L, r.expensesCzk)
        assertTrue(r.flatRateCapped)
        assertEquals(1_800_000L, r.taxBaseCzk)
    }

    @Test
    fun `dpfo threshold differs 2026 vs 2027`() {
        assertEquals(50_000L, TaxRules.forYear(2026).dpfoRevenueThresholdCzk)
        assertEquals(100_000L, TaxRules.forYear(2027).dpfoRevenueThresholdCzk)
        assertEquals(117_521L, TaxRules.forYear(2026).csszSideActivityProfitLimitCzk)
        assertEquals(123_991L, TaxRules.forYear(2027).csszSideActivityProfitLimitCzk)
        val r26 = TaxCalculator.calculate(input(paidHalere = 75_000_00, issuedHalere = 75_000_00, year = 2026))
        val r27 = TaxCalculator.calculate(input(paidHalere = 75_000_00, issuedHalere = 75_000_00, year = 2027))
        assertTrue(r26.dpfoRequired)
        assertFalse(r27.dpfoRequired)
    }

    @Test
    fun `zero revenue yields zero estimates`() {
        val r = TaxCalculator.calculate(input())
        assertEquals(0L, r.taxBaseCzk)
        assertEquals(0L, r.dpfoEstimateCzk)
        assertEquals(0L, r.vzpEstimateCzk)
        assertEquals(0L, r.csszEstimateCzk)
        assertFalse(r.dpfoRequired)
    }
}
