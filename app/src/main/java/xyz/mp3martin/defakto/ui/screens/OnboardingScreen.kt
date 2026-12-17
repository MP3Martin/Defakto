package xyz.mp3martin.defakto.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import xyz.mp3martin.defakto.data.db.AppSettings
import xyz.mp3martin.defakto.data.db.PaymentMethod
import xyz.mp3martin.defakto.data.remote.GoogleDriveAuth
import xyz.mp3martin.defakto.domain.CzechIban
import xyz.mp3martin.defakto.domain.HealthInsurer
import xyz.mp3martin.defakto.domain.Numbering
import xyz.mp3martin.defakto.domain.TaxMode
import xyz.mp3martin.defakto.ui.AppViewModel
import xyz.mp3martin.defakto.ui.components.HealthInsurerSelector
import xyz.mp3martin.defakto.ui.components.LabeledField
import xyz.mp3martin.defakto.ui.components.RegisterNotePresetChips
import xyz.mp3martin.defakto.ui.theme.LocalAppColors
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import xyz.mp3martin.defakto.ui.components.liquid.LiquidButton
import xyz.mp3martin.defakto.ui.components.liquid.LiquidChip
import xyz.mp3martin.defakto.ui.components.liquid.LiquidToggle

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OnboardingScreen(vm: AppViewModel, onFinished: () -> Unit) {
    val strings = xyz.mp3martin.defakto.domain.appStrings()
    val backdropBackground = MaterialTheme.colorScheme.background
    val onboardingBackdrop = rememberLayerBackdrop {
        drawRect(backdropBackground)
        drawContent()
    }
    val settings by vm.settings.collectAsState()
    val ares by vm.aresResult.collectAsState()
    val aresLoading by vm.aresLoading.collectAsState()
    val context = LocalContext.current
    var step by remember { mutableStateOf(1) }
    var initialized by remember { mutableStateOf(false) }

    var name by remember { mutableStateOf("") }
    var ico by remember { mutableStateOf("") }
    var dic by remember { mutableStateOf("") }
    var street by remember { mutableStateOf("") }
    var city by remember { mutableStateOf("") }
    var zip by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var registerNote by remember { mutableStateOf("") }
    var bankAccount by remember { mutableStateOf("") }
    var iban by remember { mutableStateOf("") }
    var isVatPayer by remember { mutableStateOf(false) }
    var isSecondary by remember { mutableStateOf(true) }
    var isOsvc by remember { mutableStateOf(true) }
    var healthInsurerCode by remember { mutableStateOf(HealthInsurer.DEFAULT_CODE) }
    var selectedLanguage by remember { mutableStateOf("cs") }
    var mask by remember { mutableStateOf(Numbering.DEFAULT_INVOICE_MASK) }
    var customMask by remember { mutableStateOf(false) }
    var dueDays by remember { mutableStateOf("14") }
    var reminders by remember { mutableStateOf(true) }

    LaunchedEffect(settings) {
        val s = settings ?: return@LaunchedEffect
        if (!initialized) {
            initialized = true
            name = s.name; ico = s.ico; dic = s.dic ?: ""; street = s.street; city = s.city; zip = s.zip
            email = s.email; phone = s.phone; registerNote = s.registerNote; bankAccount = s.bankAccount; iban = s.iban
            isVatPayer = s.isVatPayer; isSecondary = s.isSecondaryActivity; isOsvc = s.isOsvc
            healthInsurerCode = HealthInsurer.fromCode(s.healthInsurerCode).code
            selectedLanguage = if (s.appLanguage == "en") "en" else "cs"
            mask = s.invoiceNumberFormat; dueDays = s.defaultDueDays.toString()
            customMask = s.invoiceNumberFormat !in listOf("RRRRNNNN", "RRRR-NNN", "RRNNNN")
            reminders = s.remindersEnabled
            if (s.googleAccountEmail.isNotBlank() && GoogleDriveAuth.accountEmail(context) == null) {
                GoogleDriveAuth.saveAccount(context, s.googleAccountEmail)
            }
        }
    }

    LaunchedEffect(ares) {
        ares?.let { r ->
            name = r.name
            ico = r.ico
            dic = r.dic.orEmpty()
            street = r.street
            city = r.city
            zip = r.zip
            if (r.registryNote.isNotBlank()) registerNote = r.registryNote
            else if (!isOsvc) registerNote = ""
        }
    }

    LaunchedEffect(isOsvc) {
        if (!isOsvc && registerNote == "Fyzická osoba zapsaná v živnostenském rejstříku.") {
            registerNote = ""
        } else if (isOsvc && registerNote.isBlank()) {
            registerNote = "Fyzická osoba zapsaná v živnostenském rejstříku."
        }
    }

    fun builtSettings(onboarded: Boolean): AppSettings {
        val base = settings ?: AppSettings()
        return base.copy(
            name = name, ico = ico, dic = dic.ifBlank { null }, street = street, city = city, zip = zip,
            email = email, phone = phone, registerNote = registerNote,
            bankAccount = bankAccount, iban = iban.trim(),
            isVatPayer = isVatPayer, isSecondaryActivity = isSecondary, isOsvc = isOsvc, flatRatePercent = 60,
            healthInsurerCode = HealthInsurer.fromCode(healthInsurerCode).code,
            taxMode = if (isOsvc) TaxMode.FLAT_RATE.name else TaxMode.OVERVIEW.name,
            invoiceNumberFormat = mask.ifBlank { Numbering.DEFAULT_INVOICE_MASK },
            defaultDueDays = dueDays.toIntOrNull()?.coerceAtLeast(1) ?: 14,
            defaultPaymentMethod = PaymentMethod.BANK_TRANSFER.name,
            remindersEnabled = reminders,
            appLanguage = selectedLanguage,
            onboarded = onboarded,
        )
    }

    // The folder step only exists once Google Drive is actually connected;
    // otherwise the wizard has 4 steps and skips straight to numbering.
    val driveConnected = settings?.googleAccountEmail?.isNotBlank() == true
    val totalSteps = if (driveConnected) 5 else 4

    fun finishSetup() {
        // MainActivity shows the system notification permission dialog by itself
        // once onboarding completes; denying it reveals the recovery card there.
        vm.saveSettings(builtSettings(onboarded = true)) { onFinished() }
    }

    val scrollState = rememberScrollState()
    BackHandler(enabled = step > 1) { step-- }
    LaunchedEffect(step) { scrollState.animateScrollTo(0) }

    Scaffold { padding ->
        Column(
            modifier = Modifier.padding(padding).fillMaxSize().verticalScroll(scrollState).padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text("Defakto", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)

            // stepper (4 steps by default; folder step appears only after Drive sign-in, making 5)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                (1..totalSteps).forEach { i ->
                    Box(
                        modifier = Modifier.size(28.dp).clip(CircleShape)
                            .background(if (i <= step) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(i.toString(), color = if (i <= step) androidx.compose.ui.graphics.Color.White else MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                    }
                    if (i < totalSteps) Box(Modifier.weight(1f).height(2.dp).background(MaterialTheme.colorScheme.surfaceVariant))
                }
            }
            Text(strings.stepOfFmt.format(step, totalSteps), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)

            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            when {
                step == 1 -> {
                    val pickerStrings = xyz.mp3martin.defakto.domain.AppStrings.forLanguage(selectedLanguage)
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                pickerStrings.languageStepTitle,
                                style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold,
                            )
                            Text(
                                pickerStrings.languageStepTitleOther,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        LanguageCard(
                            flag = "🇨🇿", title = "Čeština", description = strings.languageCsDescription,
                            selected = selectedLanguage != "en",
                            onClick = {
                                selectedLanguage = "cs"
                                vm.saveSettings((settings ?: AppSettings()).copy(appLanguage = "cs"))
                            },
                        )
                        LanguageCard(
                            flag = "🇬🇧", title = "English", description = strings.languageEnDescription,
                            selected = selectedLanguage == "en",
                            onClick = {
                                selectedLanguage = "en"
                                vm.saveSettings((settings ?: AppSettings()).copy(appLanguage = "en"))
                            },
                        )
                    }
                }
                step == 2 -> {
                    Text(strings.stepCompanyTitle, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    LabeledField(name, { name = it }, strings.companyNameLabel, placeholder = strings.companyNamePlaceholder)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Top) {
                        LabeledField(ico, { ico = it }, strings.icoLabel, modifier = Modifier.weight(1f), keyboard = KeyboardType.Number, placeholder = "12345678")
                        LiquidButton(
                            onClick = { if (!aresLoading) vm.lookupAres(ico) },
                            backdrop = onboardingBackdrop,
                            modifier = Modifier.padding(top = 12.dp),
                            ) { Text(if (aresLoading) strings.loadingEllipsis else strings.loadFromAres) }
                    }
                    LabeledField(dic, { dic = it }, strings.dicOptionalLabel)
                    LabeledField(street, { street = it }, strings.streetLabel, placeholder = strings.streetPlaceholder)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        LabeledField(zip, { zip = it }, strings.zipLabel, modifier = Modifier.weight(1f), keyboard = KeyboardType.Number, placeholder = strings.zipPlaceholder)
                        LabeledField(city, { city = it }, strings.cityLabel, modifier = Modifier.weight(2f), placeholder = strings.cityPlaceholder)
                    }
                    LabeledField(email, { email = it }, strings.contactEmailLabel, keyboard = KeyboardType.Email, placeholder = "info@example.cz")
                    LabeledField(phone, { phone = it }, strings.contactPhoneLabel, keyboard = KeyboardType.Phone, placeholder = "+420 123 456 789")
                    LabeledField(registerNote, { registerNote = it }, strings.registerNoteLabel, singleLine = false, minLines = 2)
                    RegisterNotePresetChips(
                        backdrop = onboardingBackdrop,
                        currentNote = registerNote,
                        onSelect = { registerNote = it },
                    )
                    LabeledField(
                        bankAccount,
                        { v -> bankAccount = v; CzechIban.toCzechIban(v)?.let { iban = it } },
                        strings.bankAccountLabel,
                        placeholder = strings.bankAccountPlaceholder,
                        supporting = if (iban.isNotBlank()) "IBAN: $iban" else null,
                    )
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                        Text(strings.notVatPayerLabel)
                        LiquidToggle(selected = { !isVatPayer }, onSelect = { isVatPayer = !it }, backdrop = onboardingBackdrop)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                        Text(strings.isOsvcLabel)
                        LiquidToggle(selected = { isOsvc }, onSelect = { isOsvc = it }, backdrop = onboardingBackdrop)
                    }
                    if (isOsvc) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                            Text(strings.secondaryLabel)
                            LiquidToggle(selected = { isSecondary }, onSelect = { isSecondary = it }, backdrop = onboardingBackdrop)
                        }
                        Text(strings.secondaryWizardHint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(strings.healthInsurerLabel, fontWeight = FontWeight.SemiBold)
                        HealthInsurerSelector(
                            selectedCode = healthInsurerCode,
                            onSelect = { healthInsurerCode = it.code },
                            backdrop = onboardingBackdrop,
                        )
                        Text(strings.flatRateWizardNote, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else {
                        Text(strings.notOsvcWizardNote, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                step == 3 -> {
                    Text(strings.stepDriveTitle, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text(strings.stepDriveIntro, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (driveConnected) {
                        val signedInEmail = settings?.googleAccountEmail?.takeIf { it.isNotBlank() }
                            ?: GoogleDriveAuth.accountEmail(context).orEmpty()
                        Text(strings.signedInAsFmt.format(signedInEmail), style = MaterialTheme.typography.bodyMedium)
                    } else {
                        GoogleSignInButton(vm, onboardingBackdrop)
                    }
                }
                step == 4 && driveConnected -> {
                    Text(strings.stepFolderTitle, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text(strings.folderIntro, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    DriveBrowser(vm, onSelectFolder = { folder ->
                        vm.selectRootFolder(folder.id, folder.name)
                    }, backdrop = onboardingBackdrop)
                    DriveSettingsSection(vm)
                }
                else -> {
                    Text(strings.stepNumberingTitle, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text(strings.numberingStepSubtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    val year = java.time.LocalDate.now().year
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("RRRRNNNN", "RRRR-NNN", "RRNNNN").forEach { preset ->
                            LiquidChip(
                                selected = !customMask && mask == preset,
                                onClick = { customMask = false; mask = preset },
                                label = Numbering.formatInvoiceNumber(preset, year, 1),
                                backdrop = onboardingBackdrop,
                            )
                        }
                        LiquidChip(
                            selected = customMask,
                            onClick = { customMask = true },
                            label = strings.customMaskChip,
                            backdrop = onboardingBackdrop,
                        )
                    }
                    if (customMask) {
                        LabeledField(mask, { mask = it }, strings.invoiceMaskLabel, placeholder = "RRRRNNNN")
                        Text(strings.maskFormatHint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text(strings.nextInvoiceNumberFmt.format(Numbering.formatInvoiceNumber(mask.ifBlank { Numbering.DEFAULT_INVOICE_MASK }, year, 1)), style = MaterialTheme.typography.bodyMedium)
                    LabeledField(dueDays, { dueDays = it }, strings.defaultDueDaysLabel, keyboard = KeyboardType.Number)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.weight(1f)) {
                            Text(strings.reminderToggleTitle)
                            Text(strings.reminderToggleSub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        LiquidToggle(selected = { reminders }, onSelect = { reminders = it }, backdrop = onboardingBackdrop)
                    }
                }
            }

            }
            Spacer(Modifier.weight(1f, fill = false))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                if (step > 1) {
                    LiquidButton(
                        onClick = { step -= 1 },
                        backdrop = onboardingBackdrop,
                        modifier = Modifier.weight(if (step == totalSteps) 0.7f else 1f),
                    ) { Text(strings.backWord, maxLines = 1) }
                }
                when {
                    step == 3 && !driveConnected -> {
                        LiquidButton(
                            onClick = { step = totalSteps },
                            backdrop = onboardingBackdrop,
                            modifier = Modifier.weight(1f),
                        ) { Text(strings.skipWord, maxLines = 1) }
                    }
                    step < totalSteps -> {
                        LiquidButton(
                            onClick = {
                                if (step == 2 && name.isBlank()) {
                                    vm.showMessage(strings.fillNameMsg)
                                    return@LiquidButton
                                }
                                vm.saveSettings(builtSettings(onboarded = false))
                                step += 1
                            },
                            backdrop = onboardingBackdrop,
                            modifier = Modifier.weight(1f),
                            tint = MaterialTheme.colorScheme.primary,
                        ) { Text(strings.continueWord, maxLines = 1, color = MaterialTheme.colorScheme.onPrimary) }
                    }
                    else -> {
                        LiquidButton(
                            onClick = { finishSetup() },
                            backdrop = onboardingBackdrop,
                            modifier = Modifier.weight(1.3f),
                            tint = MaterialTheme.colorScheme.primary,
                        ) { Text(strings.finishButton, maxLines = 1, color = MaterialTheme.colorScheme.onPrimary) }
                    }
                }
            }
            if (step != 3 && step != totalSteps) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    TextButton(onClick = {
                        vm.saveSettings(builtSettings(onboarded = true)) { onFinished() }
                    }, modifier = Modifier.fillMaxWidth()) { Text(strings.skipWizardButton, maxLines = 1) }
                }
            }
        }
    }
    DriveBackupChoiceDialog(vm, onboardingBackdrop)
}

/** Selectable language card: emerald 2.dp border, tinted fill and a trailing check when selected. */
@Composable
private fun LanguageCard(flag: String, title: String, description: String, selected: Boolean, onClick: () -> Unit) {
    androidx.compose.material3.Card(
        modifier = Modifier.fillMaxWidth()
            .border(
                if (selected) 2.dp else 1.dp,
                if (selected) LocalAppColors.current.success else MaterialTheme.colorScheme.outline,
                RoundedCornerShape(16.dp),
            )
            .clip(RoundedCornerShape(16.dp))
            .clickable { onClick() },
        colors = androidx.compose.material3.CardDefaults.cardColors(
            containerColor = if (selected) LocalAppColors.current.success.copy(alpha = 0.12f)
            else MaterialTheme.colorScheme.surface,
        ),
        shape = RoundedCornerShape(16.dp),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 18.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(flag, fontSize = 24.sp)
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (selected) {
                Icon(Icons.Filled.Check, contentDescription = null, tint = LocalAppColors.current.success)
            }
        }
    }
}
