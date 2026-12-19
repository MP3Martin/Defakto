package xyz.mp3martin.defakto.ui.screens

import xyz.mp3martin.defakto.ui.theme.LocalAppColors

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Business
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.FormatListNumbered
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.Savings
import androidx.compose.material3.Card
import androidx.compose.material3.AlertDialog
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import xyz.mp3martin.defakto.BuildConfig
import xyz.mp3martin.defakto.data.db.AppSettings
import xyz.mp3martin.defakto.data.db.Client
import xyz.mp3martin.defakto.data.db.PaymentMethod
import xyz.mp3martin.defakto.data.db.TaxRuleRow
import xyz.mp3martin.defakto.domain.CzechIban
import xyz.mp3martin.defakto.domain.HealthInsurer
import xyz.mp3martin.defakto.domain.Numbering
import xyz.mp3martin.defakto.ui.AppViewModel
import xyz.mp3martin.defakto.ui.components.HealthInsurerSelector
import xyz.mp3martin.defakto.ui.components.LabeledField
import xyz.mp3martin.defakto.ui.components.PRIVACY_POLICY_URL
import xyz.mp3martin.defakto.ui.components.RegisterNotePresetChips
import xyz.mp3martin.defakto.ui.components.UnclippedCard
import xyz.mp3martin.defakto.ui.components.liquid.LiquidButton
import xyz.mp3martin.defakto.ui.components.liquid.LiquidChip
import xyz.mp3martin.defakto.ui.components.liquid.LiquidIconButton
import androidx.compose.foundation.layout.size
import xyz.mp3martin.defakto.ui.components.liquid.LiquidToggle
import xyz.mp3martin.defakto.ui.components.liquid.LiquidInfoDialog

