package xyz.mp3martin.defakto.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import xyz.mp3martin.defakto.ui.theme.LocalAppColors

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import xyz.mp3martin.defakto.data.db.TaxYearStatus
import xyz.mp3martin.defakto.domain.CzFormat
import xyz.mp3martin.defakto.domain.HealthInsurer
import xyz.mp3martin.defakto.domain.TaxRules
import xyz.mp3martin.defakto.ui.AppViewModel
import xyz.mp3martin.defakto.ui.components.LabeledField
import xyz.mp3martin.defakto.ui.components.UnclippedCard
import androidx.compose.foundation.layout.size
import xyz.mp3martin.defakto.ui.components.liquid.LiquidButton
import xyz.mp3martin.defakto.ui.components.liquid.LiquidCheckbox
import androidx.compose.foundation.layout.width
import xyz.mp3martin.defakto.ui.components.liquid.LiquidChip
import xyz.mp3martin.defakto.ui.components.liquid.LiquidIconButton
import xyz.mp3martin.defakto.ui.components.liquid.LiquidToggle
import java.time.LocalDate

private const val DPFO_SUBMISSION_URL =
    "https://adisspr.mfcr.cz/dpr/adis/idpr_epo/epo2/form/form_uvod.faces?pisemnost=DPFDP7&ext=t"
private const val DPH_SUBMISSION_URL =
    "https://adisspr.mfcr.cz/dpr/adis/idpr_epo/epo2/form/form_uvod.faces?pisemnost=DPHDP3&ext=t"
private const val CSSZ_SUBMISSION_URL = "https://eportal.cssz.gov.cz/web/portal/tiskopisy"
private const val MOJE_DANE_FORMS_URL = "https://adisspr.mfcr.cz/pmd/epo/formulare"
private const val DATOVA_SCHRANKA_URL = "https://www.mojedatovaschranka.cz"
private const val PORTAL_OBCANA_URL = "https://obcan.portal.gov.cz"
private const val RZP_URL = "https://rzp.gov.cz"

private val FilingCheckboxColumnWidth = 64.dp
private val FilingCheckboxColumnSpacing = 8.dp

