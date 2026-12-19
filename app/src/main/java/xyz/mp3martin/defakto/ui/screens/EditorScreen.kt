package xyz.mp3martin.defakto.ui.screens

import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.os.Build
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.material3.AlertDialog
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenu
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDatePickerState
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.animateContentSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.zIndex
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import xyz.mp3martin.defakto.data.db.Entry
import xyz.mp3martin.defakto.data.db.EntryKind
import xyz.mp3martin.defakto.data.db.InvoiceItem
import xyz.mp3martin.defakto.data.db.PaymentMethod
import xyz.mp3martin.defakto.domain.CzechIban
import xyz.mp3martin.defakto.domain.CzFormat
import xyz.mp3martin.defakto.domain.Numbering
import xyz.mp3martin.defakto.domain.Spayd
import xyz.mp3martin.defakto.domain.shouldRenderPaymentQr
import xyz.mp3martin.defakto.ui.AppViewModel
import xyz.mp3martin.defakto.ui.components.LabeledField
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.layout.offset
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Edit
import androidx.compose.ui.draw.clipToBounds
import xyz.mp3martin.defakto.ui.components.liquid.LocalDialogBackdrop
import xyz.mp3martin.defakto.ui.components.liquid.LiquidIconButton
import xyz.mp3martin.defakto.ui.components.scaleToFitWidth
import xyz.mp3martin.defakto.ui.components.BottomFadeScrim
import xyz.mp3martin.defakto.ui.components.LiquidTopBar
import xyz.mp3martin.defakto.ui.components.TopBarScrim
import xyz.mp3martin.defakto.ui.theme.Accent
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.drawPlainBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.vibrancy
import xyz.mp3martin.defakto.ui.components.liquid.LiquidButton
import xyz.mp3martin.defakto.ui.components.liquid.LiquidDialog
import xyz.mp3martin.defakto.ui.components.liquid.LiquidDialogActions
import xyz.mp3martin.defakto.ui.components.liquid.LiquidChip
import xyz.mp3martin.defakto.ui.components.liquid.LiquidSegmentedTabs
import xyz.mp3martin.defakto.ui.components.liquid.LiquidToggle
import xyz.mp3martin.defakto.ui.theme.LocalAppColors
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import kotlin.math.round

private val UNIT_PRESETS = listOf("ks", "hod", "den", "m", "m²", "kg")

/** Form fields are snapshot state so totals/checklist/preview recompose live. */
class ItemForm(
    val id: String = java.util.UUID.randomUUID().toString(),
    descriptionInit: String = "",
    quantityInit: String = "1",
    unitInit: String = "ks",
    priceInit: String = "",
    vatRateInit: String = "21",
) {
    var description: String by mutableStateOf(descriptionInit)
    var quantity: String by mutableStateOf(quantityInit)
    var unit: String by mutableStateOf(unitInit)
    var isCustomUnit: Boolean by mutableStateOf(unitInit.isNotBlank() && unitInit !in UNIT_PRESETS)
    var lastPresetUnit: String by mutableStateOf(if (unitInit in UNIT_PRESETS) unitInit else "ks")
    var price: String by mutableStateOf(priceInit)
    var vatRate: String by mutableStateOf(vatRateInit)
}

