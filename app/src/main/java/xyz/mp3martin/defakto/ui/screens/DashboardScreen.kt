package xyz.mp3martin.defakto.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import xyz.mp3martin.defakto.data.db.TaxYearStatus
import xyz.mp3martin.defakto.domain.CzFormat
import xyz.mp3martin.defakto.domain.HealthInsurer
import xyz.mp3martin.defakto.domain.TaxRules
import xyz.mp3martin.defakto.ui.AppViewModel
import xyz.mp3martin.defakto.ui.resolveTaxRules
import xyz.mp3martin.defakto.ui.theme.Accent
import xyz.mp3martin.defakto.ui.theme.Emerald
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import xyz.mp3martin.defakto.ui.components.UnclippedCard
import xyz.mp3martin.defakto.ui.components.liquid.LiquidButton
import xyz.mp3martin.defakto.ui.theme.LocalAppColors
import java.time.LocalDate

@Composable
fun DashboardScreen(
    vm: AppViewModel,
    onOpenTax: () -> Unit,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    onCreateInvoice: () -> Unit = {},
) {
    val strings = xyz.mp3martin.defakto.domain.appStrings()
    val entries by vm.entries.collectAsState()
    val settings by vm.settings.collectAsState()
    val statuses by vm.taxStatuses.collectAsState()
    val rulesList by vm.taxRulesList.collectAsState()
    val recoveryVisible = xyz.mp3martin.defakto.ui.components.notificationsRecoveryVisible(vm)
    val dashBackdropBackground = MaterialTheme.colorScheme.background
    val dashBackdrop = rememberLayerBackdrop {
        drawRect(dashBackdropBackground)
        drawContent()
    }
    val today = remember { LocalDate.now() }
    val year = today.year

    val invoices = entries.filter { it.isInvoice }
    val issuedYear = invoices.filter { it.issueDate.year == year }
    val issued = issuedYear.sumOf { it.totalHalere }
    val paid = issuedYear.filter { it.isPaid }.sumOf { it.totalHalere }
    val unpaid = issued - paid
    val overdueEntries = invoices.filter { !it.isPaid && it.dueDate != null && it.dueDate.isBefore(today) }
    val overdue = overdueEntries.sumOf { it.totalHalere }
    val tax = remember(entries, settings, statuses, rulesList, year) { vm.taxForYear(year) }
    val resolvedRules = remember(year, rulesList) { resolveTaxRules(year, rulesList) }
    val vatLimit = resolvedRules.rules.vatTurnoverLimitCzk
    val vatMandatoryLimit = resolvedRules.rules.vatTurnoverMandatoryLimitCzk
    val vatFallbackLabel = if (resolvedRules.isFallback) strings.fallbackRulesLabelFmt.format(resolvedRules.sourceYear) else null

    val monthly = remember(entries, year) {
        LongArray(12) { m ->
            invoices.filter { it.issueDate.year == year && it.issueDate.monthValue == m + 1 }.sumOf { it.totalHalere }
        }
    }

    val filingBanner = remember(entries, statuses, rulesList, settings) {
        computeFilingBanner(entries.map { it.copy() }, statuses, rulesList, settings)
    }

    Column(
        modifier = Modifier.fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(
                start = 16.dp, end = 16.dp,
                top = 16.dp + contentPadding.calculateTopPadding(),
                bottom = 24.dp + contentPadding.calculateBottomPadding(),
            ),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        if (filingBanner != null) {
            Card(
                modifier = Modifier.fillMaxWidth().clickable { onOpenTax() },
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(Icons.Filled.NotificationsActive, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Column {
                        Text(strings.bannerTitle, fontWeight = FontWeight.Bold)
                        Text(filingBanner, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }

        Text(strings.overviewTitleFmt.format(year), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)

        xyz.mp3martin.defakto.ui.components.NotificationsRecoveryCard(vm, dashBackdrop)

        if (entries.isEmpty()) {
            UnclippedCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(Icons.AutoMirrored.Filled.ReceiptLong, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(40.dp))
                    Text(strings.dashEmptyTitle, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                    Text(
                        strings.dashEmptyText,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    LiquidButton(
                        onClick = onCreateInvoice,
                        backdrop = dashBackdrop,
                        // Demote when the notification recovery card above is
                        // showing its own primary CTA, so only one orange pill shows.
                        tint = if (recoveryVisible) Color.Unspecified else MaterialTheme.colorScheme.primary,
                        ) { Text(strings.dashEmptyCta, color = if (recoveryVisible) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onPrimary) }
                }
            }
        } else {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            KpiCard(Modifier.weight(1f), strings.kpiIssued, CzFormat.czkWhole(issued), MaterialTheme.colorScheme.primary)
            KpiCard(Modifier.weight(1f), strings.kpiPaid, CzFormat.czkWhole(paid), LocalAppColors.current.success)
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            KpiCard(Modifier.weight(1f), strings.kpiUnpaid, CzFormat.czkWhole(unpaid), LocalAppColors.current.warning)
            KpiCard(
                Modifier.weight(1f), strings.kpiOverdue,
                CzFormat.czkWhole(overdue), if (overdue > 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                alert = overdue > 0,
            )
        }

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(strings.monthlyTitle, fontWeight = FontWeight.Bold)
                MonthlyChart(monthly)
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    (if (strings.lang == "en") listOf("J", "F", "M", "A", "M", "J", "J", "A", "S", "O", "N", "D")
                    else listOf("L", "Ú", "B", "D", "K", "Č", "Čv", "S", "Z", "Ř", "L", "P")).forEach {
                        Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                if (issued == 0L) {
                    Text(strings.noInvoicesYear, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(strings.vatLimitTitle, fontWeight = FontWeight.Bold)
                // VAT turnover is bez DPH by DUZP (see TaxAggregation), not by payment.
                LimitBar(tax.issuedCzk, vatLimit, strings.vatLimitLabel.format(CzFormat.czkLong(vatLimit)))
                LimitBar(tax.issuedCzk, vatMandatoryLimit, strings.vatMandatoryLimitLabel.format(CzFormat.czkLong(vatMandatoryLimit)))
                Text(
                    strings.vatFirstThresholdNote.format(CzFormat.czkLong(vatLimit)) + " " + strings.vatMandatoryThresholdNote.format(CzFormat.czkLong(vatMandatoryLimit)),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (vatFallbackLabel != null) {
                    Text(
                        vatFallbackLabel,
                        style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold,
                        color = LocalAppColors.current.warning,
                    )
                }
                Spacer(Modifier.height(4.dp))
                Text(strings.yearResultsTitle, fontWeight = FontWeight.Bold)
                val mode = vm.effectiveTaxMode(settings ?: xyz.mp3martin.defakto.data.db.AppSettings())
                ResultRow(strings.rowPaidRevenue, CzFormat.czkLong(tax.paidRevenueCzk))
                ResultRow(
                    if (mode == xyz.mp3martin.defakto.domain.TaxMode.FLAT_RATE)
                        strings.rowExpensesFlatFmt.format(settings?.flatRatePercent ?: 60) else strings.rowExpensesActual,
                    CzFormat.czkLong(tax.expensesCzk),
                )
                ResultRow(strings.rowTaxBase, CzFormat.czkLong(tax.taxBaseCzk))
                if (mode != xyz.mp3martin.defakto.domain.TaxMode.OVERVIEW) {
                    val insurerShortName = HealthInsurer.fromCode(settings?.healthInsurerCode).shortName
                    ResultRow(strings.healthRowEstLabel(insurerShortName), CzFormat.czkLong(tax.vzpEstimateCzk))
                    ResultRow(strings.rowCssz, CzFormat.czkLong(tax.csszEstimateCzk))
                }
                ResultRow(strings.rowDpfo, CzFormat.czkLong(tax.dpfoEstimateCzk))
            }
        }
        }
        // Extra clearance so the last card scrolls fully above the bottom bar / centre + button.
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun KpiCard(modifier: Modifier, label: String, value: String, accent: Color, alert: Boolean = false) {
    Card(modifier = modifier) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (alert) Icon(Icons.Filled.WarningAmber, contentDescription = null, tint = accent, modifier = Modifier.size(16.dp))
                Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = accent)
        }
    }
}

@Composable
private fun MonthlyChart(monthly: LongArray) {
    val max = (monthly.maxOrNull() ?: 0L).coerceAtLeast(1L).toFloat()
    val accent = MaterialTheme.colorScheme.primary
    val track = MaterialTheme.colorScheme.surfaceVariant
    Canvas(modifier = Modifier.fillMaxWidth().height(110.dp)) {
        val barW = size.width / 12f
        val gap = barW * 0.28f
        monthly.forEachIndexed { i, v ->
            val h = if (v <= 0) 3f else (v.toFloat() / max) * (size.height - 8f)
            // Zero months get only a stub track, not a full-height bar.
            val trackH = if (v <= 0) 3f else size.height
            drawRoundRect(
                color = track,
                topLeft = Offset(i * barW + gap / 2, size.height - trackH),
                size = Size(barW - gap, trackH),
                cornerRadius = CornerRadius(6f, 6f),
            )
            drawRoundRect(
                color = accent,
                topLeft = Offset(i * barW + gap / 2, size.height - h),
                size = Size(barW - gap, h),
                cornerRadius = CornerRadius(6f, 6f),
            )
        }
    }
}

@Composable
fun LimitBar(currentCzk: Long, limitCzk: Long, label: String) {
    val fraction = if (limitCzk <= 0) 0f else (currentCzk.toFloat() / limitCzk.toFloat()).coerceIn(0f, 1f)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        // Label on its own line so long labels can never collide with the value.
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            LinearProgressIndicator(
                progress = { fraction },
                modifier = Modifier.weight(1f).height(8.dp),
                color = if (fraction > 0.9f) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.18f),
                strokeCap = StrokeCap.Round,
                gapSize = 0.dp,
                drawStopIndicator = {},
            )
            Text(
                "${CzFormat.czkLong(currentCzk, withSuffix = false)} / ${CzFormat.czkLong(limitCzk, withSuffix = false)} Kč",
                style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold,
            )
        }
    }
}

/** Limit bar fed with precomputed fraction and value text (no math in composition). */
@Composable
fun LimitBarUi(fraction: Float, valueText: String, label: String) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            LinearProgressIndicator(
                progress = { fraction },
                modifier = Modifier.weight(1f).height(8.dp),
                color = if (fraction > 0.9f) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.18f),
                strokeCap = StrokeCap.Round,
                gapSize = 0.dp,
                drawStopIndicator = {},
            )
            Text(
                valueText,
                style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold,
            )
        }
    }
}