@Composable
fun TaxScreen(
    vm: AppViewModel,
    initialYear: Int? = null,
    contentPadding: androidx.compose.foundation.layout.PaddingValues = androidx.compose.foundation.layout.PaddingValues(0.dp),
) {
    val strings = xyz.mp3martin.defakto.domain.appStrings()
    val year by vm.selectedYear.collectAsState()
    val settings by vm.settings.collectAsState()
    val tax by vm.taxUiState.collectAsState()

    LaunchedEffect(initialYear) { initialYear?.let { vm.setSelectedYear(it) } }
    LaunchedEffect(year) { vm.ensureTaxStatusForYear(year) }

    val status = tax.status
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    fun copyFigure(label: String, value: String) {
        val clipboard = context.getSystemService(ClipboardManager::class.java)
        clipboard?.setPrimaryClip(ClipData.newPlainText(label, value))
        vm.showMessage(strings.taxFigCopied)
    }
    val toggleBackdropBackground = MaterialTheme.colorScheme.background
    val toggleBackdrop = com.kyant.backdrop.backdrops.rememberLayerBackdrop {
        drawRect(toggleBackdropBackground)
        drawContent()
    }
    val s = settings
    val insurer = HealthInsurer.fromCode(s?.healthInsurerCode)
    val effectiveMode = tax.effectiveMode
    val isOsvc = tax.isOsvc
    val flatPercent = tax.flatPercent
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 16.dp, end = 16.dp,
            top = 16.dp + contentPadding.calculateTopPadding(),
            bottom = 16.dp + contentPadding.calculateBottomPadding(),
        ),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item(key = "header") {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
            LiquidIconButton(
                onClick = { vm.setSelectedYear(year - 1) },
                backdrop = toggleBackdrop,
                modifier = Modifier.size(40.dp),
                tint = LocalAppColors.current.glassSurface,
            ) { Icon(Icons.Filled.ChevronLeft, contentDescription = strings.taxPrevYearDesc, tint = MaterialTheme.colorScheme.onSurface) }
            Text(strings.taxTitleFmt.format(year), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            LiquidIconButton(
                onClick = { vm.setSelectedYear(year + 1) },
                backdrop = toggleBackdrop,
                modifier = Modifier.size(40.dp),
                tint = LocalAppColors.current.glassSurface,
            ) { Icon(Icons.Filled.ChevronRight, contentDescription = strings.taxNextYearDesc, tint = MaterialTheme.colorScheme.onSurface) }
        }
        }
        item(key = "intro") {
        Text(
            strings.taxIntroFmt.format(year),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        }

        if (settings?.remindersEnabled != false) {
            item(key = "notif") {
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    xyz.mp3martin.defakto.ui.components.NotificationsRecoveryCard(vm, toggleBackdrop)
                }
            }
        }

        item(key = "numbers") {
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(strings.yearNumbersTitle, fontWeight = FontWeight.Bold)
                ResultRow(strings.rowPaidBezDph, tax.paidRevenueFormatted)
                ResultRow(strings.rowIssuedBezDph, tax.issuedFormatted)
                if (effectiveMode == xyz.mp3martin.defakto.domain.TaxMode.OVERVIEW) {
                    ResultRow(strings.statusUnpaid, tax.unpaidFormatted)
                }
                if (effectiveMode != xyz.mp3martin.defakto.domain.TaxMode.OVERVIEW) {
                    ResultRow(
                        when (effectiveMode) {
                            xyz.mp3martin.defakto.domain.TaxMode.FLAT_RATE -> strings.rowExpensesFlatFmt.format(flatPercent)
                            else -> strings.rowExpensesActual
                        },
                        tax.expensesFormatted,
                    )
                    ResultRow(strings.rowTaxBase, tax.taxBaseFormatted)
                    ResultRow(strings.healthEstLabel(insurer.shortName), tax.vzpEstimateFormatted)
                    ResultRow(strings.rowCsszEst, tax.csszEstimateFormatted)
                    ResultRow(strings.rowDpfoEst, tax.dpfoEstimateFormatted)
                }
                if (tax.flatRateCapped) {
                    Text(
                        strings.cappedNoteFmt.format(tax.flatCapFormatted),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        }

        }
        item(key = "filings") {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(strings.taxFilingsTitle, fontWeight = FontWeight.Bold)
                    val showDpfo = tax.dpfoRequiredEffective
                    val showCssz = tax.csszApplicable
                    val showVzp = tax.vzpApplicable
                    val showDph = tax.dphApplicable
                    val anyApplicable = showDpfo || showCssz || showVzp || showDph
                    if (!anyApplicable) {
                        Text(
                            strings.taxFilingsNone,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        val hasUnsubmitted = (showDpfo && !status.dpfoSubmitted) ||
                            (showCssz && !status.csszSubmitted) ||
                            (showVzp && !status.vzpSubmitted) ||
                            (showDph && !status.dphSubmitted)
                        TextButton(
                            onClick = {
                                vm.saveTaxStatus(
                                    status.copy(
                                        dpfoSubmitted = status.dpfoSubmitted || showDpfo,
                                        csszSubmitted = status.csszSubmitted || showCssz,
                                        vzpSubmitted = status.vzpSubmitted || showVzp,
                                        dphSubmitted = status.dphSubmitted || showDph,
                                    )
                                )
                            },
                            enabled = hasUnsubmitted,
                            contentPadding = PaddingValues(0.dp),
                        ) { Text(strings.taxMarkAllSubmitted, style = MaterialTheme.typography.bodySmall) }
                        FilingCheckboxHeaderRow()
                        if (showDpfo) {
                            FilingCategoryRow(
                                title = strings.taxFilingDpfo,
                                url = DPFO_SUBMISSION_URL,
                                submitted = status.dpfoSubmitted,
                                paid = status.dpfoPaid,
                                backdrop = toggleBackdrop,
                                onSubmitted = { vm.saveTaxStatus(status.copy(dpfoSubmitted = it)) },
                                onPaid = { vm.saveTaxStatus(status.copy(dpfoPaid = it)) },
                            )
                        }
                        if (showCssz) {
                            FilingCategoryRow(
                                title = strings.taxFilingCssz,
                                url = CSSZ_SUBMISSION_URL,
                                submitted = status.csszSubmitted,
                                paid = status.csszPaid,
                                backdrop = toggleBackdrop,
                                onSubmitted = { vm.saveTaxStatus(status.copy(csszSubmitted = it)) },
                                onPaid = { vm.saveTaxStatus(status.copy(csszPaid = it)) },
                            )
                        }
                        if (showVzp) {
                            FilingCategoryRow(
                                title = strings.healthFilingLabel(insurer.shortName),
                                url = insurer.portalUrl,
                                submitted = status.vzpSubmitted,
                                paid = status.vzpPaid,
                                backdrop = toggleBackdrop,
                                onSubmitted = { vm.saveTaxStatus(status.copy(vzpSubmitted = it)) },
                                onPaid = { vm.saveTaxStatus(status.copy(vzpPaid = it)) },
                            )
                        }
                        if (showDph) {
                            FilingCategoryRow(
                                title = strings.taxFilingDph,
                                url = DPH_SUBMISSION_URL,
                                submitted = status.dphSubmitted,
                                paid = status.dphPaid,
                                backdrop = toggleBackdrop,
                                onSubmitted = { vm.saveTaxStatus(status.copy(dphSubmitted = it)) },
                                onPaid = { vm.saveTaxStatus(status.copy(dphPaid = it)) },
                            )
                        }
                    }
                }
            }
        }
        item(key = "figures") {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(strings.taxFiguresTitle, fontWeight = FontWeight.Bold)
                    TaxFigureRow(strings.taxFigureIncome, tax.paidRevenueFormatted, strings.taxCopyDesc) {
                        copyFigure(strings.taxFigureIncome, tax.paidRevenueFormatted)
                    }
                    TaxFigureRow(strings.taxFigureExpenses, tax.expensesFormatted, strings.taxCopyDesc) {
                        copyFigure(strings.taxFigureExpenses, tax.expensesFormatted)
                    }
                    TaxFigureRow(strings.taxFigureTaxBase, tax.taxBaseFormatted, strings.taxCopyDesc) {
                        copyFigure(strings.taxFigureTaxBase, tax.taxBaseFormatted)
                    }
                    TaxFigureRow(strings.taxFigureAssessmentBase, tax.assessmentBaseFormatted, strings.taxCopyDesc) {
                        copyFigure(strings.taxFigureAssessmentBase, tax.assessmentBaseFormatted)
                    }
                    TaxFigureRow(strings.taxFigureDpfoCalculated, tax.dpfoCalculatedFormatted, strings.taxCopyDesc) {
                        copyFigure(strings.taxFigureDpfoCalculated, tax.dpfoCalculatedFormatted)
                    }
                    TaxFigureRow(strings.taxFigureDpfoAfterCredit, tax.dpfoEstimateFormatted, strings.taxCopyDesc) {
                        copyFigure(strings.taxFigureDpfoAfterCredit, tax.dpfoEstimateFormatted)
                    }
                    TaxFigureRow(strings.healthCalculatedLabel(insurer.shortName), tax.vzpCalculatedFormatted, strings.taxCopyDesc) {
                        copyFigure(strings.healthCalculatedLabel(insurer.shortName), tax.vzpCalculatedFormatted)
                    }
                    TaxFigureRow(strings.healthShortfallLabel(insurer.shortName), tax.vzpEstimateFormatted, strings.taxCopyDesc) {
                        copyFigure(strings.healthShortfallLabel(insurer.shortName), tax.vzpEstimateFormatted)
                    }
                    TaxFigureRow(strings.taxFigureCsszCalculated, tax.csszCalculatedFormatted, strings.taxCopyDesc) {
                        copyFigure(strings.taxFigureCsszCalculated, tax.csszCalculatedFormatted)
                    }
                    TaxFigureRow(strings.taxFigureCsszShortfall, tax.csszEstimateFormatted, strings.taxCopyDesc) {
                        copyFigure(strings.taxFigureCsszShortfall, tax.csszEstimateFormatted)
                    }
                }
            }
        }
        item(key = "portals") {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(strings.taxPortalsTitle, fontWeight = FontWeight.Bold)
                    PortalButton(strings.taxUsefulLinkMojeDaneForms) { uriHandler.openUri(MOJE_DANE_FORMS_URL) }
                    PortalButton(strings.taxUsefulLinkCsszForms) { uriHandler.openUri(CSSZ_SUBMISSION_URL) }
                    if (isOsvc) {
                        PortalButton(insurer.portalLinkLabel) { uriHandler.openUri(insurer.portalUrl) }
                    }
                    PortalButton(strings.taxUsefulLinkDatovaSchranka) { uriHandler.openUri(DATOVA_SCHRANKA_URL) }
                    PortalButton(strings.taxUsefulLinkPortalObcana) { uriHandler.openUri(PORTAL_OBCANA_URL) }
                    PortalButton(strings.taxUsefulLinkRzp) { uriHandler.openUri(RZP_URL) }
                }
            }
        }
        item(key = "limits") {
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(strings.limitsTitle, fontWeight = FontWeight.Bold)
                if (effectiveMode != xyz.mp3martin.defakto.domain.TaxMode.OVERVIEW) {
                    LimitBarUi(tax.dpfoFraction, tax.dpfoLimitFormatted, strings.limitDpfoLabel)
                }
                if (effectiveMode != xyz.mp3martin.defakto.domain.TaxMode.OVERVIEW) {
                    LimitBarUi(
                        tax.csszFraction, tax.csszLimitFormatted,
                        if (tax.isSecondaryActivity) strings.limitCsszSide else strings.limitCsszMain,
                    )
                }
                LimitBarUi(tax.vatFraction, tax.vatLimitFormatted, strings.limitVatLabel)
                LimitBarUi(tax.vatMandatoryFraction, tax.vatMandatoryLimitFormatted, strings.limitVatMandatoryLabel)
                Text(
                    strings.vatFirstThresholdNote.format(tax.vatFirstThresholdLimitFormatted) + " " + strings.vatMandatoryThresholdNote.format(tax.vatMandatoryThresholdLimitFormatted),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (tax.isFallbackRules) {
                    Text(
                        tax.fallbackLabel ?: strings.fallbackRulesLabelFmt.format(tax.rulesSourceYear),
                        style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold,
                        color = LocalAppColors.current.warning,
                    )
                }
                if (effectiveMode != xyz.mp3martin.defakto.domain.TaxMode.OVERVIEW) {
                    Text(
                        strings.limitsNoteDpfoFmt.format(tax.limitsDpfoThresholdFormatted) +
                            strings.limitsNoteCsszFmt.format(tax.limitsCsszLimitFormatted, status.activeMonths, tax.limitsCsszFullLimitFormatted, tax.limitsCsszDecrementFormatted),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        }

        item(key = "spacer") {
            // Extra clearance so the last card scrolls fully above the bottom bar / centre + button.
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun FilingCheckboxHeaderRow() {
    val strings = xyz.mp3martin.defakto.domain.appStrings()
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.End,
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(FilingCheckboxColumnSpacing)) {
            Box(
                modifier = Modifier.width(FilingCheckboxColumnWidth),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    strings.taxFilingSubmitted,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
            Box(
                modifier = Modifier.width(FilingCheckboxColumnWidth),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    strings.taxFilingPaid,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun FilingCategoryRow(
    title: String,
    url: String,
    submitted: Boolean,
    paid: Boolean,
    backdrop: com.kyant.backdrop.Backdrop,
    onSubmitted: (Boolean) -> Unit,
    onPaid: (Boolean) -> Unit,
) {
    val uriHandler = LocalUriHandler.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(
            modifier = Modifier
                .weight(1f, fill = false)
                .defaultMinSize(minHeight = 40.dp)
                .clip(RoundedCornerShape(6.dp))
                .clickable { uriHandler.openUri(url) }
                .padding(horizontal = 4.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                title,
                modifier = Modifier.weight(1f, fill = false),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.primary,
            )
            Icon(
                Icons.AutoMirrored.Filled.OpenInNew,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(14.dp),
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(FilingCheckboxColumnSpacing)) {
            Box(
                modifier = Modifier.width(FilingCheckboxColumnWidth),
                contentAlignment = Alignment.Center,
            ) {
                LiquidCheckbox(checked = submitted, onCheckedChange = onSubmitted, backdrop = backdrop)
            }
            Box(
                modifier = Modifier.width(FilingCheckboxColumnWidth),
                contentAlignment = Alignment.Center,
            ) {
                LiquidCheckbox(checked = paid, onCheckedChange = onPaid, backdrop = backdrop)
            }
        }
    }
}

@Composable
private fun TaxFigureRow(
    label: String,
    value: String,
    copyDesc: String,
    onCopy: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                label,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
        }
        IconButton(onClick = onCopy) {
            Icon(
                Icons.Filled.ContentCopy,
                contentDescription = copyDesc,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
private fun PortalButton(label: String, onClick: () -> Unit) {
    TextButton(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(label)
    }
}

