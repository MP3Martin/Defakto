package xyz.mp3martin.defakto

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import xyz.mp3martin.defakto.data.db.AppSettings
import xyz.mp3martin.defakto.data.db.Entry
import xyz.mp3martin.defakto.data.db.TaxRuleRow
import xyz.mp3martin.defakto.domain.TaxMode
import xyz.mp3martin.defakto.domain.TaxRules
import xyz.mp3martin.defakto.domain.VatThresholdStatus
import xyz.mp3martin.defakto.domain.assessVatTurnover
import xyz.mp3martin.defakto.ui.buildTaxUiStateForYear
import java.time.LocalDate

class VatThresholdTest {

    @Test
    fun `2026 and 2027 thresholds match verified rules`() {
        val r26 = TaxRules.forYear(2026)
        val r27 = TaxRules.forYear(2027)
        assertEquals(50_000L, r26.dpfoRevenueThresholdCzk)
        assertEquals(117_521L, r26.csszSideActivityProfitLimitCzk)
        assertEquals(100_000L, r27.dpfoRevenueThresholdCzk)
        assertEquals(123_991L, r27.csszSideActivityProfitLimitCzk)
        assertEquals(2_000_000L, r26.vatTurnoverLimitCzk)
        assertEquals(2_536_500L, r26.vatTurnoverMandatoryLimitCzk)
        assertEquals(2_000_000L, r27.vatTurnoverLimitCzk)
        assertEquals(2_536_500L, r27.vatTurnoverMandatoryLimitCzk)
    }

    @Test
    fun `ui state interpolates thresholds from selected year rule row`() {
        val r26 = TaxRuleRow(
            year = 2026,
            dpfoRevenueThresholdCzk = 50_000L,
            csszSideActivityProfitLimitCzk = 117_521L,
            vatTurnoverLimitCzk = 2_000_000L,
            basicTaxpayerCreditCzk = 30_840L,
            flatRate60CapCzk = 1_200_000L,
            vatTurnoverMandatoryLimitCzk = 2_536_500L,
        )
        val r27 = r26.copy(
            year = 2027,
            dpfoRevenueThresholdCzk = 100_000L,
            csszSideActivityProfitLimitCzk = 123_991L,
        )
        val state26 = buildTaxUiStateForYear(2026, emptyList(), AppSettings(appLanguage = "cs"), emptyList(), listOf(r26, r27))
        assertFalse(state26.isFallbackRules)
        assertEquals("50\u00a0000 Kč", state26.limitsDpfoThresholdFormatted)
        assertEquals("117\u00a0521 Kč", state26.limitsCsszFullLimitFormatted)
        assertEquals("9\u00a0794 Kč", state26.limitsCsszDecrementFormatted)
        assertEquals("2\u00a0000\u00a0000 Kč", state26.vatFirstThresholdLimitFormatted)
        assertEquals("2\u00a0536\u00a0500 Kč", state26.vatMandatoryThresholdLimitFormatted)

        val state27 = buildTaxUiStateForYear(2027, emptyList(), AppSettings(appLanguage = "cs"), emptyList(), listOf(r26, r27))
        assertFalse(state27.isFallbackRules)
        assertEquals("100\u00a0000 Kč", state27.limitsDpfoThresholdFormatted)
        assertEquals("123\u00a0991 Kč", state27.limitsCsszFullLimitFormatted)
        assertEquals("10\u00a0333 Kč", state27.limitsCsszDecrementFormatted)
    }

    @Test
    fun `turnover crosses first and mandatory thresholds separately`() {
        val rules = TaxRules.forYear(2026)

        val below = assessVatTurnover(1_999_999L, rules)
        assertEquals(VatThresholdStatus.BELOW_FIRST, below.status)
        assertFalse(below.firstThresholdCrossed)
        assertFalse(below.mandatoryThresholdCrossed)

        val first = assessVatTurnover(2_000_000L, rules)
        assertEquals(VatThresholdStatus.BETWEEN_FIRST_AND_MANDATORY, first.status)
        assertTrue(first.firstThresholdCrossed)
        assertFalse(first.mandatoryThresholdCrossed)

        val between = assessVatTurnover(2_536_499L, rules)
        assertEquals(VatThresholdStatus.BETWEEN_FIRST_AND_MANDATORY, between.status)
        assertTrue(between.firstThresholdCrossed)
        assertFalse(between.mandatoryThresholdCrossed)

        val mandatory = assessVatTurnover(2_536_500L, rules)
        assertEquals(VatThresholdStatus.AT_OR_ABOVE_MANDATORY, mandatory.status)
        assertTrue(mandatory.firstThresholdCrossed)
        assertTrue(mandatory.mandatoryThresholdCrossed)
    }

    @Test
    fun `tax ui state tracks both VAT fractions`() {
        val amount = 2_536_500_00L
        val entry = Entry(
            id = "e1",
            kind = "INVOICE",
            issueDate = LocalDate.of(2026, 12, 1),
            paidDate = LocalDate.of(2026, 12, 1),
            isPaid = true,
            totalHalere = amount,
            baseAmountHalere = amount,
        )
        val settings = AppSettings(isOsvc = false, taxMode = TaxMode.OVERVIEW.name, isVatPayer = true)
        val state = buildTaxUiStateForYear(2026, listOf(entry), settings, emptyList(), emptyList())
        assertEquals(1f, state.vatFraction)
        assertEquals(1f, state.vatMandatoryFraction)
        assertTrue(state.vatLimitFormatted.contains("2\u00a0000\u00a0000"))
        assertTrue(state.vatMandatoryLimitFormatted.contains("2\u00a0536\u00a0500"))
    }

    @Test
    fun `unseeded future year falls back to 2027 values with label`() {
        val rows = listOf(
            TaxRuleRow(
                year = 2026,
                dpfoRevenueThresholdCzk = 50_000L,
                csszSideActivityProfitLimitCzk = 117_521L,
                vatTurnoverLimitCzk = 2_000_000L,
                basicTaxpayerCreditCzk = 30_840L,
                flatRate60CapCzk = 1_200_000L,
                vatTurnoverMandatoryLimitCzk = 2_536_500L,
            ),
            TaxRuleRow(
                year = 2027,
                dpfoRevenueThresholdCzk = 100_000L,
                csszSideActivityProfitLimitCzk = 123_991L,
                vatTurnoverLimitCzk = 2_000_000L,
                basicTaxpayerCreditCzk = 30_840L,
                flatRate60CapCzk = 1_200_000L,
                vatTurnoverMandatoryLimitCzk = 2_536_500L,
            ),
        )
        val state = buildTaxUiStateForYear(2030, emptyList(), AppSettings(appLanguage = "cs"), emptyList(), rows)
        assertTrue(state.isFallbackRules)
        assertEquals(2027, state.rulesSourceYear)
        assertTrue(state.limitsDpfoThresholdFormatted.contains("100\u00a0000"))
        assertTrue(state.vatFirstThresholdLimitFormatted.contains("2\u00a0000\u00a0000"))
        assertTrue(state.vatMandatoryThresholdLimitFormatted.contains("2\u00a0536\u00a0500"))
        assertEquals("orientační hodnoty z roku 2027 — ověřte platné limity", state.fallbackLabel)
    }
}