@Composable
fun ResultRow(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, fontWeight = FontWeight.SemiBold)
    }
}

fun computeFilingBanner(
    entries: List<xyz.mp3martin.defakto.data.db.Entry>,
    statuses: List<TaxYearStatus>,
    ruleRows: List<xyz.mp3martin.defakto.data.db.TaxRuleRow>,
    settings: xyz.mp3martin.defakto.data.db.AppSettings?,
): String? {
    val s = settings ?: return null
    if (!s.remindersEnabled) return null
    val mode = if (!s.isOsvc) xyz.mp3martin.defakto.domain.TaxMode.OVERVIEW
    else runCatching { xyz.mp3martin.defakto.domain.TaxMode.valueOf(s.taxMode) }
        .getOrDefault(xyz.mp3martin.defakto.domain.TaxMode.FLAT_RATE)
    if (mode == xyz.mp3martin.defakto.domain.TaxMode.OVERVIEW) return null
    val today = LocalDate.now()
    val relevant = statuses.filter { it.year < today.year }
        .sortedByDescending { it.year }
    for (st in relevant) {
        val due = LocalDate.of(
            st.year + 1,
            s.reminderStartMonth.coerceIn(1, 12), s.reminderStartDay.coerceIn(1, 28),
        )
        if (today.isBefore(due)) continue
        val rulesRow = ruleRows.firstOrNull { it.year == st.year }
        val rules = rulesRow?.let {
            TaxRules(st.year, it.dpfoRevenueThresholdCzk, it.csszSideActivityProfitLimitCzk, it.vatTurnoverLimitCzk, it.basicTaxpayerCreditCzk, it.flatRate60CapCzk, it.vatTurnoverMandatoryLimitCzk)
        } ?: TaxRules.forYear(st.year)
        val agg = xyz.mp3martin.defakto.domain.TaxAggregation.aggregate(
            entries.filter { it.isInvoice }.map { e ->
                xyz.mp3martin.defakto.domain.TaxInvoiceInput(
                    isDeclared = true,
                    issueDate = e.issueDate,
                    duzpDate = e.duzpDate,
                    paidDate = e.paidDate,
                    isPaid = e.isPaid,
                    baseAmountHalere = if (e.baseAmountHalere != 0L) e.baseAmountHalere else e.totalHalere,
                )
            },
            st.year,
        )
        val tax = xyz.mp3martin.defakto.domain.TaxCalculator.calculate(
            xyz.mp3martin.defakto.domain.TaxInput(
                paidRevenueHalere = agg.paidRevenueHalere,
                issuedHalere = agg.issuedHalere,
                flatRatePercent = s.flatRatePercent,
                mode = mode,
                actualExpensesCzk = st.actualExpensesCzk,
                isSecondaryActivity = s.isSecondaryActivity,
                activeMonths = st.activeMonths,
                paidVzpAdvancesCzk = st.paidVzpAdvancesCzk,
                paidCsszAdvancesCzk = st.paidCsszAdvancesCzk,
                rules = rules,
            )
        )
        val dpfoReq = st.dpfoRequiredOverride ?: tax.dpfoRequired
        val applicable = xyz.mp3martin.defakto.work.applicableFilingCategories(
            isOsvc = s.isOsvc,
            isSecondaryActivity = s.isSecondaryActivity,
            isVatPayer = s.isVatPayer,
            dpfoRequired = dpfoReq,
        )
        val pendingCodes = xyz.mp3martin.defakto.work.pendingFilingCategories(st, applicable)
        if (pendingCodes.isEmpty()) continue
        val strs = xyz.mp3martin.defakto.domain.AppStrings.forLanguage(s.appLanguage)
        val healthInsurerShortName = HealthInsurer.fromCode(s.healthInsurerCode).shortName
        val pending = mutableListOf<String>()
        if ("DPFO" in pendingCodes) {
            xyz.mp3martin.defakto.work.FilingReminders.filingDetail("DPFO", tax.dpfoEstimateCzk, submitted = false, paid = st.dpfoPaid, s.appLanguage)?.let { pending.add(it) }
        }
        if ("ČSSZ" in pendingCodes) {
            xyz.mp3martin.defakto.work.FilingReminders.filingDetail("ČSSZ", tax.csszEstimateCzk, submitted = false, paid = st.csszPaid, s.appLanguage)?.let { pending.add(it) }
        }
        if ("VZP" in pendingCodes) {
            xyz.mp3martin.defakto.work.FilingReminders.filingDetail(healthInsurerShortName, tax.vzpEstimateCzk, submitted = false, paid = st.vzpPaid, s.appLanguage)?.let { pending.add(it) }
        }
        if ("DPH" in pendingCodes) pending.add(strs.filingDphNotSubmitted)
        if (pending.isNotEmpty()) {
            return strs.bannerFilingFmt.format(st.year, pending.joinToString(", "))
        }
    }
    return null
}
