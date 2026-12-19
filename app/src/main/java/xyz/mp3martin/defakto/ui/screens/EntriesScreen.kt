package xyz.mp3martin.defakto.ui.screens

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.automirrored.filled.InsertDriveFile
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Print
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import kotlinx.coroutines.launch
import xyz.mp3martin.defakto.data.db.Entry
import xyz.mp3martin.defakto.data.remote.DriveFile
import xyz.mp3martin.defakto.domain.CzFormat
import xyz.mp3martin.defakto.ui.AppViewModel
import xyz.mp3martin.defakto.ui.theme.Emerald
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import xyz.mp3martin.defakto.ui.components.liquid.LiquidBottomSheet
import xyz.mp3martin.defakto.ui.components.liquid.LiquidButton
import xyz.mp3martin.defakto.ui.components.liquid.LiquidChip
import xyz.mp3martin.defakto.ui.components.liquid.LiquidDialog
import xyz.mp3martin.defakto.ui.components.liquid.LiquidDialogActions
import xyz.mp3martin.defakto.ui.theme.LocalAppColors
import java.io.File
import java.time.LocalDate

enum class EntryFilter {
    ALL, UNPAID, OVERDUE, PAID, JOBS
}

@Composable
fun EntriesScreen(
    vm: AppViewModel,
    searchSignal: Int = 0,
    contentPadding: androidx.compose.foundation.layout.PaddingValues = androidx.compose.foundation.layout.PaddingValues(0.dp),
    onCreateInvoice: () -> Unit = {},
    onEntrySelected: (Entry) -> Unit = {},
) {
    val strings = xyz.mp3martin.defakto.domain.appStrings()
    val entries by vm.entries.collectAsState()
    var query by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf(EntryFilter.ALL) }
    var today by remember { mutableStateOf(LocalDate.now()) }
    LaunchedEffect(Unit) {
        while (true) {
            kotlinx.coroutines.delay(60_000)
            today = LocalDate.now()
        }
    }

    val filtered = remember(entries, query, filter, today) {
        entries.filter { e ->
            val matchesFilter = when (filter) {
                EntryFilter.ALL -> true
                EntryFilter.UNPAID -> e.isInvoice && !e.isPaid
                EntryFilter.OVERDUE -> e.isInvoice && !e.isPaid && e.dueDate != null && e.dueDate.isBefore(today)
                EntryFilter.PAID -> e.isInvoice && e.isPaid
                EntryFilter.JOBS -> !e.isInvoice
            }
            val q = query.trim()
            val matchesQuery = q.isEmpty() || e.clientName.contains(q, true) || e.displayNumber.contains(q, true) ||
                e.title.contains(q, true) || e.description.contains(q, true) || e.clientIco.contains(q)
            matchesFilter && matchesQuery
        }
    }

    val entriesBackdropBackground = MaterialTheme.colorScheme.background
    val entriesBackdrop = rememberLayerBackdrop {
        drawRect(entriesBackdropBackground)
        drawContent()
    }
    val unpaidSum = filtered.filter { it.isInvoice && !it.isPaid }.sumOf { it.totalHalere }
    val paidSum = filtered.filter { it.isInvoice && it.isPaid }.sumOf { it.totalHalere }

    Column(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp + contentPadding.calculateTopPadding(), bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text(strings.entriesSearchHint) },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = "Hledat") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                EntryFilter.entries.forEach { f ->
                    LiquidChip(
                        selected = filter == f,
                        onClick = { filter = f },
                        label = when (f) {
                            EntryFilter.ALL -> strings.filterAll
                            EntryFilter.UNPAID -> strings.filterUnpaid
                            EntryFilter.OVERDUE -> strings.filterOverdue
                            EntryFilter.PAID -> strings.filterPaid
                            EntryFilter.JOBS -> strings.filterJobs
                        },
                        backdrop = entriesBackdrop,
                    )
                }
            }
        }

        LazyColumn(
            modifier = Modifier.weight(1f).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            // At least 24.dp beyond the Scaffold bottom inset so the last row clears the bar.
            contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 24.dp + contentPadding.calculateBottomPadding()),
        ) {
            if (filtered.isEmpty()) {
                item {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 48.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(Icons.AutoMirrored.Filled.InsertDriveFile, contentDescription = null, modifier = Modifier.size(48.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (entries.isEmpty()) {
                            Text(strings.entriesEmptyTitle, fontWeight = FontWeight.Bold)
                            Text(
                                strings.entriesEmptyText,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            LiquidButton(
                                onClick = onCreateInvoice,
                                backdrop = entriesBackdrop,
                                tint = MaterialTheme.colorScheme.primary,
                            ) { Text(strings.entriesEmptyCta, color = MaterialTheme.colorScheme.onPrimary) }
                        } else {
                            Text(strings.entriesNoMatch, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
            items(filtered, key = { it.id }) { entry ->
                EntryRow(entry, today) { onEntrySelected(entry) }
            }
        }

        // Pinned bottom summary bar
        Row(
            modifier = Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceVariant).padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 12.dp + contentPadding.calculateBottomPadding()),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column {
                Text("Σ ${strings.statusUnpaid.lowercase()}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(CzFormat.czkWhole(unpaidSum), fontWeight = FontWeight.Bold, color = LocalAppColors.current.warning)
            }
            Column(horizontalAlignment = Alignment.End) {
                Text("Σ ${strings.statusPaid.lowercase()}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(CzFormat.czkWhole(paidSum), fontWeight = FontWeight.Bold, color = LocalAppColors.current.success)
            }
        }
    }

}

@Composable
private fun EntryRow(entry: Entry, today: LocalDate, onClick: () -> Unit) {
    val strings = xyz.mp3martin.defakto.domain.appStrings()
    val overdue = entry.isInvoice && !entry.isPaid && entry.dueDate != null && entry.dueDate.isBefore(today)
    Row(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surface)
            .clickable { onClick() }
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(entry.displayNumber, fontWeight = FontWeight.Bold)
                StatusChip(entry, overdue)
            }
            Text(
                listOf(entry.clientName, entry.title).filter { it.isNotBlank() }.joinToString(" · ").ifBlank { strings.noClient },
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium,
            )
            val textMeasurer = rememberTextMeasurer()
            val issuedDate = CzFormat.dateNbsp(entry.issueDate)
            val dueDate = entry.dueDate?.let { CzFormat.dateNbsp(it) }
            val singleLineText = if (dueDate != null)
                strings.entryIssuedDueFmt.format(issuedDate, dueDate)
            else strings.entryIssuedFmt.format(issuedDate)
            val twoLineText = if (dueDate != null)
                "${strings.entryIssuedFmt.format(issuedDate)}\n${strings.entryDueFmt.format(dueDate)}"
            else singleLineText
            val bodySmall = MaterialTheme.typography.bodySmall
            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                val maxWidthPx = with(LocalDensity.current) { maxWidth.toPx() }
                val fitsOneLine = dueDate == null || textMeasurer.measure(
                    text = singleLineText,
                    style = bodySmall,
                    softWrap = false,
                ).size.width <= maxWidthPx.toInt()
                Text(
                    text = if (fitsOneLine) singleLineText else twoLineText,
                    style = bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = if (fitsOneLine) 1 else 2,
                )
            }
        }
        Text(CzFormat.czkWhole(entry.totalHalere), fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun StatusChip(entry: Entry, overdue: Boolean) {
    val strings = xyz.mp3martin.defakto.domain.appStrings()
    val (label, color) = when {
        !entry.isInvoice -> strings.statusJob to MaterialTheme.colorScheme.onSurfaceVariant
        entry.isPaid -> strings.statusPaid to LocalAppColors.current.success
        overdue -> strings.statusOverdue to MaterialTheme.colorScheme.error
        else -> strings.statusUnpaid to LocalAppColors.current.warning
    }
    Row(
        modifier = Modifier.clip(RoundedCornerShape(50)).background(color.copy(alpha = 0.16f)).padding(horizontal = 8.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (entry.isInvoice && entry.isPaid) {
            Icon(
                Icons.Rounded.Check,
                contentDescription = null,
                tint = color,
                modifier = Modifier.size(14.dp),
            )
        }
        Text(label, color = color, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
    }
}

@Composable
fun EntryDetailSheet(
    vm: AppViewModel,
    entryParam: Entry,
    dialogBackdrop: com.kyant.backdrop.Backdrop,
    onDismiss: () -> Unit,
    onEdit: () -> Unit,
    visible: Boolean = true,
) {
    val context = LocalContext.current
    val strings = xyz.mp3martin.defakto.domain.appStrings()
    val scope = rememberCoroutineScope()
    // Keep the tapped row's data fresh while the sheet is open.
    val liveEntries by vm.entries.collectAsState()
    val entry = liveEntries.firstOrNull { it.id == entryParam.id } ?: entryParam
    val files by vm.subfolderFiles.collectAsState()
    val filesLoading by vm.subfolderLoading.collectAsState()
    var confirmDelete by remember { mutableStateOf(false) }
    var deleteExtras by remember { mutableStateOf<List<DriveFile>>(emptyList()) }
    var checkingDelete by remember { mutableStateOf(false) }
    var confirmCancelPaid by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }

    LaunchedEffect(entry.id, entry.driveSubfolderId) { vm.loadSubfolderFiles(entry) }

    LiquidBottomSheet(
        visible = visible,
        backdrop = dialogBackdrop,
        onDismissRequest = onDismiss,
    ) { sheetScope ->
        val surfaceBackdrop = sheetScope.surfaceBackdrop
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(entry.displayNumber, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                StatusChip(entry, entry.isInvoice && !entry.isPaid && entry.dueDate != null && entry.dueDate.isBefore(LocalDate.now()))
            }
            Text(entry.clientName.ifBlank { strings.noClient }, style = MaterialTheme.typography.titleMedium)
            if (entry.title.isNotBlank()) Text(entry.title, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (entry.description.isNotBlank()) Text(entry.description, color = MaterialTheme.colorScheme.onSurfaceVariant)
            HorizontalDivider()
            DetailRow(strings.detailFieldIssued, CzFormat.date(entry.issueDate))
            entry.dueDate?.let { DetailRow(strings.detailFieldDue, CzFormat.date(it)) }
            if (entry.isPaid) DetailRow(strings.detailFieldPaid, CzFormat.date(entry.paidDate))
            DetailRow(strings.detailFieldPayment, if (entry.paymentMethod == "CASH") strings.payCash else strings.payBankTransfer)
            DetailRow(strings.detailFieldTotal, CzFormat.czkMoneyWithSuffix(entry.totalHalere))
            if (entry.clientIco.isNotBlank()) DetailRow(strings.detailFieldClientIco, entry.clientIco)
            if (!entry.clientDic.isNullOrBlank()) DetailRow(strings.detailFieldClientDic, entry.clientDic)

            val folderId = entry.driveSubfolderId
            if (folderId != null) {
                HorizontalDivider()

                // Compact Drive folder row: open the folder or attach a file.
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Filled.FolderOpen, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
                    Text(strings.driveFolderRow, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    if (filesLoading) {
                        CircularProgressIndicator(Modifier.size(16.dp))
                    } else {
                        IconButton(onClick = {
                            try {
                                openDriveFolder(context, folderId)
                            } catch (e: Exception) {
                                android.util.Log.e("DefaktoDrive", "Could not open Drive folder: ${e.message}", e)
                            }
                        }) {
                            Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = strings.openFolderDesc, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
                        }
                    }
                }
                if (!filesLoading && files.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        files.forEach { f ->
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(Icons.AutoMirrored.Filled.InsertDriveFile, contentDescription = null, modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(f.name, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                                f.size?.let { Text(formatSize(it), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                            }
                        }
                    }
                }
            }

            HorizontalDivider()

            if (entry.isInvoice) {
                Column(
                    modifier = Modifier.fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.05f))
                        .border(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f), RoundedCornerShape(18.dp))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                Text(
                    strings.pdfSectionLabel,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        LiquidButton(
                            onClick = {
                                if (busy) return@LiquidButton
                                busy = true
                                scope.launch {
                                    runCatching { vm.materializePdf(entry) }
                                        .onSuccess { file -> openPdf(context, file, view = true, chooserTitle = strings.pdfChooserTitle) }
                                        .onFailure { vm.showMessage(strings.msgPdfFailed.format(it.message)) }
                                    busy = false
                                }
                            },
                            backdrop = surfaceBackdrop,
                            modifier = Modifier.weight(1f),
                            tint = if (entry.isPaid) MaterialTheme.colorScheme.primary.copy(alpha = if (busy) 0.5f else 0.88f) else Color.Unspecified,
                        ) {
                            ActionButtonContent(
                                icon = Icons.Rounded.Visibility,
                                label = strings.viewShort,
                                contentColor = if (entry.isPaid) MaterialTheme.colorScheme.onPrimary else Color.White,
                            )
                        }
                        LiquidButton(
                            onClick = {
                                if (busy) return@LiquidButton
                                busy = true
                                scope.launch {
                                    runCatching { vm.materializePdf(entry) }
                                        .onSuccess { file -> sharePdf(context, file, strings.sharePdf) }
                                        .onFailure { vm.showMessage(strings.msgPdfFailed.format(it.message)) }
                                    busy = false
                                }
                            },
                            backdrop = surfaceBackdrop,
                            modifier = Modifier.weight(1f),
                        ) {
                            ActionButtonContent(
                                icon = Icons.Rounded.Share,
                                label = strings.shareShort,
                                contentColor = Color.White,
                            )
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        LiquidButton(
                            onClick = {
                                if (busy) return@LiquidButton
                                busy = true
                                scope.launch {
                                    runCatching {
                                        val file = vm.materializePdf(entry)
                                        savePdfToDownloads(context, file)
                                    }
                                        .onSuccess { savedName -> vm.showMessage(strings.msgPdfDownloaded.format(savedName)) }
                                        .onFailure { vm.showMessage(strings.msgPdfFailed.format(it.message)) }
                                    busy = false
                                }
                            },
                            backdrop = surfaceBackdrop,
                            modifier = Modifier.weight(1f),
                        ) {
                            ActionButtonContent(
                                icon = Icons.Rounded.Download,
                                label = strings.downloadShort,
                                contentColor = Color.White,
                            )
                        }
                        LiquidButton(
                            onClick = {
                                if (busy) return@LiquidButton
                                busy = true
                                scope.launch {
                                    runCatching {
                                        val file = vm.materializePdf(entry)
                                        printPdf(context, file)
                                    }
                                        .onFailure { vm.showMessage(strings.msgPdfFailed.format(it.message)) }
                                    busy = false
                                }
                            },
                            backdrop = surfaceBackdrop,
                            modifier = Modifier.weight(1f),
                        ) {
                            ActionButtonContent(
                                icon = Icons.Rounded.Print,
                                label = strings.printShort,
                                contentColor = Color.White,
                            )
                        }
                    }
                }
                }
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    LiquidButton(
                        onClick = { vm.promoteJob(entry) },
                        backdrop = surfaceBackdrop,
                        modifier = Modifier.weight(1f),
                        tint = MaterialTheme.colorScheme.primary,
                    ) { Text(strings.promoteToInvoice, color = MaterialTheme.colorScheme.onPrimary) }
                }
            }

            val editLabel = strings.editEntry
            val paidLabel = if (entry.isPaid) strings.unmarkPaid else strings.markPaid
            Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    LiquidButton(
                        onClick = onEdit,
                        backdrop = surfaceBackdrop,
                        modifier = Modifier.weight(1f),
                    ) {
                        ActionButtonContent(icon = Icons.Filled.Edit, label = editLabel)
                    }
                    LiquidButton(
                        onClick = {
                            if (checkingDelete) return@LiquidButton
                            checkingDelete = true
                            scope.launch {
                                val pdfId = entry.drivePdfFileId
                                val pdfName = "${entry.displayNumber}.pdf"
                                val extras = if (entry.driveSubfolderId == null) emptyList() else {
                                    vm.fetchSubfolderFiles(entry).filter { f ->
                                        !(f.id == pdfId || f.name == pdfName)
                                    }
                                }
                                deleteExtras = extras
                                checkingDelete = false
                                confirmDelete = true
                            }
                        },
                        backdrop = surfaceBackdrop,
                        modifier = Modifier.weight(1f),
                        surfaceColor = MaterialTheme.colorScheme.error.copy(alpha = 0.14f),
                        borderColor = MaterialTheme.colorScheme.error.copy(alpha = 0.45f),
                        contentColor = MaterialTheme.colorScheme.error,
                    ) {
                        ActionButtonContent(
                            icon = Icons.Filled.Delete,
                            label = strings.deleteWord,
                            contentColor = MaterialTheme.colorScheme.error,
                        )
                    }
                }
                if (entry.isInvoice) {
                    val markPaidPrimary = !entry.isPaid
                    LiquidButton(
                        onClick = { if (entry.isPaid) confirmCancelPaid = true else vm.markPaid(entry, true) },
                        backdrop = surfaceBackdrop,
                        modifier = Modifier.fillMaxWidth(),
                        tint = if (markPaidPrimary) MaterialTheme.colorScheme.primary else Color.Unspecified,
                    ) {
                        val contentTint = if (markPaidPrimary) MaterialTheme.colorScheme.onPrimary else Color.White
                        if (entry.isPaid) {
                            Icon(Icons.Rounded.Close, contentDescription = null, tint = contentTint)
                        } else {
                            Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = contentTint)
                        }
                        Text(" $paidLabel", color = contentTint, maxLines = 1, softWrap = false)
                    }
                }
            }
            Box(Modifier.size(8.dp))
        }
    }

    val deletingWithFiles = deleteExtras.isNotEmpty()
    LiquidDialog(
        visible = confirmDelete,
        backdrop = dialogBackdrop,
        onDismissRequest = { confirmDelete = false },
        title = if (deletingWithFiles) strings.deleteWithFilesTitle else strings.deleteConfirmTitleSimple,
        content = {
            if (deletingWithFiles) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        strings.deleteWithFilesText,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Column(
                        modifier = Modifier.fillMaxWidth().heightIn(max = 140.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
                            .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                            .verticalScroll(rememberScrollState())
                            .padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        deleteExtras.forEach { f ->
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(Icons.AutoMirrored.Filled.InsertDriveFile, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(16.dp))
                                Text(f.name, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                                f.size?.let {
                                    Text(formatSize(it), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
            } else {
                Text(
                    strings.deleteConfirmTextSimpleFmt.format(entry.displayNumber),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        actions = {
            if (deletingWithFiles) {
                LiquidDialogActions(
                    primaryLabel = strings.deleteAll,
                    onPrimary = {
                        confirmDelete = false
                        vm.deleteEntry(entry) { onDismiss() }
                    },
                    backdrop = surfaceBackdrop,
                    secondaryLabel = strings.backWord,
                    onSecondary = { confirmDelete = false },
                    primaryTint = MaterialTheme.colorScheme.error,
                    primaryContentColor = MaterialTheme.colorScheme.onError,
                )
            } else {
                LiquidDialogActions(
                    primaryLabel = strings.deleteWord,
                    onPrimary = {
                        confirmDelete = false
                        vm.deleteEntry(entry) { onDismiss() }
                    },
                    backdrop = surfaceBackdrop,
                    secondaryLabel = strings.backWord,
                    onSecondary = { confirmDelete = false },
                )
            }
        },
    )

    LiquidDialog(
        visible = confirmCancelPaid,
        backdrop = dialogBackdrop,
        onDismissRequest = { confirmCancelPaid = false },
        title = strings.cancelPaidTitle,
        content = {
            Text(
                strings.cancelPaidText,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
        actions = {
            LiquidDialogActions(
                primaryLabel = strings.unmarkPaid,
                onPrimary = {
                    confirmCancelPaid = false
                    vm.markPaid(entry, false)
                },
                backdrop = surfaceBackdrop,
                secondaryLabel = strings.backWord,
                onSecondary = { confirmCancelPaid = false },
            )
        },
    )
}

@Composable
private fun DetailRow(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, fontWeight = FontWeight.SemiBold)
    }
}

private fun formatSize(bytes: Long): String = when {
    bytes < 1024 -> "$bytes B"
    bytes < 1024 * 1024 -> "${bytes / 1024} kB"
    else -> String.format("%.1f MB", bytes / (1024.0 * 1024.0))
}

private fun openDriveFolder(context: Context, folderId: String) {
    val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://drive.google.com/drive/folders/$folderId"))
    context.startActivity(intent)
}

/** Copies a materialized PDF into the public Downloads folder. Returns the saved file name. */
@Composable
private fun ActionButtonContent(
    icon: ImageVector,
    label: String,
    contentColor: Color? = null,
) {
    val color = contentColor ?: LocalContentColor.current
    Icon(imageVector = icon, contentDescription = null, tint = color)
    Text(" $label", color = color, maxLines = 1, softWrap = false)
}

private fun savePdfToDownloads(context: Context, file: File): String {
    val name = file.name
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, name)
            put(MediaStore.Downloads.MIME_TYPE, "application/pdf")
            put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
        }
        val uri = context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            ?: error("Downloads insert failed")
        context.contentResolver.openOutputStream(uri)?.use { out -> file.inputStream().copyTo(out) }
            ?: error("Downloads write failed")
    } else {
        val dir = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
            ?: error("Downloads folder unavailable")
        file.copyTo(File(dir, name), overwrite = true)
    }
    return name
}

fun openPdf(context: Context, file: File, view: Boolean = true, chooserTitle: String = "PDF") {
    val uri = FileProvider.getUriForFile(context, "xyz.mp3martin.defakto.fileprovider", file)
    val intent = Intent(if (view) Intent.ACTION_VIEW else Intent.ACTION_SEND).apply {
        setDataAndType(uri, "application/pdf")
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        if (!view) putExtra(Intent.EXTRA_STREAM, uri)
    }
    context.startActivity(Intent.createChooser(intent, chooserTitle))
}

fun sharePdf(context: Context, file: File, chooserTitle: String = "Share PDF") {
    val uri = FileProvider.getUriForFile(context, "xyz.mp3martin.defakto.fileprovider", file)
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "application/pdf"
        putExtra(Intent.EXTRA_STREAM, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(Intent.createChooser(intent, chooserTitle))
}

fun shareFile(context: Context, file: File, mime: String, chooserTitle: String) {
    val uri = FileProvider.getUriForFile(context, "xyz.mp3martin.defakto.fileprovider", file)
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = mime
        putExtra(Intent.EXTRA_STREAM, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(Intent.createChooser(intent, chooserTitle))
}

private fun printPdf(context: android.content.Context, file: java.io.File) {
    val printManager = context.getSystemService(android.content.Context.PRINT_SERVICE) as? android.print.PrintManager
        ?: return
    val jobName = file.nameWithoutExtension.ifBlank { "invoice" }
    val adapter = object : android.print.PrintDocumentAdapter() {
        override fun onLayout(
            oldAttributes: android.print.PrintAttributes?,
            newAttributes: android.print.PrintAttributes?,
            cancellationSignal: android.os.CancellationSignal?,
            callback: LayoutResultCallback?,
            extras: android.os.Bundle?,
        ) {
            if (cancellationSignal?.isCanceled == true) {
                callback?.onLayoutCancelled()
                return
            }
            val info = android.print.PrintDocumentInfo.Builder(jobName)
                .setContentType(android.print.PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
                .setPageCount(android.print.PrintDocumentInfo.PAGE_COUNT_UNKNOWN)
                .build()
            callback?.onLayoutFinished(info, true)
        }

        override fun onWrite(
            pages: Array<android.print.PageRange>?,
            destination: android.os.ParcelFileDescriptor?,
            cancellationSignal: android.os.CancellationSignal?,
            callback: WriteResultCallback?,
        ) {
            try {
                if (destination == null) {
                    callback?.onWriteFailed("No print destination")
                    return
                }
                java.io.FileInputStream(file).use { input ->
                    android.os.ParcelFileDescriptor.AutoCloseOutputStream(destination).use { output ->
                        input.copyTo(output)
                    }
                }
                callback?.onWriteFinished(arrayOf(android.print.PageRange.ALL_PAGES))
            } catch (e: Exception) {
                callback?.onWriteFailed(e.message)
            }
        }
    }
    printManager.print(jobName, adapter, android.print.PrintAttributes.Builder().build())
}