private enum class MorePage {
    MENU, CONTACTS, COMPANY, NUMBERING, DRIVE, TAXPARAMS, OTHER
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MoreScreen(
    vm: AppViewModel,
    themeMode: xyz.mp3martin.defakto.ui.theme.ThemeMode,
    onThemeModeChange: (xyz.mp3martin.defakto.ui.theme.ThemeMode) -> Unit,
    onLaunchWizard: () -> Unit = {},
    openDriveSignal: Int = 0,
    settingsReselectSignal: Int = 0,
    onSubpageChanged: (title: String?, onBack: (() -> Unit)?) -> Unit = { _, _ -> },
    scaffoldBackdrop: com.kyant.backdrop.Backdrop? = null,
    contentPadding: androidx.compose.foundation.layout.PaddingValues = androidx.compose.foundation.layout.PaddingValues(0.dp),
) {
    val strings = xyz.mp3martin.defakto.domain.appStrings()
    val uriHandler = LocalUriHandler.current
    var page by rememberSaveable { mutableStateOf(MorePage.MENU) }
    var legalDialog by rememberSaveable { mutableStateOf<String?>(null) }
    // Contact editor state lives here so the system back gesture and the
    // top-left back button can cancel editing (like "Zrušit") before they
    // leave the Contacts subpage.
    var editingContact by remember { mutableStateOf<Client?>(null) }
    var isNewContact by remember { mutableStateOf(false) }
    val settings by vm.settings.collectAsState()
    // The menu keeps its own scroll state so returning from a submenu (back
    // button, system back, or tab reselect) restores the last menu position;
    // submenus start at the top.
    val menuScrollState = remember { ScrollState(0) }
    val subScrollState = remember(page) { ScrollState(0) }
    val scrollState = if (page == MorePage.MENU) menuScrollState else subScrollState
    val cancelContactEdit: () -> Unit = {
        editingContact = null
        isNewContact = false
        vm.clearAresResult()
    }
    val navigateBack: () -> Unit = {
        if (page == MorePage.CONTACTS && (editingContact != null || isNewContact)) {
            cancelContactEdit()
        } else {
            page = MorePage.MENU
        }
    }
    BackHandler(enabled = page != MorePage.MENU) { navigateBack() }
    LaunchedEffect(openDriveSignal) { if (openDriveSignal > 0) page = MorePage.DRIVE }
    // Tapping the Settings tab while already in Settings closes any submenu
    // and scrolls the menu back to the top.
    LaunchedEffect(settingsReselectSignal) {
        if (settingsReselectSignal > 0) {
            page = MorePage.MENU
            menuScrollState.animateScrollTo(0)
        }
    }
    LaunchedEffect(page) {
        if (page != MorePage.CONTACTS) {
            editingContact = null
            isNewContact = false
        }
        if (page == MorePage.MENU) {
            onSubpageChanged(null, null)
        } else {
            onSubpageChanged(
                when (page) {
                    MorePage.CONTACTS -> strings.pageContacts
                    MorePage.COMPANY -> strings.pageCompany
                    MorePage.NUMBERING -> strings.pageNumbering
                    MorePage.DRIVE -> strings.pageDrive
                    MorePage.TAXPARAMS -> strings.pageTaxParams
                    MorePage.OTHER -> strings.pageOther
                    MorePage.MENU -> strings.moreTitle
                },
                navigateBack
            )
        }
    }
    val toggleBackdropBackground = MaterialTheme.colorScheme.background
    val toggleBackdrop = com.kyant.backdrop.backdrops.rememberLayerBackdrop {
        drawRect(toggleBackdropBackground)
        drawContent()
    }
    val dialogBackdrop = scaffoldBackdrop ?: toggleBackdrop
    val scope = rememberCoroutineScope()

    // No Scaffold/app-bar slot here: the subpage back header is rendered by
    // MainActivity above TopBarScrim (zIndex 10), and this content scrolls
    // full-bleed behind it, fading under the scrim like the main tabs. The
    // contentPadding top inset keeps the first field below the header at rest.
    Box(modifier = Modifier.fillMaxSize()) {
    Column(
        modifier = Modifier.fillMaxSize()
            .verticalScroll(scrollState)
            .padding(
                start = 16.dp, end = 16.dp,
                top = 16.dp + contentPadding.calculateTopPadding(),
                bottom = contentPadding.calculateBottomPadding(),
            ),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        if (page == MorePage.MENU) {
            Text(strings.moreTitle, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        }
        when (page) {
            MorePage.MENU -> {
                val companyFilled = !settings?.name.isNullOrBlank() && (
                    !settings?.ico.isNullOrBlank() ||
                        !settings?.street.isNullOrBlank() ||
                        !settings?.bankAccount.isNullOrBlank() ||
                        !settings?.iban.isNullOrBlank()
                    )
                val companySummary = listOfNotNull(
                    settings?.ico?.takeIf { it.isNotBlank() }?.let { "IČO $it" },
                    listOfNotNull(
                        settings?.street?.takeIf { it.isNotBlank() },
                        listOfNotNull(
                            settings?.zip?.takeIf { it.isNotBlank() },
                            settings?.city?.takeIf { it.isNotBlank() },
                        ).joinToString(" ").takeIf { it.isNotBlank() },
                    ).joinToString(", ").takeIf { it.isNotBlank() },
                    (settings?.bankAccount?.takeIf { it.isNotBlank() }
                        ?: settings?.iban?.takeIf { it.isNotBlank() }),
                    settings?.driveRootFolderName?.let { "${strings.diskWord}: $it" },
                ).joinToString(" · ")
                Card(
                    modifier = Modifier.fillMaxWidth().clickable {
                        page = MorePage.COMPANY
                    },
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(settings?.name?.ifBlank { "-" } ?: "-", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                        Text(
                            companySummary.ifBlank { strings.setCompanyHint },
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (!companyFilled) {
                            Text(
                                strings.companyCardHint,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                }
                    MenuRow(Icons.Filled.People, strings.pageContacts, strings.menuContactsSub) { page = MorePage.CONTACTS }
                    MenuRow(Icons.Filled.Business, strings.pageCompany, strings.menuCompanySub) { page = MorePage.COMPANY }
                    MenuRow(Icons.Filled.FormatListNumbered, strings.pageNumbering, strings.menuNumberingSub) { page = MorePage.NUMBERING }
                    MenuRow(Icons.Filled.CloudUpload, strings.pageDrive, strings.menuDriveSub) { page = MorePage.DRIVE }
                    if (settings?.isOsvc == true) {
                        MenuRow(Icons.Filled.Savings, strings.pageTaxParams, strings.menuTaxParamsSub) { page = MorePage.TAXPARAMS }
                    }
                    MenuRow(Icons.Filled.MoreHoriz, strings.pageOther, strings.menuOtherSub) { page = MorePage.OTHER }
                    Text(strings.languageTitle, fontWeight = FontWeight.SemiBold)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        LiquidChip(
                            selected = (settings?.appLanguage ?: "cs") != "en",
                            onClick = { settings?.let { vm.saveSettings(it.copy(appLanguage = "cs")) } },
                            label = "🇨🇿 Čeština",
                            backdrop = toggleBackdrop,
                        )
                        LiquidChip(
                            selected = settings?.appLanguage == "en",
                            onClick = { settings?.let { vm.saveSettings(it.copy(appLanguage = "en")) } },
                            label = "🇬🇧 English",
                            backdrop = toggleBackdrop,
                        )
                    }
                    Text(strings.themeSubtitle, fontWeight = FontWeight.SemiBold)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        LiquidChip(
                            selected = themeMode == xyz.mp3martin.defakto.ui.theme.ThemeMode.SYSTEM,
                            onClick = { onThemeModeChange(xyz.mp3martin.defakto.ui.theme.ThemeMode.SYSTEM) },
                            label = strings.themeSystem,
                            backdrop = toggleBackdrop,
                        )
                        LiquidChip(
                            selected = themeMode == xyz.mp3martin.defakto.ui.theme.ThemeMode.DARK,
                            onClick = { onThemeModeChange(xyz.mp3martin.defakto.ui.theme.ThemeMode.DARK) },
                            label = strings.themeDark,
                            backdrop = toggleBackdrop,
                        )
                        LiquidChip(
                            selected = themeMode == xyz.mp3martin.defakto.ui.theme.ThemeMode.LIGHT,
                            onClick = { onThemeModeChange(xyz.mp3martin.defakto.ui.theme.ThemeMode.LIGHT) },
                            label = strings.themeLight,
                            backdrop = toggleBackdrop,
                        )
                    }
                    Spacer(Modifier.height(24.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        LegalLink(strings.drivePrivacyPolicyLink) { uriHandler.openUri(PRIVACY_POLICY_URL) }
                        Text("·", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        LegalLink(strings.legalLink) { legalDialog = "legal" }
                        Text("·", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        LegalLink(strings.licensesLink) { legalDialog = "licenses" }
                    }
                }
                MorePage.CONTACTS -> ContactsPage(
                    vm,
                    backdrop = toggleBackdrop,
                    editing = editingContact,
                    isNew = isNewContact,
                    onEditingChange = { client, isNew -> editingContact = client; isNewContact = isNew },
                )
                MorePage.COMPANY -> CompanyPage(vm, onLaunchWizard = onLaunchWizard, backdrop = toggleBackdrop)
                MorePage.NUMBERING -> NumberingPage(vm, toggleBackdrop)
                MorePage.DRIVE -> {
                    Text(strings.driveIntro, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                    if (settings?.googleAccountEmail.isNullOrBlank() == true) {
                        GoogleSignInButton(vm, toggleBackdrop)
                    }
                    DriveSettingsSection(vm)
                }
                MorePage.TAXPARAMS -> TaxParamsPage(vm, toggleBackdrop)
                MorePage.OTHER -> OtherPage(vm, onLaunchWizard, toggleBackdrop)
            }
        }
        }

    LiquidInfoDialog(
        visible = legalDialog == "legal",
        backdrop = dialogBackdrop,
        title = strings.legalLink,
        dismissLabel = strings.closeWord,
        onDismiss = { legalDialog = null },
        body = strings.legalBody,
    )
    LiquidInfoDialog(
        visible = legalDialog == "licenses",
        backdrop = dialogBackdrop,
        title = strings.licensesLink,
        dismissLabel = strings.closeWord,
        onDismiss = { legalDialog = null },
        body = strings.licensesBody,
    )
    DriveBackupChoiceDialog(vm, dialogBackdrop)
}

@Composable
private fun LegalLink(label: String, onClick: () -> Unit) {
    Text(
        label,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.clickable(onClick = onClick).padding(horizontal = 6.dp, vertical = 8.dp),
    )
}

@Composable
private fun MenuRow(icon: ImageVector, title: String, subtitle: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable { onClick() }.padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        Column(Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.SemiBold)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Icon(Icons.Filled.ExpandMore, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
}

// ---------------- Other: app updates & setup wizard ----------------
@Composable
private fun OtherPage(
    vm: AppViewModel,
    onLaunchWizard: () -> Unit,
    backdrop: com.kyant.backdrop.Backdrop,
) {
    val strings = xyz.mp3martin.defakto.domain.appStrings()
    val autoCheckUpdates by vm.autoCheckUpdates.collectAsState()
    val updateState by vm.updateState.collectAsState()

    Text(strings.updateAppSectionTitle, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
    Text(
        strings.updateCurrentVersionFmt.format(BuildConfig.VERSION_NAME),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(strings.updateAutoCheckTitle)
            Text(
                strings.updateAutoCheckHint,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        LiquidToggle(
            selected = { autoCheckUpdates },
            onSelect = { vm.setAutoCheckUpdates(it) },
            backdrop = backdrop,
        )
    }
    LiquidButton(
        onClick = { vm.checkForUpdates(manual = true) },
        backdrop = backdrop,
        modifier = Modifier.height(36.dp),
        enabled = !updateState.checking,
    ) {
        Text(
            if (updateState.checking) strings.updateChecking else strings.updateCheckButton,
            style = MaterialTheme.typography.labelMedium,
            maxLines = 1,
            softWrap = false,
        )
    }

    HorizontalDivider()
    Text(strings.setupWizardSectionTitle, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
    Text(strings.runWizardAgainLabel)
    LiquidButton(
        onClick = onLaunchWizard,
        backdrop = backdrop,
        modifier = Modifier.height(36.dp),
    ) {
        Text(
            strings.runWizardShort,
            style = MaterialTheme.typography.labelMedium,
            maxLines = 1,
            softWrap = false,
        )
    }
}

// ---------------- Contacts ----------------
@Composable
private fun ContactsPage(
    vm: AppViewModel,
    backdrop: com.kyant.backdrop.Backdrop,
    editing: Client?,
    isNew: Boolean,
    onEditingChange: (Client?, Boolean) -> Unit,
) {
    val strings = xyz.mp3martin.defakto.domain.appStrings()
    val contactsBackdrop = backdrop
    val clients by vm.clients.collectAsState()
    val ares by vm.aresResult.collectAsState()
    val aresLoading by vm.aresLoading.collectAsState()
    var search by remember { mutableStateOf("") }

    if (editing == null && !isNew) {
        LabeledField(search, { search = it }, strings.contactsSearchLabel, placeholder = strings.searchContactLabel)
        LiquidButton(
            onClick = { onEditingChange(Client(), true) },
            backdrop = contactsBackdrop,
            modifier = Modifier.fillMaxWidth(),
            tint = MaterialTheme.colorScheme.primary,
        ) { Text(strings.newContact, color = MaterialTheme.colorScheme.onPrimary) }
        val filtered = clients.filter {
            search.isBlank() || it.name.contains(search, true) || it.ico.contains(search)
        }
        if (filtered.isEmpty()) {
            Text(strings.noContactsText, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                strings.contactAresHint,
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        filtered.forEach { c ->
            Row(
                modifier = Modifier.fillMaxWidth().clickable { onEditingChange(c, false) }.padding(vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(c.name.ifBlank { strings.contactNoName }, fontWeight = FontWeight.SemiBold)
                    Text(
                        listOf(c.ico.takeIf { it.isNotBlank() }?.let { "IČO $it" }, "${c.zip} ${c.city}".trim().takeIf { it.isNotBlank() })
                            .filterNotNull().joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Icon(Icons.Filled.ExpandMore, contentDescription = null)
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
        }
    } else {
        val base = editing ?: Client()
        var name by remember(base.id) { mutableStateOf(base.name) }
        var ico by remember(base.id) { mutableStateOf(base.ico) }
        var dic by remember(base.id) { mutableStateOf(base.dic ?: "") }
        var street by remember(base.id) { mutableStateOf(base.street) }
        var city by remember(base.id) { mutableStateOf(base.city) }
        var zip by remember(base.id) { mutableStateOf(base.zip) }
        var email by remember(base.id) { mutableStateOf(base.email) }
        var phone by remember(base.id) { mutableStateOf(base.phone) }
        var note by remember(base.id) { mutableStateOf(base.note) }
        var dueDays by remember(base.id) { mutableStateOf(base.defaultDueDays?.toString() ?: "") }

        LaunchedEffect(ares) {
            ares?.let { r ->
                ico = r.ico
                name = r.name
                dic = r.dic.orEmpty()
                street = r.street
                city = r.city
                zip = r.zip
            }
        }

        LabeledField(name, { name = it }, strings.contactNameLabel, placeholder = strings.clientNamePlaceholder)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Top) {
            LabeledField(ico, { ico = it }, strings.icoLabel, modifier = Modifier.weight(1f), keyboard = KeyboardType.Number)
            LiquidButton(onClick = { if (!aresLoading) vm.lookupAres(ico) }, backdrop = contactsBackdrop, modifier = Modifier.padding(top = 12.dp), ) { Text(if (aresLoading) strings.loadingEllipsis else strings.loadFromAres) }
        }
        LabeledField(dic, { dic = it }, strings.contactDicLabel)
        LabeledField(street, { street = it }, strings.streetLabel)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            LabeledField(zip, { zip = it }, strings.zipLabel, modifier = Modifier.weight(1f), keyboard = KeyboardType.Number)
            LabeledField(city, { city = it }, strings.cityLabel, modifier = Modifier.weight(2f))
        }
        LabeledField(email, { email = it }, strings.contactEmailLabel, keyboard = KeyboardType.Email, placeholder = "info@example.cz")
        LabeledField(phone, { phone = it }, strings.contactPhoneLabel, keyboard = KeyboardType.Phone, placeholder = "+420 123 456 789")
        LabeledField(dueDays, { dueDays = it }, strings.contactDueDaysLabel, keyboard = KeyboardType.Number)
        LabeledField(note, { note = it }, strings.contactNoteLabel, singleLine = false, minLines = 2)
        LiquidButton(
            onClick = {
                vm.saveClient(base.copy(name = name, ico = ico, dic = dic.ifBlank { null }, street = street, city = city, zip = zip, email = email, phone = phone, note = note, defaultDueDays = dueDays.toIntOrNull())) {
                    onEditingChange(null, false); vm.clearAresResult()
                }
            },
            backdrop = contactsBackdrop,
            modifier = Modifier.fillMaxWidth(),
            tint = MaterialTheme.colorScheme.primary,
        ) { Text(strings.saveContact, color = MaterialTheme.colorScheme.onPrimary) }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
            LiquidButton(
                onClick = { onEditingChange(null, false); vm.clearAresResult() },
                backdrop = contactsBackdrop,
                modifier = Modifier.weight(1f),
            ) { Text(strings.cancelWord) }
            if (!isNew) {
                LiquidButton(
                    onClick = {
                        vm.deleteClient(base); onEditingChange(null, false)
                    },
                    backdrop = contactsBackdrop,
                    modifier = Modifier.weight(1f),
                    surfaceColor = MaterialTheme.colorScheme.error.copy(alpha = 0.16f),
                    borderColor = MaterialTheme.colorScheme.error.copy(alpha = 0.45f),
                    contentColor = MaterialTheme.colorScheme.error,
                ) {
                    Icon(Icons.Filled.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                    Text(" ${strings.deleteWord}", color = MaterialTheme.colorScheme.error, maxLines = 1, softWrap = false)
                }
            }
        }
    }
}

// ---------------- Company & bank ----------------
@Composable
private fun CompanyPage(vm: AppViewModel, onLaunchWizard: () -> Unit = {}, backdrop: com.kyant.backdrop.Backdrop) {
    val strings = xyz.mp3martin.defakto.domain.appStrings()
    val settings by vm.settings.collectAsState()
    val s = settings ?: return
    var name by remember { mutableStateOf(s.name) }
    var issuerName by remember { mutableStateOf(s.issuerName) }
    var ico by remember { mutableStateOf(s.ico) }
    var dic by remember { mutableStateOf(s.dic ?: "") }
    var street by remember { mutableStateOf(s.street) }
    var city by remember { mutableStateOf(s.city) }
    var zip by remember { mutableStateOf(s.zip) }
    var email by remember { mutableStateOf(s.email) }
    var phone by remember { mutableStateOf(s.phone) }
    var registerNote by remember { mutableStateOf(s.registerNote) }
    var bankAccount by remember { mutableStateOf(s.bankAccount) }
    var iban by remember { mutableStateOf(s.iban) }
    var swift by remember { mutableStateOf(s.swift) }
    var isVatPayer by remember { mutableStateOf(s.isVatPayer) }
    var defaultVatRate by remember { mutableStateOf(s.defaultVatRatePercent.toString()) }
    var isSecondary by remember { mutableStateOf(s.isSecondaryActivity) }
    var isOsvc by remember { mutableStateOf(s.isOsvc) }
    LaunchedEffect(isOsvc) {
        if (!isOsvc && registerNote == "Fyzická osoba zapsaná v živnostenském rejstříku.") {
            registerNote = ""
        } else if (isOsvc && registerNote.isBlank()) {
            registerNote = "Fyzická osoba zapsaná v živnostenském rejstříku."
        }
    }
    var healthInsurerCode by remember { mutableStateOf(HealthInsurer.fromCode(s.healthInsurerCode).code) }
    var flatRate by remember { mutableStateOf(s.flatRatePercent.toString()) }
    val taxState by vm.taxUiState.collectAsState()
    var taxMode by remember(s.taxMode) {
        mutableStateOf(
            runCatching { xyz.mp3martin.defakto.domain.TaxMode.valueOf(s.taxMode) }
                .getOrDefault(xyz.mp3martin.defakto.domain.TaxMode.FLAT_RATE)
        )
    }
    var activeMonths by remember(taxState.year, taxState.status.activeMonths) { mutableStateOf(taxState.status.activeMonths.toString()) }
    var paidVzp by remember(taxState.year, taxState.status.paidVzpAdvancesCzk) { mutableStateOf(taxState.status.paidVzpAdvancesCzk.toString()) }
    var paidCssz by remember(taxState.year, taxState.status.paidCsszAdvancesCzk) { mutableStateOf(taxState.status.paidCsszAdvancesCzk.toString()) }
    var actualExpenses by remember(taxState.year, taxState.status.actualExpensesCzk) { mutableStateOf(taxState.status.actualExpensesCzk.toString()) }
    val ares by vm.aresResult.collectAsState()
    val aresLoading by vm.aresLoading.collectAsState()

    LaunchedEffect(ares) {
        ares?.let { r ->
            name = r.name
            ico = r.ico
            dic = r.dic.orEmpty()
            street = r.street
            city = r.city
            zip = r.zip
            if (r.registryNote.isNotBlank()) registerNote = r.registryNote
        }
    }

    fun saveCompanyFields(
        vatPayer: Boolean = isVatPayer,
        osvc: Boolean = isOsvc,
        secondary: Boolean = isSecondary,
        insurerCode: String = healthInsurerCode,
        mode: xyz.mp3martin.defakto.domain.TaxMode = taxMode,
        onDone: (() -> Unit)? = null,
    ) {
        val base = vm.settings.value ?: s
        vm.saveSettings(
            base.copy(
                name = name, issuerName = issuerName.trim(), ico = ico, dic = dic.ifBlank { null }, street = street, city = city, zip = zip,
                email = email, phone = phone, registerNote = registerNote,
                bankAccount = bankAccount, iban = iban.trim(), swift = swift,
                isVatPayer = vatPayer,
                defaultVatRatePercent = defaultVatRate.toIntOrNull()?.coerceIn(0, 100) ?: 21,
                isSecondaryActivity = secondary, isOsvc = osvc,
                healthInsurerCode = HealthInsurer.fromCode(insurerCode).code,
                flatRatePercent = flatRate.toIntOrNull()?.coerceIn(0, 100) ?: 60,
                taxMode = if (osvc) mode.name else xyz.mp3martin.defakto.domain.TaxMode.OVERVIEW.name,
            )
        ) { onDone?.invoke() }
        val currentStatus = taxState.status
        vm.saveTaxStatus(
            currentStatus.copy(
                activeMonths = activeMonths.toIntOrNull()?.coerceIn(1, 12) ?: currentStatus.activeMonths,
                paidVzpAdvancesCzk = paidVzp.toLongOrNull() ?: currentStatus.paidVzpAdvancesCzk,
                paidCsszAdvancesCzk = paidCssz.toLongOrNull() ?: currentStatus.paidCsszAdvancesCzk,
                actualExpensesCzk = actualExpenses.toLongOrNull() ?: currentStatus.actualExpensesCzk,
            )
        )
    }

    DisposableEffect(Unit) {
        onDispose { saveCompanyFields() }
    }

    LabeledField(name, { name = it }, strings.companyNameLabel, placeholder = strings.companyNamePlaceholder, onDone = { saveCompanyFields() }, onFocusLost = { saveCompanyFields() })
    LabeledField(
        issuerName, { issuerName = it }, strings.issuerNameLabel,
        placeholder = name.ifBlank { strings.companyNamePlaceholder },
        supporting = strings.issuerNameBlankHint,
        onDone = { saveCompanyFields() }, onFocusLost = { saveCompanyFields() },
    )
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Top) {
        LabeledField(ico, { ico = it }, strings.icoLabel, modifier = Modifier.weight(1f), keyboard = KeyboardType.Number, placeholder = "12345678", onDone = { saveCompanyFields() }, onFocusLost = { saveCompanyFields() })
        LiquidButton(onClick = { if (!aresLoading) vm.lookupAres(ico) }, backdrop = backdrop, modifier = Modifier.padding(top = 12.dp), ) { Text(if (aresLoading) strings.loadingEllipsis else strings.loadFromAres) }
    }
    LabeledField(dic, { dic = it }, strings.dicCompanyLabel, onDone = { saveCompanyFields() }, onFocusLost = { saveCompanyFields() })
    LabeledField(street, { street = it }, strings.streetLabel, placeholder = strings.streetPlaceholder, onDone = { saveCompanyFields() }, onFocusLost = { saveCompanyFields() })
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        LabeledField(zip, { zip = it }, strings.zipLabel, modifier = Modifier.weight(1f), keyboard = KeyboardType.Number, placeholder = strings.zipPlaceholder, onDone = { saveCompanyFields() }, onFocusLost = { saveCompanyFields() })
        LabeledField(city, { city = it }, strings.cityLabel, modifier = Modifier.weight(2f), placeholder = strings.cityPlaceholder, onDone = { saveCompanyFields() }, onFocusLost = { saveCompanyFields() })
    }
    LabeledField(email, { email = it }, strings.contactEmailLabel, keyboard = KeyboardType.Email, placeholder = "info@example.cz", onDone = { saveCompanyFields() }, onFocusLost = { saveCompanyFields() })
    LabeledField(phone, { phone = it }, strings.contactPhoneLabel, keyboard = KeyboardType.Phone, placeholder = "+420 123 456 789", onDone = { saveCompanyFields() }, onFocusLost = { saveCompanyFields() })
    LabeledField(registerNote, { registerNote = it }, strings.registerNoteLabel, singleLine = false, minLines = 2, onDone = { saveCompanyFields() }, onFocusLost = { saveCompanyFields() })
    RegisterNotePresetChips(
        backdrop = backdrop,
        currentNote = registerNote,
        onSelect = { note -> registerNote = note; saveCompanyFields() },
    )

    HorizontalDivider()
    Text(strings.bankSection, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
    LabeledField(
        bankAccount,
        { v ->
            bankAccount = v
            CzechIban.toCzechIban(v)?.let { iban = it }
        },
        strings.bankAccountLabel, placeholder = strings.bankAccountPlaceholder,
        supporting = CzechIban.parseCzechAccount(bankAccount)?.let { strings.ibanRecognizedFmt.format(it.czechFormat) },
        onDone = { saveCompanyFields() }, onFocusLost = { saveCompanyFields() },
    )
    LabeledField(iban, { iban = it }, strings.ibanLabel, placeholder = strings.ibanPlaceholder, onDone = { saveCompanyFields() }, onFocusLost = { saveCompanyFields() })
    if (iban.isNotBlank()) {
        Text(
            if (CzechIban.isValidIban(iban)) strings.ibanValid else strings.ibanInvalid,
            style = MaterialTheme.typography.bodySmall,
            color = if (CzechIban.isValidIban(iban)) LocalAppColors.current.success else MaterialTheme.colorScheme.error,
        )
    }
    LabeledField(swift, { swift = it }, strings.swiftLabel, onDone = { saveCompanyFields() }, onFocusLost = { saveCompanyFields() })

    HorizontalDivider()
    Text(strings.vatSectionTitle, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
        Text(strings.notVatPayerLabel)
        LiquidToggle(selected = { !isVatPayer }, onSelect = { newValue -> val v = !newValue; isVatPayer = v; saveCompanyFields(vatPayer = v) }, backdrop = backdrop)
    }
    if (isVatPayer) {
        LabeledField(
            defaultVatRate, { defaultVatRate = it.filter { c -> c.isDigit() } },
            strings.defaultVatRateLabel, keyboard = KeyboardType.Number,
            supporting = strings.defaultVatRateHint,
            onDone = { saveCompanyFields() }, onFocusLost = { saveCompanyFields() },
        )
        Text(
            strings.vatDicHint,
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
        Text(strings.isOsvcLabel)
        LiquidToggle(selected = { isOsvc }, onSelect = { newValue -> isOsvc = newValue; saveCompanyFields(osvc = newValue) }, backdrop = backdrop)
    }
    if (isOsvc) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
            Text(strings.secondaryLabel)
            LiquidToggle(selected = { isSecondary }, onSelect = { newValue -> isSecondary = newValue; saveCompanyFields(secondary = newValue) }, backdrop = backdrop)
        }
        Text(
            strings.secondaryActivityHint,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(strings.healthInsurerLabel, fontWeight = FontWeight.SemiBold)
        HealthInsurerSelector(
            selectedCode = healthInsurerCode,
            onSelect = { insurer ->
                healthInsurerCode = insurer.code
                saveCompanyFields(insurerCode = insurer.code)
            },
            backdrop = backdrop,
        )
        Text(strings.modeCardTitle, fontWeight = FontWeight.Bold)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            LiquidChip(
                selected = taxMode == xyz.mp3martin.defakto.domain.TaxMode.FLAT_RATE,
                onClick = { taxMode = xyz.mp3martin.defakto.domain.TaxMode.FLAT_RATE; saveCompanyFields(mode = taxMode) },
                label = strings.modeFlat,
                backdrop = backdrop,
            )
            LiquidChip(
                selected = taxMode == xyz.mp3martin.defakto.domain.TaxMode.ACTUAL,
                onClick = { taxMode = xyz.mp3martin.defakto.domain.TaxMode.ACTUAL; saveCompanyFields(mode = taxMode) },
                label = strings.modeActual,
                backdrop = backdrop,
            )
            LiquidChip(
                selected = taxMode == xyz.mp3martin.defakto.domain.TaxMode.OVERVIEW,
                onClick = { taxMode = xyz.mp3martin.defakto.domain.TaxMode.OVERVIEW; saveCompanyFields(mode = taxMode) },
                label = strings.modeOverview,
                backdrop = backdrop,
            )
        }
        Text(
            when (taxMode) {
                xyz.mp3martin.defakto.domain.TaxMode.FLAT_RATE -> strings.modeFlatDesc
                xyz.mp3martin.defakto.domain.TaxMode.ACTUAL -> strings.modeActualDesc
                xyz.mp3martin.defakto.domain.TaxMode.OVERVIEW -> strings.modeOverviewDesc
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (taxMode == xyz.mp3martin.defakto.domain.TaxMode.FLAT_RATE) {
            Text(strings.flatRateLabel, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(30, 40, 60, 80).forEach { p ->
                    LiquidChip(
                        selected = flatRate.toIntOrNull() == p,
                        onClick = { flatRate = p.toString(); saveCompanyFields() },
                        label = "$p %",
                        backdrop = backdrop,
                    )
                }
            }
            Text(
                strings.flatRateDesc(flatRate.toIntOrNull() ?: 60),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            LabeledField(flatRate, { flatRate = it.filter { c -> c.isDigit() } }, strings.flatRateCustomLabel, keyboard = KeyboardType.Number, onDone = { saveCompanyFields() }, onFocusLost = { saveCompanyFields() })
            Text(
                strings.flatCapNoteFmt.format(flatRate.toIntOrNull() ?: 60, taxState.flatCapFormatted),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (taxMode == xyz.mp3martin.defakto.domain.TaxMode.ACTUAL) {
            LabeledField(actualExpenses, { actualExpenses = it }, strings.actualExpensesLabelFmt.format(taxState.year), keyboard = KeyboardType.Number, onDone = { saveCompanyFields() }, onFocusLost = { saveCompanyFields() })
        }
        if (taxMode != xyz.mp3martin.defakto.domain.TaxMode.OVERVIEW) {
            LabeledField(activeMonths, { activeMonths = it.filter { c -> c.isDigit() } }, strings.activeMonthsLabel, keyboard = KeyboardType.Number, onDone = { saveCompanyFields() }, onFocusLost = { saveCompanyFields() })
            LabeledField(
                paidVzp,
                { paidVzp = it },
                strings.paidHealthAdvancesLabel(HealthInsurer.fromCode(healthInsurerCode).shortName),
                keyboard = KeyboardType.Number,
                supporting = strings.paidVzpSupporting,
                onDone = { saveCompanyFields() },
                onFocusLost = { saveCompanyFields() },
            )
            LabeledField(paidCssz, { paidCssz = it }, strings.paidCsszLabel, keyboard = KeyboardType.Number, supporting = strings.paidCsszSupporting, onDone = { saveCompanyFields() }, onFocusLost = { saveCompanyFields() })
        }
    } else {
        Text(
            strings.isOsvcOffHint,
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }

    LiquidButton(
        onClick = {
            saveCompanyFields { vm.showMessage(strings.msgCompanySaved) }
        },
        backdrop = backdrop,
        modifier = Modifier.fillMaxWidth(),
        tint = MaterialTheme.colorScheme.primary,
    ) { Text(strings.saveCompany, color = MaterialTheme.colorScheme.onPrimary) }

}

// ---------------- Numbering & PDF ----------------
@Composable
private fun NumberingPage(vm: AppViewModel, backdrop: com.kyant.backdrop.Backdrop) {
    val strings = xyz.mp3martin.defakto.domain.appStrings()
    val settings by vm.settings.collectAsState()
    val s = settings ?: return
    val presetMasks = listOf("RRRRNNNN", "RRRR-NNN", "RRNNNN")
    var mask by remember(s.updatedAt) { mutableStateOf(s.invoiceNumberFormat) }
    // Explicit selection state, not derived from the mask string: saving an
    // unchanged preset mask must not snap the Vlastní chip back off.
    var isCustomMaskSelected by remember { mutableStateOf(s.invoiceNumberFormat !in presetMasks) }
    var wasCustomMaskSelected by remember { mutableStateOf(s.invoiceNumberFormat !in presetMasks) }
    val maskFocusRequester = remember { FocusRequester() }
    var dueDays by remember(s.updatedAt) { mutableStateOf(s.defaultDueDays.toString()) }
    var method by remember(s.updatedAt) { mutableStateOf(s.defaultPaymentMethod) }
    var pdfLang by remember(s.updatedAt) { mutableStateOf(s.pdfLanguage) }
    var invoicePreview by remember { mutableStateOf("") }
    val year = remember { java.time.LocalDate.now().year }

    LaunchedEffect(mask) {
        invoicePreview = Numbering.formatInvoiceNumber(
            mask.ifBlank { Numbering.DEFAULT_INVOICE_MASK },
            year,
            vm.nextInvoiceSequence(year),
        )
    }

    LaunchedEffect(isCustomMaskSelected) {
        if (isCustomMaskSelected && !wasCustomMaskSelected) {
            try {
                maskFocusRequester.requestFocus()
            } catch (e: Exception) {
                android.util.Log.e("DefaktoUI", "Could not focus invoice mask field: ${e.message}", e)
            }
        }
        wasCustomMaskSelected = isCustomMaskSelected
    }

    val currentSettingsState = rememberUpdatedState(s)
    fun saveNumbering(
        maskValue: String = mask,
        dueDaysValue: String = dueDays,
        methodValue: String = method,
        pdfLangValue: String = pdfLang,
        onDone: (() -> Unit)? = null,
    ) {
        val base = currentSettingsState.value
        vm.saveSettings(
            base.copy(
                invoiceNumberFormat = maskValue.ifBlank { Numbering.DEFAULT_INVOICE_MASK },
                defaultDueDays = dueDaysValue.toIntOrNull() ?: 14,
                constantSymbol = base.constantSymbol.ifBlank { "0308" },
                defaultPaymentMethod = methodValue,
                pdfLanguage = pdfLangValue,
            )
        ) { onDone?.invoke() }
    }

    // Latest field values for the dispose save: the remembered field states
    // are recreated when settings emit (keyed by updatedAt), so a dispose
    // lambda capturing them directly would read stale pre-edit values.
    val currentMaskState = rememberUpdatedState(mask)
    val currentDueDaysState = rememberUpdatedState(dueDays)
    val currentMethodState = rememberUpdatedState(method)
    val currentPdfLangState = rememberUpdatedState(pdfLang)

    fun saveNumberingIfValid() {
        if (currentMaskState.value.isBlank() || currentDueDaysState.value.toIntOrNull() == null) return
        saveNumbering(
            maskValue = currentMaskState.value,
            dueDaysValue = currentDueDaysState.value,
            methodValue = currentMethodState.value,
            pdfLangValue = currentPdfLangState.value,
        )
    }

    DisposableEffect(Unit) {
        onDispose { saveNumberingIfValid() }
    }

    Text(strings.numberingIntro, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        presetMasks.forEach { preset ->
            LiquidChip(
                selected = !isCustomMaskSelected && mask == preset,
                onClick = { isCustomMaskSelected = false; mask = preset; saveNumbering(maskValue = preset) },
                label = Numbering.formatInvoiceNumber(preset, year, 1),
                backdrop = backdrop,
            )
        }
        LiquidChip(
            selected = isCustomMaskSelected,
            onClick = { isCustomMaskSelected = true },
            label = strings.customMaskChip,
            backdrop = backdrop,
        )
    }
    if (isCustomMaskSelected) {
        LabeledField(mask, { mask = it }, strings.invoiceMaskLabel, placeholder = "RRRRNNNN", modifier = Modifier.focusRequester(maskFocusRequester), onDone = { if (mask.isNotBlank()) saveNumbering() }, onFocusLost = { if (mask.isNotBlank()) saveNumbering() })
        Text(strings.maskFormatHint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    Text(strings.nextInvoiceNumberFmt.format(invoicePreview), style = MaterialTheme.typography.bodyMedium)
    LabeledField(dueDays, { dueDays = it }, strings.defaultDueDaysLabel, keyboard = KeyboardType.Number, onDone = { if (dueDays.toIntOrNull() != null) saveNumbering() }, onFocusLost = { if (dueDays.toIntOrNull() != null) saveNumbering() })
    Text(strings.defaultPaymentTitle, fontWeight = FontWeight.SemiBold)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        LiquidChip(selected = method == PaymentMethod.BANK_TRANSFER.name, onClick = { method = PaymentMethod.BANK_TRANSFER.name; saveNumbering(methodValue = PaymentMethod.BANK_TRANSFER.name) }, label = strings.payBankChip, backdrop = backdrop)
        LiquidChip(selected = method == PaymentMethod.CASH.name, onClick = { method = PaymentMethod.CASH.name; saveNumbering(methodValue = PaymentMethod.CASH.name) }, label = strings.payCashChip, backdrop = backdrop)
    }
    Text(strings.pdfLanguageTitle, fontWeight = FontWeight.SemiBold)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        LiquidChip(selected = pdfLang != "en", onClick = { pdfLang = "cs"; saveNumbering(pdfLangValue = "cs") }, label = "🇨🇿 Čeština", backdrop = backdrop)
        LiquidChip(selected = pdfLang == "en", onClick = { pdfLang = "en"; saveNumbering(pdfLangValue = "en") }, label = "🇬🇧 English", backdrop = backdrop)
    }
    Text(
        strings.pdfLanguageHint,
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    LiquidButton(
        onClick = {
            saveNumbering { vm.showMessage(strings.msgNumberingSaved) }
        },
        backdrop = backdrop,
        modifier = Modifier.fillMaxWidth(),
        tint = MaterialTheme.colorScheme.primary,
    ) { Text(strings.saveNumbering, color = MaterialTheme.colorScheme.onPrimary) }
}

// ---------------- Tax params & reminders ----------------
@Composable
private fun TaxParamsPage(vm: AppViewModel, backdrop: com.kyant.backdrop.Backdrop) {
    val strings = xyz.mp3martin.defakto.domain.appStrings()
    val settings by vm.settings.collectAsState()
    val s = settings ?: return
    if (!s.isOsvc) {
        Text(
            strings.remindersOsvcOnly,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        return
    }
    val taxState by vm.taxUiState.collectAsState()
    var startMonth by remember { mutableStateOf(s.reminderStartMonth.toString()) }
    var startDay by remember { mutableStateOf(s.reminderStartDay.toString()) }
    var enabled by remember { mutableStateOf(s.remindersEnabled) }
    var dpfoOverride by remember(taxState.year, taxState.status.dpfoRequiredOverride, taxState.dpfoAutoRequired) {
        mutableStateOf(taxState.status.dpfoRequiredOverride)
    }
    val dpfoEffective = dpfoOverride ?: taxState.dpfoAutoRequired

    // Strictly draft-until-Save: toggles, DPFO override and date fields stay
    // local here and never mark the DB dirty or trigger Drive sync early.
    Text(strings.remindersIntro, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
        Text(if (enabled) strings.remindersOnLabel else strings.remindersOffLabel)
        LiquidToggle(
            selected = { enabled },
            onSelect = { newValue -> enabled = newValue },
            backdrop = backdrop,
        )
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.weight(1f)) {
            Text(strings.dpfoRequiredWord)
            Text(
                strings.dpfoRequiredCaption,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (dpfoOverride == null)
                        strings.dpfoAutoFmt.format(if (taxState.dpfoAutoRequired) (if (strings.lang == "en") "yes" else "ano") else (if (strings.lang == "en") "no" else "ne"))
                    else strings.dpfoManual,
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (dpfoOverride != null) {
                    TextButton(
                        onClick = { dpfoOverride = null },
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp),
                        modifier = Modifier.padding(start = 8.dp),
                    ) { Text(strings.resetAuto, style = MaterialTheme.typography.bodySmall) }
                }
            }
        }
        LiquidToggle(
            selected = { dpfoEffective },
            onSelect = { dpfoOverride = it },
            backdrop = backdrop,
        )
    }
    if (enabled) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            LabeledField(startMonth, { startMonth = it.filter { c -> c.isDigit() } }, strings.startMonthLabel, modifier = Modifier.weight(1f), keyboard = KeyboardType.Number)
            LabeledField(startDay, { startDay = it.filter { c -> c.isDigit() } }, strings.startDayLabel, modifier = Modifier.weight(1f), keyboard = KeyboardType.Number)
        }
    }
    LiquidButton(onClick = {
        val base = vm.settings.value ?: s
        val month = startMonth.toIntOrNull()?.coerceIn(1, 12) ?: base.reminderStartMonth
        val day = startDay.toIntOrNull()?.coerceIn(1, 28) ?: base.reminderStartDay
        vm.saveSettings(
            base.copy(
                reminderStartMonth = month,
                reminderStartDay = day,
                remindersEnabled = enabled,
            )
        ) {
            vm.showMessage(strings.msgRemindersSaved)
        }
        val current = taxState.status
        if (dpfoOverride != current.dpfoRequiredOverride) {
            vm.saveTaxStatus(current.copy(dpfoRequiredOverride = dpfoOverride))
        }
    }, backdrop = backdrop, modifier = Modifier.fillMaxWidth(), tint = MaterialTheme.colorScheme.primary) { Text(strings.saveReminders, color = MaterialTheme.colorScheme.onPrimary) }
    xyz.mp3martin.defakto.ui.components.NotificationStatusRow(vm, backdrop)

}