/**
 * Unit-of-measure field: preset dropdown by default, swapping in place to a
 * focused text input for “Vlastní…” with identical weight and field
 * dimensions (zero layout jump). An emptied custom field snap-backs to the
 * last preset once it has had focus and loses it.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RowScope.UnitField(form: ItemForm) {
    val strings = xyz.mp3martin.defakto.domain.appStrings()
    var expanded by remember { mutableStateOf(false) }
    var justSwitchedToCustom by remember { mutableStateOf(false) }
    var hasHadFocus by remember { mutableStateOf(false) }
    val focusRequester = remember { FocusRequester() }
    // Slightly smaller value text so the longest preset ("paušál") fits
    // beside the chevron in the narrow column at any screen width.
    val unitTextStyle = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.sp)

    LaunchedEffect(form.isCustomUnit) {
        if (form.isCustomUnit && justSwitchedToCustom) {
            justSwitchedToCustom = false
            focusRequester.requestFocus()
        }
    }

    if (form.isCustomUnit) {
        OutlinedTextField(
            value = form.unit,
            onValueChange = { form.unit = it },
            label = { Text(strings.unitLabel) },
            placeholder = { Text(strings.unitPlaceholder) },
            singleLine = true,
            textStyle = unitTextStyle,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text),
            modifier = Modifier.weight(1f)
                .heightIn(min = 56.dp)
                .focusRequester(focusRequester)
                .onFocusChanged { focusState ->
                    if (focusState.isFocused) {
                        hasHadFocus = true
                    } else if (hasHadFocus && form.unit.trim().isEmpty()) {
                        form.isCustomUnit = false
                        form.unit = form.lastPresetUnit
                    }
                },
        )
    } else {
        ExposedDropdownMenuBox(
            expanded = expanded,
            onExpandedChange = { expanded = it },
            modifier = Modifier.weight(1f),
        ) {
            OutlinedTextField(
                value = form.unit,
                onValueChange = { form.unit = it },
                label = { Text(strings.unitLabel) },
                placeholder = { Text(strings.unitPlaceholder) },
                singleLine = true,
                readOnly = true,
                textStyle = unitTextStyle,
                trailingIcon = {
                    Icon(
                        Icons.Filled.ArrowDropDown,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text),
                modifier = Modifier.menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable).fillMaxWidth().heightIn(min = 56.dp),
            )
            ExposedDropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false },
            ) {
                UNIT_PRESETS.forEach { preset ->
                    DropdownMenuItem(
                        text = { Text(preset) },
                        onClick = {
                            form.unit = preset
                            form.lastPresetUnit = preset
                            expanded = false
                        },
                    )
                }
                DropdownMenuItem(
                    text = { Text(strings.customUnitLabel) },
                    onClick = {
                        expanded = false
                        form.unit = ""
                        form.isCustomUnit = true
                        hasHadFocus = false
                        justSwitchedToCustom = true
                    },
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditorScreen(
    vm: AppViewModel,
    entryId: String?,
    initialKind: String,
    onClose: () -> Unit,
    onSaved: () -> Unit,
) {
    val strings = xyz.mp3martin.defakto.domain.appStrings()
    val editorBackdropBackground = MaterialTheme.colorScheme.background
    val editorBackdrop = rememberLayerBackdrop {
        drawRect(editorBackdropBackground)
        drawContent()
    }
    // Captured from the scrolling form for the glass top/bottom bars only;
    // form controls keep sampling editorBackdrop above.
    val barsBackdrop = rememberLayerBackdrop {
        drawRect(editorBackdropBackground)
        drawContent()
    }
    // Records the bottom bar's own blurred surface (see Layer 1 below) so the
    // save button refracts the card surface, never the raw form behind it.
    val barBackdrop = rememberLayerBackdrop()
    val bottomPanelTint = LocalAppColors.current.glassSurface
    val statusBarTopPadding = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navigationBarBottomPadding = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    // Measured height of the floating bottom card, so the form reserves exactly
    // the space it floats over while scrolling full-bleed behind it.
    var bottomCardHeight by remember { mutableStateOf(150.dp) }
    val density = LocalDensity.current
    val settings by vm.settings.collectAsState()
    val clients by vm.clients.collectAsState()
    val ares by vm.aresResult.collectAsState()
    val aresLoading by vm.aresLoading.collectAsState()

    var loaded by remember { mutableStateOf(entryId == null) }
    var existing by remember { mutableStateOf<Entry?>(null) }
    var kind by remember { mutableStateOf(initialKind) }
    var clientId by remember { mutableStateOf<String?>(null) }
    var clientName by remember { mutableStateOf("") }
    var clientIco by remember { mutableStateOf("") }
    var clientDic by remember { mutableStateOf("") }
    var clientStreet by remember { mutableStateOf("") }
    var clientCity by remember { mutableStateOf("") }
    var clientZip by remember { mutableStateOf("") }
    var title by remember { mutableStateOf("") }
    var issuerName by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var issueDate by remember { mutableStateOf(LocalDate.now()) }
    var duzpDate by remember { mutableStateOf<LocalDate?>(null) }
    var dueDate by remember { mutableStateOf<LocalDate?>(LocalDate.now().plusDays(14)) }
    var isPaid by remember { mutableStateOf(false) }
    var paidDate by remember { mutableStateOf<LocalDate?>(LocalDate.now()) }
    var paymentMethod by remember { mutableStateOf(PaymentMethod.BANK_TRANSFER.name) }
    var noteBefore by remember { mutableStateOf("") }
    var noteAfter by remember { mutableStateOf("") }
    val items = remember { mutableStateListOf(ItemForm()) }
    var previewNumber by remember { mutableStateOf("") }
    var previewReady by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var showClientPicker by remember { mutableStateOf(false) }
    var clientSearch by remember { mutableStateOf("") }

    LaunchedEffect(entryId) {
        if (entryId != null) {
            val e = vm.entryById(entryId)
            if (e != null) {
                existing = e
                kind = e.kind; clientId = e.clientId
                clientName = e.clientName; clientIco = e.clientIco; clientDic = e.clientDic ?: ""
                clientStreet = e.clientStreet; clientCity = e.clientCity; clientZip = e.clientZip
                title = e.title; issuerName = e.issuerName; description = e.description
                issueDate = e.issueDate; dueDate = e.dueDate; duzpDate = e.duzpDate
                isPaid = e.isPaid; paidDate = e.paidDate ?: LocalDate.now()
                paymentMethod = e.paymentMethod
                noteBefore = e.noteBeforeItems; noteAfter = e.noteAfterItems
                val loadedItems = vm.itemsOf(e.id)
                items.clear()
                if (loadedItems.isEmpty()) items.add(ItemForm())
                loadedItems.forEach { it ->
                    items.add(
                        ItemForm(
                            id = it.id, descriptionInit = it.description,
                            quantityInit = CzFormat.quantity(it.quantity), unitInit = it.unit,
                            priceInit = CzFormat.czkMoney(it.unitPriceHalere),
                            vatRateInit = it.vatRatePercent.toString(),
                        )
                    )
                }
            }
            loaded = true
        } else {
            val s = settings
            if (s != null) {
                dueDate = LocalDate.now().plusDays(s.defaultDueDays.toLong())
                paymentMethod = s.defaultPaymentMethod
            }
        }
    }

    LaunchedEffect(settings?.defaultDueDays, entryId) {
        if (entryId == null && settings != null && existing == null) {
            // only before the user edits dates manually it is fine to keep this as initial value
        }
    }

    // ARES result fills the form fields.
    LaunchedEffect(ares) {
        ares?.let { r ->
            clientIco = r.ico
            clientName = r.name
            clientDic = r.dic.orEmpty()
            clientStreet = r.street
            clientCity = r.city
            clientZip = r.zip
        }
    }

    val isInvoice = kind == EntryKind.INVOICE.name
    LaunchedEffect(isInvoice, issueDate, existing?.displayNumber) {
        previewNumber = when {
            existing != null -> existing!!.displayNumber
            isInvoice -> vm.nextInvoicePreview(issueDate.year)
            else -> vm.nextJobPreview()
        }
    }

    // The A4 preview sits far below the fold; composing it on the first frame
    // delays the editor appearing after tapping +, so defer it by one frame.
    LaunchedEffect(Unit) {
        withFrameNanos { }
        previewReady = true
    }

    fun itemHalere(item: ItemForm): Triple<Double, Long, Long> {
        val qty = CzFormat.parseQuantity(item.quantity) ?: 0.0
        val price = CzFormat.parseMoneyToHalere(item.price) ?: 0L
        val line = round(qty * price).toLong()
        return Triple(qty, price, line)
    }
    fun vatRateOf(item: ItemForm): Int = item.vatRate.toIntOrNull()?.coerceIn(0, 100) ?: 0
    val isVatPayerNow = settings?.isVatPayer == true
    val vatBreakdown = xyz.mp3martin.defakto.domain.VatCalculator.breakdown(
        items.map { itemHalere(it).third to vatRateOf(it) },
        isVatPayerNow,
    )
    val totalHalere = vatBreakdown.grossHalere

    val s = settings
    val vs = Numbering.variableSymbolFor(previewNumber, isInvoice)
    val ibanValid = s != null && CzechIban.isValidIban(s.iban)
    val hasSupplierNameIco = s != null && !s.name.isNullOrBlank() && !s.ico.isNullOrBlank()
    val hasSupplierAddress = s != null && !s.street.isNullOrBlank() && !s.city.isNullOrBlank()
    val showQrPreview = shouldRenderPaymentQr(
        isInvoice = isInvoice,
        isBankTransfer = paymentMethod == PaymentMethod.BANK_TRANSFER.name,
        iban = s?.iban.orEmpty(),
        totalHalere = totalHalere,
    )

    fun canSave(): Boolean {
        if (clientName.isBlank()) return false
        if (isInvoice) return items.any { CzFormat.isValidInvoiceItem(it.description, it.price) }
        return true
    }

    // Floating glass bars over the full-bleed scrolling form: no docked slabs.
    // The form (declared last, drawn first via zIndex) is recorded into
    // barsBackdrop; the scrim has no blur and both floating elements sample
    // that capture from outside the form subtree, like the main scaffold bars.
    Box(modifier = Modifier.fillMaxSize()) {
        // Shared top scrim matching the main scaffold fade (no blur).
        TopBarScrim(backdrop = barsBackdrop, modifier = Modifier.align(Alignment.TopCenter))
        LiquidTopBar(
            title = if (existing != null) strings.editorTitleEditFmt.format(existing!!.displayNumber) else if (isInvoice) strings.editorTitleNewInvoice else strings.editorTitleNewJob,
            onBack = onClose,
            backdrop = barsBackdrop,
            modifier = Modifier.align(Alignment.TopCenter),
        )
        // Bottom fade scrim behind the floating card, transparent at its top.
        BottomFadeScrim(modifier = Modifier.align(Alignment.BottomCenter))
        // Floating bottom action card, inset on all sides like the bottom nav pill.
        // Two layers like LiquidDialog: the glass surface blurs the form and
        // records itself into barBackdrop; the content, including the save
        // button, renders above it sampling barBackdrop so form fields can
        // never punch through the button fill.
        Box(
            modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().zIndex(10f)
                .padding(start = 16.dp, end = 16.dp, bottom = 16.dp + navigationBarBottomPadding)
                .onSizeChanged { bottomCardHeight = with(density) { it.height.toDp() } }
        ) {
            Box(
                Modifier.matchParentSize()
                    .drawBackdrop(
                        backdrop = barsBackdrop,
                        shape = { RoundedCornerShape(28.dp) },
                        effects = {
                            vibrancy()
                            if (Build.VERSION.SDK_INT >= 31) blur(6.dp.toPx())
                        },
                        highlight = { Highlight.Default.copy(width = 1.dp, blurRadius = 1.dp, alpha = 0.6f) },
                        onDrawSurface = { drawRect(bottomPanelTint) },
                    )
                    .layerBackdrop(barBackdrop)
            )
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(strings.totalWord, fontWeight = FontWeight.Bold)
                    Text(CzFormat.czkMoneyWithSuffix(totalHalere), fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                }
                val saveEnabled = canSave() && loaded && !saving
                LiquidButton(
                    onClick = {
                        if (!saveEnabled) return@LiquidButton
                        saving = true
                        val nowItems = items.mapIndexed { idx, form ->
                            val (qty, price, line) = itemHalere(form)
                            InvoiceItem(
                                id = form.id, position = idx, description = form.description.trim(),
                                quantity = qty, unit = form.unit.trim(), unitPriceHalere = price, lineTotalHalere = line,
                                vatRatePercent = if (isVatPayerNow) vatRateOf(form) else 0,
                            )
                        }.filter { it.description.isNotBlank() || it.lineTotalHalere > 0 }
                        val base = existing ?: Entry()
                        val entry = base.copy(
                            id = existing?.id ?: base.id,
                            kind = kind,
                            clientId = clientId,
                            clientName = clientName.trim(), clientIco = clientIco.trim(), clientDic = clientDic.trim().ifBlank { null },
                            clientStreet = clientStreet.trim(), clientCity = clientCity.trim(), clientZip = clientZip.trim(),
                            title = title.trim(), issuerName = issuerName.trim(), description = description.trim(),
                            issueDate = issueDate,
                            duzpDate = if (isInvoice && isVatPayerNow) (duzpDate ?: issueDate) else null,
                            dueDate = if (isInvoice) dueDate else null,
                            paidDate = if (isPaid) (paidDate ?: LocalDate.now()) else null,
                            isPaid = isPaid,
                            paymentMethod = paymentMethod,
                            noteBeforeItems = noteBefore.trim(), noteAfterItems = noteAfter.trim(),
                        )
                        vm.saveEntry(entry, nowItems, onDone = { onSaved() }, onFailure = { saving = false })
                    },
                    backdrop = barBackdrop,
                    modifier = Modifier.fillMaxWidth(),
                    enabled = saveEnabled,
                    tint = if (saveEnabled) MaterialTheme.colorScheme.primary else Color.Unspecified,
                ) { Text(if (existing != null) strings.saveChangesBtn else if (isInvoice) strings.createInvoiceBtn else strings.createJobBtn, color = if (saveEnabled) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f)) }
                if (!canSave()) {
                    Text(
                        if (clientName.isBlank()) strings.needClientMsg else strings.needItemMsg,
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        }
        LazyColumn(
            modifier = Modifier.fillMaxSize().zIndex(0f).layerBackdrop(barsBackdrop),
            contentPadding = PaddingValues(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Internal spacers (not viewport padding) so the form scrolls
            // full-bleed behind the floating bars and clears them at both ends.
            item(key = "top_spacer") {
                Spacer(Modifier.height(statusBarTopPadding + 68.dp))
            }
            item(key = "switcher") {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (existing == null) {
                // Compact liquid sliding-pill Invoice / Job switcher. Switching only
                // changes `kind`; every entered field (client, items, amounts, notes,
                // dates) stays as-is.
                LiquidSegmentedTabs(
                    selectedIndex = { if (isInvoice) 0 else 1 },
                    onSelected = { index -> kind = if (index == 0) EntryKind.INVOICE.name else EntryKind.JOB.name },
                    labels = listOf(strings.kindInvoiceSeg, strings.kindJobSeg),
                    backdrop = editorBackdrop,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (!isInvoice) {
                    Text(
                        strings.kindJobSubtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                    )
                }
                Text(
                    if (isInvoice) strings.invoiceNumberLineFmt.format(previewNumber.ifBlank { "…" })
                    else strings.jobNumberLineFmt.format(previewNumber.ifBlank { "…" }),
                    color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall,
                )
            } else {
                Text(strings.numberUnchanged.format(existing!!.displayNumber), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            }
            }
            }

            item(key = "client") {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            // --- client ---
            Text(strings.clientSection, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            LabeledField(clientName, { clientName = it; clientId = null }, strings.clientNameLabel, placeholder = strings.clientNamePlaceholder)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Top) {
                LabeledField(clientIco, { clientIco = it }, strings.icoLabel, modifier = Modifier.weight(1f), keyboard = KeyboardType.Number, placeholder = "12345678")
                LiquidButton(
                    onClick = { if (!aresLoading && clientIco.isNotBlank()) vm.lookupAres(clientIco) },
                    backdrop = editorBackdrop,
                    modifier = Modifier.padding(top = 12.dp),
                    ) { Text(if (aresLoading) strings.loadingEllipsis else strings.loadFromAres) }
            }
            LiquidButton(
                onClick = { showClientPicker = true },
                backdrop = editorBackdrop,
                modifier = Modifier.fillMaxWidth(),
            ) { Text(strings.pickSavedContact) }
            LabeledField(clientDic, { clientDic = it }, strings.dicOptionalLabel)
            LabeledField(clientStreet, { clientStreet = it }, strings.streetLabel, placeholder = strings.streetPlaceholder)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                LabeledField(clientZip, { clientZip = it }, strings.zipLabel, modifier = Modifier.weight(1f), keyboard = KeyboardType.Number, placeholder = strings.zipPlaceholder)
                LabeledField(clientCity, { clientCity = it }, strings.cityLabel, modifier = Modifier.weight(2f), placeholder = strings.cityPlaceholder)
            }

            HorizontalDivider()
            }
            }

            item(key = "dates") {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            // --- dates & payment ---
            Text(strings.docSection, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            LabeledField(title, { title = it }, strings.docTitleLabel)
            LabeledField(
                issuerName, { issuerName = it }, strings.issuerNameOverrideLabel,
                placeholder = s?.issuerName?.ifBlank { s.name }.orEmpty(),
                supporting = strings.issuerNameBlankHint,
            )
            LabeledField(description, { description = it }, strings.docDescriptionLabel, singleLine = false, minLines = 2)
            DateField(strings.issueDateLabel, issueDate, backdrop = editorBackdrop) { issueDate = it }
            if (isInvoice) {
                if (isVatPayerNow) {
                    DateField(strings.duzpLabel, duzpDate ?: issueDate, backdrop = editorBackdrop) { duzpDate = it }
                }
                DateField(strings.dueDateLabel, dueDate, backdrop = editorBackdrop) { dueDate = it }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(7, 14, 30).forEach { d ->
                        LiquidChip(selected = dueDate == issueDate.plusDays(d.toLong()), onClick = { dueDate = issueDate.plusDays(d.toLong()) }, label = strings.duePlusDaysFmt.format(d), backdrop = editorBackdrop)
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                    Text(strings.alreadyPaid)
                    LiquidToggle(selected = { isPaid }, onSelect = { isPaid = it }, backdrop = editorBackdrop)
                }
                if (isPaid) DateField(strings.paidDateLabel, paidDate, backdrop = editorBackdrop) { paidDate = it }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    LiquidChip(
                        selected = paymentMethod == PaymentMethod.BANK_TRANSFER.name,
                        onClick = { paymentMethod = PaymentMethod.BANK_TRANSFER.name },
                        label = strings.payBankChip,
                        backdrop = editorBackdrop,
                    )
                    LiquidChip(
                        selected = paymentMethod == PaymentMethod.CASH.name,
                        onClick = { paymentMethod = PaymentMethod.CASH.name },
                        label = strings.payCashChip,
                        backdrop = editorBackdrop,
                    )
                }
            } else {
                Text(strings.jobNoDueHint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }

            HorizontalDivider()
            }
            }

            item(key = "items") {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            // --- items ---
            Text(strings.itemsSection, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            LabeledField(noteBefore, { noteBefore = it }, strings.noteBeforeLabel, singleLine = false, minLines = 1)
            items.forEachIndexed { idx, form ->
                Column(
                    modifier = Modifier.fillMaxWidth().border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(12.dp)).padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(strings.itemNumberFmt.format(idx + 1), fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                        if (items.size > 1) {
                            IconButton(onClick = { items.removeAt(idx) }) {
                                Icon(Icons.Filled.Delete, contentDescription = strings.removeItemDesc, tint = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                    LabeledField(form.description, { form.description = it }, strings.itemDescriptionLabel, singleLine = true)
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        LabeledField(form.quantity, { form.quantity = it }, strings.qtyLabel, modifier = Modifier.weight(1f), keyboard = KeyboardType.Decimal, singleLine = true)
                        UnitField(form)
                    }
                    LabeledField(form.price, { form.price = it }, if (isVatPayerNow) strings.priceExVatLabel else strings.priceLabel, modifier = Modifier.fillMaxWidth(), keyboard = KeyboardType.Decimal, singleLine = true)
                    if (isVatPayerNow) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(strings.vatShortLabel, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            listOf(21, 12, 0).forEach { rate ->
                                LiquidChip(
                                    selected = vatRateOf(form) == rate,
                                    onClick = { form.vatRate = rate.toString() },
                                    label = "$rate %",
                                    backdrop = editorBackdrop,
                                )
                            }
                            LabeledField(
                                form.vatRate, { form.vatRate = it.filter { c -> c.isDigit() } },
                                "${strings.vatShortLabel} %", modifier = Modifier.weight(1f), keyboard = KeyboardType.Number,
                            )
                        }
                        Text(
                            strings.pricesExVatNote,
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    val (_, _, line) = itemHalere(form)
                    if (isVatPayerNow) {
                        val lineVat = xyz.mp3martin.defakto.domain.VatCalculator.vatFor(line, vatRateOf(form))
                        Text(
                            strings.subtotalVatFmt.format(
                                CzFormat.czkMoneyWithSuffix(line),
                                CzFormat.czkMoneyWithSuffix(lineVat),
                                CzFormat.czkMoneyWithSuffix(line + lineVat),
                            ),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        Text(strings.subtotalLabelFmt.format(CzFormat.czkMoneyWithSuffix(line)), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            LiquidButton(
                onClick = { items.add(ItemForm(vatRateInit = (settings?.defaultVatRatePercent ?: 21).toString())) },
                backdrop = editorBackdrop,
            ) {
                Icon(Icons.Filled.Add, contentDescription = null); Text(" ${strings.addItem}")
            }
            }
            }

            item(key = "notes") {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            LabeledField(noteAfter, { noteAfter = it }, strings.noteAfterLabel, singleLine = false, minLines = 1)

            HorizontalDivider()
            }
            }

            item(key = "checklist") {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            // --- §435 checklist ---
            Text(strings.checklistTitle, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            CheckRow(strings.checkSupplier, hasSupplierNameIco)
            CheckRow(strings.checkSupplierAddress, hasSupplierAddress)
            CheckRow(strings.checkBank, isInvoice && paymentMethod == PaymentMethod.CASH.name || ibanValid)
            CheckRow(strings.checkClientName, clientName.isNotBlank())
            CheckRow(strings.checkClientAddress, clientStreet.isNotBlank() && clientCity.isNotBlank())
            CheckRow(strings.checkIssueDate, true)
            if (isVatPayerNow) CheckRow(strings.checkSupplierDic, !s?.dic.isNullOrBlank())
            CheckRow(strings.checkItems, isInvoice && items.any { CzFormat.isValidInvoiceItem(it.description, it.price) })

            HorizontalDivider()
            }
            }

            item(key = "preview") {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            // --- live A4 preview ---
            Text(strings.previewTitle, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            if (previewReady) RealInvoicePreview(
                settings = s,
                entryId = entryId,
                issuerName = issuerName,
                isInvoice = isInvoice,
                displayNumber = previewNumber,
                clientName = clientName, clientStreet = clientStreet, clientCity = clientCity, clientZip = clientZip,
                clientIco = clientIco, clientDic = clientDic,
                issueDate = issueDate, duzpDate = duzpDate ?: issueDate, dueDate = dueDate,
                paymentMethod = paymentMethod,
                variableSymbol = vs,
                noteBefore = noteBefore, noteAfter = noteAfter,
                items = items,
                isVatPayerNow = isVatPayerNow,
            )
            }
            }
            item(key = "bottom_spacer") {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Spacer(Modifier.height(24.dp))
                    Spacer(Modifier.height(bottomCardHeight + navigationBarBottomPadding + 28.dp))
                }
            }
        }
    }

    if (showClientPicker) LiquidDialog(
        visible = true,
        backdrop = editorBackdrop,
        onDismissRequest = { showClientPicker = false },
        title = strings.pickContactTitle,
        content = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    LabeledField(clientSearch, { clientSearch = it }, strings.searchContactLabel)
                    Column(modifier = Modifier.height(280.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        val filteredClients = clients.filter {
                            clientSearch.isBlank() || it.name.contains(clientSearch, true) || it.ico.contains(clientSearch)
                        }
                        if (filteredClients.isEmpty()) Text(strings.noSavedContacts, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        filteredClients.forEach { c ->
                            Row(
                                modifier = Modifier.fillMaxWidth().clickable {
                                    clientId = c.id; clientName = c.name; clientIco = c.ico; clientDic = c.dic ?: ""
                                    clientStreet = c.street; clientCity = c.city; clientZip = c.zip
                                    showClientPicker = false
                                }.padding(vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(c.name, fontWeight = FontWeight.SemiBold)
                                    Text(listOf(c.ico, "${c.zip} ${c.city}".trim()).filter { it.isNotBlank() }.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
                        }
                    }
                }
        },
        actions = {
            LiquidDialogActions(
                primaryLabel = strings.closeWord,
                onPrimary = { showClientPicker = false },
                backdrop = surfaceBackdrop,
            )
        },
    )
}

private fun ItemForm.thirdOrSelf(t: Triple<Double, Long, Long>): Long = t.third

@Composable
private fun CheckRow(label: String, ok: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(
            if (ok) Icons.Filled.CheckCircle else Icons.Filled.ErrorOutline,
            contentDescription = null,
            tint = if (ok) LocalAppColors.current.success else MaterialTheme.colorScheme.error,
            modifier = Modifier.size(18.dp),
        )
        Text(label, style = MaterialTheme.typography.bodyMedium)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DateField(label: String, value: LocalDate?, backdrop: com.kyant.backdrop.Backdrop, onChange: (LocalDate) -> Unit) {
    var open by remember { mutableStateOf(false) }
    var showYearPicker by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(
            modifier = Modifier.fillMaxWidth().border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(8.dp))
                .clickable { open = true }.padding(horizontal = 14.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val strings = xyz.mp3martin.defakto.domain.appStrings()
            Text(if (value == null) strings.pickDateLabel else CzFormat.date(value), modifier = Modifier.weight(1f))
            Icon(Icons.Filled.Description, contentDescription = strings.pickDateLabel, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
        }
    }
    // Defer the Material date-picker state and dialog until the field is tapped,
    // so no calendar model or dialog layers are created for untouched fields.
    if (open) {
    val state = rememberDatePickerState(
        initialSelectedDateMillis = (value ?: LocalDate.now()).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
    )
    LaunchedEffect(open) {
        if (open) {
            state.selectedDateMillis =
                (value ?: LocalDate.now()).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
            showYearPicker = false
        }
    }
    LiquidDialog(
        visible = true,
        backdrop = backdrop,
        onDismissRequest = { open = false },
        title = label,
        contentHorizontalPadding = 0.dp,
        content = {
            val pickerScale = (minOf(androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp - 48, 340).toFloat() / 360f).coerceAtMost(1f)
            val displayedMonth = java.time.YearMonth.from(
                Instant.ofEpochMilli(state.displayedMonthMillis).atZone(ZoneOffset.UTC)
            )
            val yearGridState = rememberLazyGridState(
                initialFirstVisibleItemIndex = ((displayedMonth.year - 1950) / 3 * 3 - 3).coerceIn(0, 147)
            )
            BackHandler(enabled = showYearPicker) { showYearPicker = false }
            Box(Modifier.animateContentSize(animationSpec = tween(220, easing = FastOutSlowInEasing))) {
                DatePicker(
                    state = state,
                    modifier = Modifier.scaleToFitWidth(),
                    colors = DatePickerDefaults.colors(containerColor = Color.Transparent),
                    title = null,
                    headline = null,
                )
                if (showYearPicker) {
                    // Opaque background only behind the year grid, below the
                    // built-in header row, so no calendar days bleed through.
                    Box(
                        Modifier.matchParentSize().padding(top = (112f * pickerScale).dp)
                            .background(Color(0xFF141923))
                    ) {
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(3),
                            state = yearGridState,
                            contentPadding = androidx.compose.foundation.layout.PaddingValues(8.dp),
                            modifier = Modifier.fillMaxSize(),
                        ) {
                            items((1950..2100).toList()) { year ->
                                val isDisplayedYear = year == displayedMonth.year
                                Box(
                                    modifier = Modifier.fillMaxWidth().height(48.dp).padding(4.dp)
                                        .clip(CircleShape)
                                        .background(if (isDisplayedYear) MaterialTheme.colorScheme.primary else Color.Transparent)
                                        .clickable {
                                            state.displayedMonthMillis =
                                                java.time.YearMonth.of(year, displayedMonth.monthValue)
                                                    .atDay(1).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
                                            showYearPicker = false
                                        },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        year.toString(),
                                        color = if (isDisplayedYear) MaterialTheme.colorScheme.onPrimary else Color.White,
                                        fontWeight = if (isDisplayedYear) FontWeight.Bold else FontWeight.Normal,
                                    )
                                }
                            }
                        }
                    }
                }
                // Invisible toggle over M3's month-year dropdown (64dp headline
                // row + 48dp month row at native scale), above the year grid,
                // so tapping it again closes the year picker.
                Box(
                    Modifier.align(Alignment.TopStart)
                        .padding(start = (12f * pickerScale).dp, top = (64f * pickerScale).dp)
                        .size(width = (155f * pickerScale).dp, height = (48f * pickerScale).dp)
                        .clickable { showYearPicker = !showYearPicker }
                )
            }
        },
        actions = {
            LiquidDialogActions(
                primaryLabel = "OK",
                onPrimary = {
                    state.selectedDateMillis?.let { ms ->
                        onChange(Instant.ofEpochMilli(ms).atZone(ZoneOffset.UTC).toLocalDate())
                    }
                    requestDismiss()
                },
                backdrop = surfaceBackdrop,
                secondaryLabel = xyz.mp3martin.defakto.domain.appStrings().cancelWord,
                onSecondary = { requestDismiss() },
            )
        },
    )
    }
}
@Composable
private fun InvoicePreview(
    settingsName: String,
    isVatPayer: Boolean,
    displayNumber: String,
    clientName: String,
    clientStreet: String,
    clientCity: String,
    clientZip: String,
    clientIco: String,
    clientDic: String,
    issueDate: LocalDate,
    dueDate: LocalDate?,
    isInvoice: Boolean,
    paymentMethod: String,
    iban: String,
    variableSymbol: String,
    items: List<Triple<String, Long, String>>,
    totalHalere: Long,
    showQr: Boolean,
    supplierDic: String = "",
    duzpDate: LocalDate? = null,
    vatRows: List<Pair<String, Long>> = emptyList(),
) {
    val strings = xyz.mp3martin.defakto.domain.appStrings()
    val qrPayload = remember(showQr, iban, totalHalere, variableSymbol, dueDate, displayNumber, strings.lang) {
        if (showQr) runCatching {
            val msg = if (strings.lang == "en") "Invoice $displayNumber" else "Faktura $displayNumber"
            Spayd.build(iban, totalHalere, variableSymbol, dueDate, msg)
        }.getOrNull() else null
    }
    val qrBitmap: Bitmap? = remember(qrPayload) {
        qrPayload?.let { payload ->
            runCatching {
                val m = QRCodeWriter().encode(payload, BarcodeFormat.QR_CODE, 220, 220)
                val bmp = Bitmap.createBitmap(220, 220, Bitmap.Config.ARGB_8888)
                for (x in 0 until 220) for (y in 0 until 220) bmp.setPixel(x, y, if (m[x, y]) AndroidColor.BLACK else AndroidColor.WHITE)
                bmp
            }.getOrNull()
        }
    }
    Box(
        modifier = Modifier.fillMaxWidth().aspectRatio(595f / 842f)
            .background(Color.White, RoundedCornerShape(6.dp))
            .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(6.dp))
            .padding(18.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(5.dp), modifier = Modifier.fillMaxSize()) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Column {
                    Text(
                        if (isInvoice) strings.previewInvoiceTitleFmt.format(displayNumber)
                        else strings.previewJobTitleFmt.format(displayNumber),
                        color = LocalAppColors.current.previewInk, fontSize = 15.sp, fontWeight = FontWeight.Bold,
                    )
                    if (isInvoice) Text(if (isVatPayer) strings.previewVatNote else strings.previewNonVatNote, color = LocalAppColors.current.previewMuted, fontSize = 8.sp)
                }
                Text(settingsName, color = LocalAppColors.current.previewAccent, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            }
            Box(Modifier.fillMaxWidth().height(2.dp).background(LocalAppColors.current.previewAccent))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.weight(1f).border(0.7.dp, LocalAppColors.current.previewBorder, RoundedCornerShape(6.dp)).padding(8.dp)) {
                    Text(strings.previewSupplier, color = LocalAppColors.current.previewMuted, fontSize = 7.sp)
                    Text(settingsName.ifBlank { "-" }, color = LocalAppColors.current.previewInk, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    if (isInvoice && isVatPayer && supplierDic.isNotBlank()) {
                        Text("DIČ: $supplierDic", color = LocalAppColors.current.previewInk, fontSize = 8.sp, fontWeight = FontWeight.Bold)
                    }
                }
                Column(modifier = Modifier.weight(1f).border(0.7.dp, LocalAppColors.current.previewBorder, RoundedCornerShape(6.dp)).padding(8.dp)) {
                    Text(strings.previewCustomer, color = LocalAppColors.current.previewMuted, fontSize = 7.sp)
                    Text(clientName.ifBlank { "-" }, color = LocalAppColors.current.previewInk, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    if (clientStreet.isNotBlank()) Text(clientStreet, color = LocalAppColors.current.previewInk, fontSize = 8.sp)
                    Text("${clientZip} ${clientCity}".trim(), color = LocalAppColors.current.previewInk, fontSize = 8.sp)
                    if (clientIco.isNotBlank()) Text("IČO: $clientIco", color = LocalAppColors.current.previewMuted, fontSize = 8.sp)
                    if (clientDic.isNotBlank()) Text("DIČ: $clientDic", color = LocalAppColors.current.previewMuted, fontSize = 8.sp)
                }
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Column {
                    Text(strings.previewIssuedFmt.format(CzFormat.date(issueDate)), color = LocalAppColors.current.previewInk, fontSize = 8.sp)
                    if (isInvoice && isVatPayer) Text(strings.previewDuzpFmt.format(CzFormat.date(duzpDate ?: issueDate)), color = LocalAppColors.current.previewInk, fontSize = 8.sp)
                    if (isInvoice && dueDate != null) Text(strings.previewDueFmt.format(CzFormat.date(dueDate)), color = LocalAppColors.current.previewInk, fontSize = 8.sp, fontWeight = FontWeight.Bold)
                    Text(if (paymentMethod == PaymentMethod.CASH.name) strings.payCash else strings.payBankTransfer, color = LocalAppColors.current.previewMuted, fontSize = 8.sp)
                    if (variableSymbol.isNotBlank()) Text("VS $variableSymbol", color = LocalAppColors.current.previewInk, fontSize = 8.sp)
                }
                if (showQr && qrBitmap != null) {
                    Image(bitmap = qrBitmap.asImageBitmap(), contentDescription = strings.previewQrLabel, modifier = Modifier.size(64.dp))
                }
            }
            Box(Modifier.fillMaxWidth().height(0.7.dp).background(LocalAppColors.current.previewInk))
            items.take(8).forEach { (desc, _, _) ->
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(desc.ifBlank { strings.previewItemPlaceholder }, color = LocalAppColors.current.previewInk, fontSize = 8.sp, modifier = Modifier.weight(1f))
                }
            }
            Spacer(Modifier.weight(1f))
            if (isInvoice && isVatPayer) {
                vatRows.forEach { (rowLabel, amount) ->
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(rowLabel, color = LocalAppColors.current.previewMuted, fontSize = 8.sp)
                        Text(CzFormat.czkMoneyWithSuffix(amount), color = LocalAppColors.current.previewInk, fontSize = 8.sp)
                    }
                }
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (showQr) {
                        Icon(Icons.Filled.QrCode2, contentDescription = null, tint = LocalAppColors.current.previewInk, modifier = Modifier.size(14.dp))
                        Text(strings.previewQrLabel, color = LocalAppColors.current.previewInk, fontSize = 8.sp, fontWeight = FontWeight.Bold)
                    }
                }
                Text(
                    if (isVatPayer) strings.previewTotalWithVatFmt.format(CzFormat.czkMoneyWithSuffix(totalHalere))
                    else strings.previewTotalToPayFmt.format(CzFormat.czkMoneyWithSuffix(totalHalere)),
                    color = LocalAppColors.current.previewAccent, fontSize = 11.sp, fontWeight = FontWeight.Bold,
                )
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(strings.previewIssuedInApp, color = LocalAppColors.current.previewMuted, fontSize = 7.sp)
                Text("${strings.previewPageWord} 1/1", color = LocalAppColors.current.previewMuted, fontSize = 7.sp)
            }
        }
    }
}

private data class RenderedPreview(val bitmap: android.graphics.Bitmap, val pageCount: Int)

@Composable
private fun RealInvoicePreview(
    settings: xyz.mp3martin.defakto.data.db.AppSettings?,
    entryId: String?,
    issuerName: String,
    isInvoice: Boolean,
    displayNumber: String,
    clientName: String,
    clientStreet: String,
    clientCity: String,
    clientZip: String,
    clientIco: String,
    clientDic: String,
    issueDate: LocalDate,
    duzpDate: LocalDate?,
    dueDate: LocalDate?,
    paymentMethod: String,
    variableSymbol: String,
    noteBefore: String,
    noteAfter: String,
    items: List<ItemForm>,
    isVatPayerNow: Boolean,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val density = androidx.compose.ui.platform.LocalDensity.current
    val strings = xyz.mp3martin.defakto.domain.appStrings()
    var bitmap by remember { mutableStateOf<Bitmap?>(null) }
    var rendering by remember { mutableStateOf(false) }
    var pageCount by remember { mutableStateOf(1) }
    var currentPage by remember { mutableStateOf(0) }
    var previewWidthPx by remember { mutableStateOf(720) }
    var highResBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var showFullscreen by remember { mutableStateOf(false) }
    val itemsSnapshot = items.joinToString(";") { "${it.description}|${it.quantity}|${it.unit}|${it.price}|${it.vatRate}" }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(595f / 842f)
            .clip(RoundedCornerShape(6.dp))
            .background(Color.White, RoundedCornerShape(6.dp))
            .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(6.dp))
            .clickable { showFullscreen = true },
    ) {
        val widthPx = with(density) { maxWidth.toPx().toInt().coerceAtLeast(240) }
        previewWidthPx = widthPx
        LaunchedEffect(
            widthPx, settings, entryId, issuerName, isInvoice, displayNumber, clientName, clientStreet, clientCity,
            clientZip, clientIco, clientDic, issueDate, duzpDate, dueDate, paymentMethod,
            variableSymbol, noteBefore, noteAfter, itemsSnapshot, isVatPayerNow,
        ) {
            kotlinx.coroutines.delay(280)
            rendering = true
            val result = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                renderInvoicePreviewBitmap(
                    context = context,
                    widthPx = widthPx,
                    settings = settings,
                    entryId = entryId,
                    issuerName = issuerName,
                    isInvoice = isInvoice,
                    displayNumber = displayNumber,
                    clientName = clientName,
                    clientStreet = clientStreet,
                    clientCity = clientCity,
                    clientZip = clientZip,
                    clientIco = clientIco,
                    clientDic = clientDic,
                    issueDate = issueDate,
                    duzpDate = duzpDate,
                    dueDate = dueDate,
                    paymentMethod = paymentMethod,
                    variableSymbol = variableSymbol,
                    noteBefore = noteBefore,
                    noteAfter = noteAfter,
                    items = items,
                    isVatPayerNow = isVatPayerNow,
                    pageIndex = 0,
                )
            }
            if (result != null) {
                bitmap = result.bitmap
                pageCount = result.pageCount
            }
            rendering = false
        }

        if (bitmap != null) {
            Image(
                bitmap = bitmap!!.asImageBitmap(),
                contentDescription = strings.previewTitle,
                modifier = Modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(6.dp)),
            )
        } else {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                if (rendering) CircularProgressIndicator(modifier = Modifier.size(28.dp))
                else Text(strings.previewTitle, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }

    if (showFullscreen) {
        var scale by remember { mutableStateOf(1f) }
        var offset by remember { mutableStateOf(Offset.Zero) }
        LaunchedEffect(showFullscreen) {
            scale = 1f
            offset = Offset.Zero
        }
        LaunchedEffect(showFullscreen, currentPage, previewWidthPx, settings, entryId, issuerName, isInvoice, displayNumber, clientName, clientStreet, clientCity, clientZip, clientIco, clientDic, issueDate, duzpDate, dueDate, paymentMethod, variableSymbol, noteBefore, noteAfter, itemsSnapshot, isVatPayerNow) {
            if (!showFullscreen) {
                highResBitmap?.recycle()
                highResBitmap = null
                return@LaunchedEffect
            }
            highResBitmap?.recycle()
            highResBitmap = null
            val targetWidth = (previewWidthPx * 2).coerceIn(1200, 2400)
            val result = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                renderInvoicePreviewBitmap(
                    context = context,
                    widthPx = targetWidth,
                    settings = settings,
                    entryId = entryId,
                    issuerName = issuerName,
                    isInvoice = isInvoice,
                    displayNumber = displayNumber,
                    clientName = clientName,
                    clientStreet = clientStreet,
                    clientCity = clientCity,
                    clientZip = clientZip,
                    clientIco = clientIco,
                    clientDic = clientDic,
                    issueDate = issueDate,
                    duzpDate = duzpDate,
                    dueDate = dueDate,
                    paymentMethod = paymentMethod,
                    variableSymbol = variableSymbol,
                    noteBefore = noteBefore,
                    noteAfter = noteAfter,
                    items = items,
                    isVatPayerNow = isVatPayerNow,
                    pageIndex = currentPage,
                )
            }
            if (result != null) {
                highResBitmap = result.bitmap
                pageCount = result.pageCount
            }
        }
        Dialog(
            onDismissRequest = { showFullscreen = false },
            properties = DialogProperties(usePlatformDefaultWidth = false),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black),
            ) {
                val displayBitmap = highResBitmap ?: bitmap
                if (displayBitmap != null) {
                    Image(
                        bitmap = displayBitmap.asImageBitmap(),
                        contentDescription = strings.previewTitle,
                        modifier = Modifier
                            .fillMaxSize()
                            .pointerInput(displayBitmap) {
                                val viewport = size
                                detectTransformGestures { _, pan, zoom, _ ->
                                    val newScale = (scale * zoom).coerceIn(1f, 4f)
                                    val maxX = (newScale - 1f) * viewport.width / 2f
                                    val maxY = (newScale - 1f) * viewport.height / 2f
                                    offset = if (newScale == 1f) Offset.Zero else Offset(
                                        (offset.x + pan.x).coerceIn(-maxX, maxX),
                                        (offset.y + pan.y).coerceIn(-maxY, maxY),
                                    )
                                    scale = newScale
                                }
                            }
                            .pointerInput(displayBitmap) {
                                detectTapGestures(
                                    onDoubleTap = {
                                        if (scale > 1f) {
                                            scale = 1f
                                            offset = Offset.Zero
                                        } else {
                                            scale = 2.5f
                                            offset = Offset.Zero
                                        }
                                    },
                                )
                            }
                            .graphicsLayer {
                                scaleX = scale
                                scaleY = scale
                                translationX = offset.x
                                translationY = offset.y
                            },
                    )
                } else {
                    CircularProgressIndicator(
                        color = Color.White,
                        modifier = Modifier.align(Alignment.Center),
                    )
                }
                IconButton(
                    onClick = { showFullscreen = false },
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(12.dp),
                ) {
                    Icon(Icons.Filled.Close, contentDescription = "Close", tint = Color.White)
                }
                if (pageCount > 1) {
                    Row(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconButton(
                            onClick = { if (currentPage > 0) currentPage-- },
                            enabled = currentPage > 0,
                        ) {
                            Icon(Icons.Filled.ChevronLeft, contentDescription = "Previous page", tint = Color.White)
                        }
                        Text("${currentPage + 1} / $pageCount", color = Color.White)
                        IconButton(
                            onClick = { if (currentPage < pageCount - 1) currentPage++ },
                            enabled = currentPage < pageCount - 1,
                        ) {
                            Icon(Icons.Filled.ChevronRight, contentDescription = "Next page", tint = Color.White)
                        }
                    }
                }
            }
        }
    }
}

private fun renderInvoicePreviewBitmap(
    context: android.content.Context,
    widthPx: Int,
    settings: xyz.mp3martin.defakto.data.db.AppSettings?,
    entryId: String?,
    issuerName: String,
    isInvoice: Boolean,
    displayNumber: String,
    clientName: String,
    clientStreet: String,
    clientCity: String,
    clientZip: String,
    clientIco: String,
    clientDic: String,
    issueDate: LocalDate,
    duzpDate: LocalDate?,
    dueDate: LocalDate?,
    paymentMethod: String,
    variableSymbol: String,
    noteBefore: String,
    noteAfter: String,
    items: List<ItemForm>,
    isVatPayerNow: Boolean,
    pageIndex: Int = 0,
): RenderedPreview? {
    val s = settings ?: return null
    val nowItems = items.mapIndexed { idx, form ->
        val qty = CzFormat.parseQuantity(form.quantity) ?: 0.0
        val price = CzFormat.parseMoneyToHalere(form.price) ?: 0L
        val line = kotlin.math.round(qty * price).toLong()
        InvoiceItem(
            id = form.id,
            position = idx,
            description = form.description.trim(),
            quantity = qty,
            unit = form.unit.trim(),
            unitPriceHalere = price,
            lineTotalHalere = line,
            vatRatePercent = if (isVatPayerNow) (form.vatRate.toIntOrNull()?.coerceIn(0, 100) ?: 0) else 0,
        )
    }.filter { it.description.isNotBlank() || it.lineTotalHalere > 0 }

    if (nowItems.isEmpty() && clientName.isBlank() && clientStreet.isBlank() && clientCity.isBlank()) return null

    val entry = Entry(
        kind = if (isInvoice) EntryKind.INVOICE.name else EntryKind.JOB.name,
        displayNumber = displayNumber,
        issuerName = issuerName.trim(),
        variableSymbol = variableSymbol,
        clientName = clientName,
        clientIco = clientIco,
        clientDic = clientDic.ifBlank { null },
        clientStreet = clientStreet,
        clientCity = clientCity,
        clientZip = clientZip,
        title = "",
        description = "",
        issueDate = issueDate,
        duzpDate = duzpDate,
        dueDate = dueDate,
        paymentMethod = paymentMethod,
        noteBeforeItems = noteBefore,
        noteAfterItems = noteAfter,
        totalHalere = 0L,
        supplierIssuerName = s.issuerName,
        supplierPdfLanguage = s.pdfLanguage,
    )

    val pdfBytes = try {
        xyz.mp3martin.defakto.data.pdf.InvoicePdfRenderer.render(
            xyz.mp3martin.defakto.data.pdf.InvoicePdfData(s, entry, nowItems)
        )
    } catch (e: Exception) {
        return null
    }

    val file = java.io.File(context.cacheDir, "invoice_preview.pdf")
    file.writeBytes(pdfBytes)
    val pfd = android.os.ParcelFileDescriptor.open(file, android.os.ParcelFileDescriptor.MODE_READ_ONLY)
    val renderer = android.graphics.pdf.PdfRenderer(pfd)
    if (renderer.pageCount == 0) {
        renderer.close()
        pfd.close()
        return null
    }
    val pageCount = renderer.pageCount
    if (pageIndex !in 0 until pageCount) { renderer.close(); pfd.close(); return null }
    val page = renderer.openPage(pageIndex)
    val scale = widthPx.toFloat() / page.width.toFloat()
    val height = (page.height * scale).toInt().coerceAtLeast(1)
    val bitmap = Bitmap.createBitmap(widthPx, height, Bitmap.Config.ARGB_8888)
    val canvas = android.graphics.Canvas(bitmap)
    canvas.drawColor(android.graphics.Color.WHITE)
    page.render(bitmap, null, null, android.graphics.pdf.PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
    page.close()
    renderer.close()
    pfd.close()
    return RenderedPreview(bitmap, pageCount)
}

