package xyz.mp3martin.defakto

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import xyz.mp3martin.defakto.data.db.AppSettings
import xyz.mp3martin.defakto.data.db.Entry
import xyz.mp3martin.defakto.domain.TaxCalculator
import xyz.mp3martin.defakto.domain.TaxInput
import xyz.mp3martin.defakto.domain.TaxMode
import xyz.mp3martin.defakto.domain.TaxRules
import xyz.mp3martin.defakto.ui.buildTaxUiStateForYear
import xyz.mp3martin.defakto.work.applicableFilingCategories
import java.time.LocalDate

class CsszFilingApplicabilityTest {

    @Test
    fun `active secondary OSVC below profit limit still files CSSZ with zero payment`() {
        val year = 2026
        val entry = Entry(
            id = "e1",
            kind = "INVOICE",
            issueDate = LocalDate.of(year, 6, 1),
            paidDate = LocalDate.of(year, 6, 1),
            isPaid = true,
            totalHalere = 10_000_000L,
            baseAmountHalere = 10_000_000L,
        )
        val settings = AppSettings(
            isOsvc = true,
            isSecondaryActivity = true,
            taxMode = TaxMode.FLAT_RATE.name,
            flatRatePercent = 60,
        )
        val result = TaxCalculator.calculate(
            TaxInput(
                paidRevenueHalere = 10_000_000L,
                issuedHalere = 10_000_000L,
                flatRatePercent = 60,
                mode = TaxMode.FLAT_RATE,
                isSecondaryActivity = true,
                rules = TaxRules.forYear(year),
            )
        )
        assertEquals(40_000L, result.taxBaseCzk)
        assertTrue(result.taxBaseCzk < result.csszProfitLimitCzk)
        assertEquals(0L, result.csszEstimateCzk)

        val state = buildTaxUiStateForYear(year, listOf(entry), settings, emptyList(), emptyList())
        assertTrue(state.csszApplicable)
        assertEquals(0L, state.csszFiling.estimateCzk)

        val applicable = applicableFilingCategories(
            isOsvc = true,
            isSecondaryActivity = true,
            isVatPayer = false,
            dpfoRequired = false,
        )
        assertEquals(listOf("ČSSZ", "VZP"), applicable)
    }
}
