package xyz.mp3martin.defakto.data.pdf

import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.ui.graphics.toArgb
import xyz.mp3martin.defakto.ui.theme.BorderLight
import xyz.mp3martin.defakto.ui.theme.Ink900
import xyz.mp3martin.defakto.ui.theme.MutedLight
import xyz.mp3martin.defakto.ui.theme.PdfAccent
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import xyz.mp3martin.defakto.data.db.AppSettings
import xyz.mp3martin.defakto.data.db.Entry
import xyz.mp3martin.defakto.data.db.InvoiceItem
import xyz.mp3martin.defakto.data.db.toSupplierSettings
import xyz.mp3martin.defakto.data.db.PaymentMethod
import xyz.mp3martin.defakto.domain.CzechIban
import xyz.mp3martin.defakto.domain.CzFormat
import xyz.mp3martin.defakto.domain.Spayd
import xyz.mp3martin.defakto.domain.shouldRenderPaymentQr
import java.io.File

/** Data needed to render an invoice PDF. */
data class InvoicePdfData(
    val settings: AppSettings,
    val entry: Entry,
    val items: List<InvoiceItem>,
)

/** PDF document labels, selected by AppSettings.pdfLanguage (default "cs"). */
private data class PdfLabels(
    val invoiceTitleFmt: String, val jobTitleFmt: String, val continuationFmt: String,
    val vatNote: String, val nonVatNote: String,
    val supplier: String, val customer: String,
    val bankAccount: String, val iban: String, val swift: String,
    val variableSymbol: String, val constantSymbol: String, val paymentMethod: String,
    val bankTransfer: String, val cash: String,
    val issueDate: String, val duzp: String, val dueDate: String,
    val description: String, val quantity: String, val unit: String, val pricePerUnit: String, val total: String,
    val qrLabel: String, val totalToPay: String, val totalWithVat: String,
    val baseLabel: String, val vatLabelFmt: String,
    val issuedByFmt: String, val issuedInApp: String, val pageWord: String,
) {
    companion object {
        fun forLanguage(lang: String?): PdfLabels = if (lang == "en") EN else CS

        val CS = PdfLabels(
            invoiceTitleFmt = "FAKTURA č. %s", jobTitleFmt = "ZAKÁZKA %s", continuationFmt = "FAKTURA č. %s (pokračování)",
            vatNote = "Plátce DPH", nonVatNote = "Dodavatel není plátcem DPH",
            supplier = "DODAVATEL", customer = "ODBĚRATEL",
            bankAccount = "Bankovní účet", iban = "IBAN", swift = "SWIFT",
            variableSymbol = "Variabilní symbol", constantSymbol = "Konstantní symbol", paymentMethod = "Způsob úhrady",
            bankTransfer = "Bankovním převodem", cash = "Hotově",
            issueDate = "Datum vystavení", duzp = "DUZP", dueDate = "Datum splatnosti",
            description = "POPIS", quantity = "MNOŽSTVÍ", unit = "MJ", pricePerUnit = "CENA/MJ (Kč)", total = "CELKEM (Kč)",
            qrLabel = "QR platba", totalToPay = "Celkem k úhradě", totalWithVat = "Celkem s DPH",
            baseLabel = "Základ daně", vatLabelFmt = "DPH %d %%",
            issuedByFmt = "Vystavil: %s", issuedInApp = "Vystaveno v aplikaci Defakto", pageWord = "Strana",
        )

        val EN = PdfLabels(
            invoiceTitleFmt = "INVOICE No. %s", jobTitleFmt = "JOB %s", continuationFmt = "INVOICE No. %s (continued)",
            vatNote = "VAT payer", nonVatNote = "Supplier is not a VAT payer",
            supplier = "SUPPLIER", customer = "CLIENT",
            bankAccount = "Bank account", iban = "IBAN", swift = "SWIFT",
            variableSymbol = "Variable symbol", constantSymbol = "Constant symbol", paymentMethod = "Payment method",
            bankTransfer = "Bank transfer", cash = "Cash",
            issueDate = "Issue date", duzp = "DUZP", dueDate = "Due date",
            description = "DESCRIPTION", quantity = "QUANTITY", unit = "UNIT", pricePerUnit = "PRICE/UNIT (CZK)", total = "TOTAL (CZK)",
            qrLabel = "QR Platba", totalToPay = "Total to pay", totalWithVat = "Total incl. VAT",
            baseLabel = "Tax base", vatLabelFmt = "VAT %d %%",
            issuedByFmt = "Issued by: %s", issuedInApp = "Issued in the Defakto app", pageWord = "Page",
        )
    }
}

internal fun invoiceTitleText(
    isInvoice: Boolean,
    isVatPayer: Boolean,
    displayNumber: String,
    english: Boolean,
    continuation: Boolean = false,
): String {
    if (!isInvoice) {
        val base = if (english) "JOB $displayNumber" else "ZAKÁZKA $displayNumber"
        return if (continuation) "$base (continued)" else base
    }
    return if (english) {
        when {
            continuation -> "INVOICE${if (isVatPayer) " – TAX DOCUMENT" else ""} No. $displayNumber (continued)"
            isVatPayer -> "INVOICE – TAX DOCUMENT No. $displayNumber"
            else -> "INVOICE No. $displayNumber"
        }
    } else {
        when {
            continuation -> "FAKTURA${if (isVatPayer) " – DAŇOVÝ DOKLAD" else ""} č. $displayNumber (pokračování)"
            isVatPayer -> "FAKTURA – DAŇOVÝ DOKLAD č. $displayNumber"
            else -> "FAKTURA č. $displayNumber"
        }
    }
}

internal fun resolveIssuerName(
    entryIssuerName: String,
    entrySupplierName: String,
    supplierIssuerName: String,
    resolvedSupplierName: String,
    legacySettingsIssuerName: String,
): String {
    val explicit = entryIssuerName.trim()
    if (explicit.isNotEmpty()) return explicit
    val snapshot = supplierIssuerName.trim()
    if (snapshot.isNotEmpty()) return snapshot
    if (entrySupplierName.isBlank()) {
        val legacy = legacySettingsIssuerName.trim()
        if (legacy.isNotEmpty()) return legacy
    }
    return resolvedSupplierName.trim()
}

/** Word wrap with a character-break fallback for unspaced words; never truncates. */
internal fun wrapPdfText(
    text: String,
    maxWidth: Float,
    measure: (String) -> Float,
): List<String> {
    if (text.isBlank() || maxWidth <= 0f) return emptyList()
    val lines = mutableListOf<String>()
    for (paragraph in text.split("\n")) {
        val words = paragraph.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (words.isEmpty()) continue
        var current = ""
        fun flush() {
            if (current.isNotEmpty()) {
                lines.add(current)
                current = ""
            }
        }
        for (word in words) {
            var rest = word
            while (rest.isNotEmpty()) {
                val candidate = if (current.isEmpty()) rest else "$current $rest"
                if (measure(candidate) <= maxWidth) {
                    current = candidate
                    rest = ""
                } else if (current.isNotEmpty()) {
                    flush()
                } else {
                    var cut = rest.length
                    while (cut > 1 && measure(rest.substring(0, cut)) > maxWidth) cut--
                    if (cut <= 0) cut = 1
                    lines.add(rest.substring(0, cut))
                    rest = rest.substring(cut)
                }
            }
        }
        flush()
    }
    return lines
}

/** Pure geometry helpers for the invoice item table (Android-free, testable). */
internal fun invoiceItemTextBlockHeight(
    lineCount: Int,
    ascent: Float,
    descent: Float,
    lineStep: Float = 15f,
): Float = (lineCount.coerceAtLeast(1) - 1) * lineStep + (descent - ascent)

internal fun invoiceItemRowHeight(
    lineCount: Int,
    ascent: Float,
    descent: Float,
    lineStep: Float = 15f,
    padding: Float = 6f,
): Float = invoiceItemTextBlockHeight(lineCount, ascent, descent, lineStep) + 2f * padding

internal fun invoiceItemFirstBaselineOffset(ascent: Float, padding: Float = 6f): Float = padding - ascent

internal fun invoiceItemDividerOffset(
    lineCount: Int,
    ascent: Float,
    descent: Float,
    lineStep: Float = 15f,
    padding: Float = 6f,
): Float = invoiceItemRowHeight(lineCount, ascent, descent, lineStep, padding)

/**
 * Native A4 (595 x 842 pt) invoice renderer.
 * Palette: PDF accent #BD5A09 (brand-shifted amber, dark enough for paper and
 * grayscale printing), dark text #111827, muted #6B7280, borders #E5E7EB.
 */
object InvoicePdfRenderer {

    const val PAGE_W = 595
    const val PAGE_H = 842
    private const val MARGIN = 48f
    private val ACCENT = PdfAccent.toArgb()
    private val DARK = Ink900.toArgb()
    private val MUTED = MutedLight.toArgb()
    private val BORDER = BorderLight.toArgb()
    private val WHITE = Color.WHITE

    private fun paint(size: Float, color: Int, bold: Boolean = false, align: Paint.Align = Paint.Align.LEFT): Paint =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = size
            this.color = color
            typeface = Typeface.create(Typeface.SANS_SERIF, if (bold) Typeface.BOLD else Typeface.NORMAL)
            textAlign = align
            letterSpacing = 0f
            textScaleX = 1f
            isSubpixelText = true
            isLinearText = true
            hinting = Paint.HINTING_OFF
            isFakeBoldText = false
        }

    private fun wrap(paint: Paint, text: String, maxWidth: Float): List<String> =
        wrapPdfText(text, maxWidth) { candidate -> paint.measureText(candidate) }

    private fun qrBitmap(payload: String, sizePx: Int = 440): Bitmap? = runCatching {
        val matrix = QRCodeWriter().encode(payload, BarcodeFormat.QR_CODE, sizePx, sizePx)
        val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        for (x in 0 until sizePx) {
            for (y in 0 until sizePx) {
                bmp.setPixel(x, y, if (matrix[x, y]) Color.BLACK else Color.WHITE)
            }
        }
        bmp
    }.getOrNull()

    fun render(data: InvoicePdfData): ByteArray {
        val doc = PdfDocument()
        val pageInfo = PdfDocument.PageInfo.Builder(PAGE_W, PAGE_H, 1).create()
        // Supplier snapshot taken at save time wins so re-renders stay identical
        // forever; legacy entries without a snapshot fall back to current settings.
        val supplier = data.entry.toSupplierSettings(data.settings)
        val vatBreakdown = xyz.mp3martin.defakto.domain.VatCalculator.breakdown(
            data.items.map { it.lineTotalHalere to it.vatRatePercent },
            supplier.isVatPayer,
        )
        val totalHalere = when {
            supplier.isVatPayer -> vatBreakdown.grossHalere
            data.entry.totalHalere != 0L -> data.entry.totalHalere
            else -> data.items.sumOf { it.lineTotalHalere }
        }
        val showQr = shouldRenderPaymentQr(
            isInvoice = data.entry.isInvoice,
            isBankTransfer = data.entry.paymentMethod == PaymentMethod.BANK_TRANSFER.name,
            iban = supplier.iban,
            totalHalere = totalHalere,
        )
        val labels = PdfLabels.forLanguage(data.entry.supplierPdfLanguage.ifBlank { data.settings.pdfLanguage })

        // --- pagination (row height + note heights estimated with the real paints) ---
        val rowPaint = paint(11f, DARK)
        val bodyMetrics = rowPaint.fontMetrics
        val rowPadding = 6f
        fun rowHeight(item: InvoiceItem): Float {
            val lines = maxOf(1, wrap(rowPaint, item.description, 230f).size)
            return invoiceItemRowHeight(lines, bodyMetrics.ascent, bodyMetrics.descent, 15f, rowPadding)
        }
        val chunks = mutableListOf<List<InvoiceItem>>()
        run {
            var current = mutableListOf<InvoiceItem>()
            var used = 0f
            var first = true
            fun capacity(): Float = if (first) 235f else 540f
            for (item in data.items) {
                val h = rowHeight(item)
                if (current.isNotEmpty() && used + h > capacity()) {
                    chunks.add(current); current = mutableListOf(); used = 0f; first = false
                }
                current.add(item); used += h
            }
            if (current.isNotEmpty() || chunks.isEmpty()) chunks.add(current)
        }
        val totalPages = chunks.size

        chunks.forEachIndexed { pageIndex, items ->
            val page = doc.startPage(pageInfo)
            val canvas = page.canvas
            val isFirst = pageIndex == 0
            val isLast = pageIndex == totalPages - 1
            var y: Float
            var contentBottom: Float = 0f

            // subtle page frame + brand top bar, like the Frame Pro proposal
            val framePaint = Paint().apply {
                color = BORDER
                style = Paint.Style.STROKE
                strokeWidth = 0.8f
            }
            canvas.drawRect(RectF(26f, 26f, PAGE_W - 26f, PAGE_H - 26f), framePaint)
            if (isFirst) {
                val topBarPaint = Paint().apply { color = ACCENT; style = Paint.Style.FILL }
                canvas.drawRect(RectF(26f, 26f, 78f, 31f), topBarPaint)
            }

            // ---------- header ----------
            if (isFirst) {
                val english = labels == PdfLabels.EN
                val title = invoiceTitleText(
                    isInvoice = data.entry.isInvoice,
                    isVatPayer = supplier.isVatPayer,
                    displayNumber = data.entry.displayNumber,
                    english = english,
                )
                val titlePaint = paint(19f, DARK, bold = true)
                val titleWidth = titlePaint.measureText(title)
                canvas.drawText(title, MARGIN, 72f, titlePaint)
                canvas.drawText(
                    if (supplier.isVatPayer) labels.vatNote else labels.nonVatNote,
                    MARGIN, 90f, paint(8.4f, MUTED),
                )
                val namePaint = paint(10.8f, DARK, bold = true, align = Paint.Align.RIGHT)
                val nameMaxWidth = ((PAGE_W - MARGIN) - (MARGIN + titleWidth + 12f)).coerceAtLeast(60f)
                val nameLines = wrap(namePaint, supplier.name, nameMaxWidth)
                val nameFirstBaseline = 64f
                val nameLineStep = 13f
                nameLines.forEachIndexed { index, line ->
                    canvas.drawText(line, PAGE_W - MARGIN, nameFirstBaseline + index * nameLineStep, namePaint)
                }
                val noteBottom = 90f + 6f
                val nameBottom = if (nameLines.isEmpty()) 64f else nameFirstBaseline + (nameLines.size - 1) * nameLineStep + 5f
                val dividerY = maxOf(101f, noteBottom + 5f, nameBottom + 7f)
                val line = Paint().apply { color = ACCENT; strokeWidth = 1.8f }
                canvas.drawLine(MARGIN, dividerY, PAGE_W - MARGIN, dividerY, line)
                y = dividerY + 23f
            } else {
                val continuation = invoiceTitleText(
                    isInvoice = data.entry.isInvoice,
                    isVatPayer = supplier.isVatPayer,
                    displayNumber = data.entry.displayNumber,
                    english = labels == PdfLabels.EN,
                    continuation = true,
                )
                canvas.drawText(continuation, MARGIN, 56f, paint(13f, DARK, bold = true))
                val line = Paint().apply { color = ACCENT; strokeWidth = 2f }
                canvas.drawLine(MARGIN, 68f, PAGE_W - MARGIN, 68f, line)
                contentBottom = 68f
                y = 84f
            }

            // ---------- party columns + metadata strip (first page only) ----------
            if (isFirst) {
                fun drawWrapped(x: Float, baseline: Float, text: String, p: Paint, maxWidth: Float, lineStep: Float): Float {
                    val lines = wrap(p, text, maxWidth)
                    lines.forEachIndexed { index, line ->
                        canvas.drawText(line, x, baseline + index * lineStep, p)
                    }
                    return baseline + maxOf(1, lines.size) * lineStep
                }

                val supplierStart = y
                val supplierColWidth = 238f
                var ly = supplierStart
                canvas.drawText(labels.supplier, MARGIN, ly, paint(8f, MUTED, bold = true)); ly += 16f
                if (supplier.name.isNotBlank()) {
                    ly = drawWrapped(MARGIN, ly, supplier.name, paint(10.5f, DARK, bold = true), supplierColWidth, 14f)
                } else {
                    ly += 14f
                }
                if (supplier.street.isNotBlank()) {
                    ly = drawWrapped(MARGIN, ly, supplier.street, paint(10.5f, DARK), supplierColWidth, 13f)
                }
                val supplierCityLine = "${supplier.zip} ${supplier.city}".trim()
                if (supplierCityLine.isNotBlank()) {
                    ly = drawWrapped(MARGIN, ly, supplierCityLine, paint(10.5f, DARK), supplierColWidth, 13f)
                } else if (supplier.street.isNotBlank()) {
                    ly += 13f
                }
                if (supplier.ico.isNotBlank()) {
                    val icoPaint = paint(9f, MUTED)
                    canvas.drawText("IČO: ", MARGIN, ly, icoPaint)
                    val icoW = icoPaint.measureText("IČO: ")
                    canvas.drawText(supplier.ico, MARGIN + icoW, ly, paint(10.5f, DARK)); ly += 13f
                }
                if (supplier.isVatPayer && !supplier.dic.isNullOrBlank()) {
                    val dicPaint = paint(9f, MUTED)
                    canvas.drawText("DIČ: ", MARGIN, ly, dicPaint)
                    val dicW = dicPaint.measureText("DIČ: ")
                    canvas.drawText(supplier.dic.orEmpty(), MARGIN + dicW, ly, paint(10.5f, DARK, bold = true)); ly += 13f
                }
                if (supplier.email.isNotBlank()) {
                    ly = drawWrapped(MARGIN, ly, supplier.email, paint(10.5f, DARK), supplierColWidth, 13f)
                }
                if (supplier.phone.isNotBlank()) {
                    ly = drawWrapped(MARGIN, ly, CzFormat.phone(supplier.phone), paint(10.5f, DARK), supplierColWidth, 13f)
                }
                if (supplier.registerNote.isNotBlank()) {
                    ly += 4f
                    ly = drawWrapped(MARGIN, ly, supplier.registerNote, paint(8.5f, MUTED), supplierColWidth, 11f)
                }
                val supplierBottom = ly

                val clientX = 321f
                val clientColWidth = 226f
                var ry = supplierStart
                canvas.drawText(labels.customer, clientX, ry, paint(8f, MUTED, bold = true)); ry += 16f
                if (data.entry.clientName.isNotBlank()) {
                    ry = drawWrapped(clientX, ry, data.entry.clientName, paint(10.5f, DARK, bold = true), clientColWidth, 14f)
                } else {
                    ry += 14f
                }
                if (data.entry.clientStreet.isNotBlank()) {
                    ry = drawWrapped(clientX, ry, data.entry.clientStreet, paint(10.5f, DARK), clientColWidth, 13f)
                }
                val clientCityLine = "${data.entry.clientZip} ${data.entry.clientCity}".trim()
                if (clientCityLine.isNotBlank()) {
                    ry = drawWrapped(clientX, ry, clientCityLine, paint(10.5f, DARK), clientColWidth, 13f)
                } else if (data.entry.clientStreet.isNotBlank()) {
                    ry += 13f
                }
                if (data.entry.clientIco.isNotBlank()) {
                    val icoPaint = paint(9f, MUTED)
                    canvas.drawText("IČO: ", clientX, ry, icoPaint)
                    val icoW = icoPaint.measureText("IČO: ")
                    canvas.drawText(data.entry.clientIco, clientX + icoW, ry, paint(10.5f, DARK)); ry += 13f
                }
                if (!data.entry.clientDic.isNullOrBlank()) {
                    val dicPaint = paint(9f, MUTED)
                    canvas.drawText("DIČ: ", clientX, ry, dicPaint)
                    val dicW = dicPaint.measureText("DIČ: ")
                    canvas.drawText(data.entry.clientDic, clientX + dicW, ry, paint(10.5f, DARK)); ry += 13f
                }
                val clientBottom = ry
                val partyBottom = maxOf(supplierBottom, clientBottom)
                val dividerPaint = Paint().apply { color = BORDER; strokeWidth = 0.7f }
                canvas.drawLine(303f, supplierStart, 303f, partyBottom, dividerPaint)

                val compactPadding = if (partyBottom > 180f) 16f else 24f
                var my = partyBottom + compactPadding
                val firstMetaRowY = my + 18f
                val metaRowStep = 12.5f
                val metaValueOffset = 96f
                var leftMetaRow = 0
                var rightMetaRow = 0
                fun leftMetaY(): Float = firstMetaRowY + leftMetaRow * metaRowStep
                fun rightMetaY(): Float = firstMetaRowY + rightMetaRow * metaRowStep

                fun metaLabel(x: Float, yl: Float, text: String) {
                    val labelPaint = paint(6.6f, MUTED, bold = true).apply {
                        letterSpacing = 0.09f
                    }
                    canvas.drawText(text.uppercase(), x, yl, labelPaint)
                }

                fun metaValue(x: Float, yl: Float, text: String, bold: Boolean = false) {
                    canvas.drawText(text, x, yl, paint(8.1f, DARK, bold = bold))
                }

                if (supplier.bankAccount.isNotBlank()) {
                    metaLabel(MARGIN, leftMetaY(), labels.bankAccount)
                    metaValue(MARGIN + metaValueOffset, leftMetaY(), supplier.bankAccount, bold = true)
                    leftMetaRow++
                }
                if (supplier.iban.isNotBlank()) {
                    metaLabel(MARGIN, leftMetaY(), labels.iban)
                    metaValue(MARGIN + metaValueOffset, leftMetaY(), CzechIban.formatIban(supplier.iban))
                    leftMetaRow++
                }
                if (supplier.swift.isNotBlank()) {
                    metaLabel(MARGIN, leftMetaY(), labels.swift)
                    metaValue(MARGIN + metaValueOffset, leftMetaY(), supplier.swift)
                    leftMetaRow++
                }
                if (data.entry.isInvoice) {
                    metaLabel(MARGIN, leftMetaY(), labels.variableSymbol)
                    metaValue(MARGIN + metaValueOffset, leftMetaY(), data.entry.variableSymbol, bold = true)
                    leftMetaRow++
                }
                metaLabel(MARGIN, leftMetaY(), labels.constantSymbol)
                metaValue(MARGIN + metaValueOffset, leftMetaY(), data.entry.supplierConstantSymbol.ifBlank { data.settings.constantSymbol })
                leftMetaRow++
                metaLabel(MARGIN, leftMetaY(), labels.paymentMethod)
                metaValue(MARGIN + metaValueOffset, leftMetaY(), if (data.entry.paymentMethod == PaymentMethod.CASH.name) labels.cash else labels.bankTransfer)
                leftMetaRow++

                metaLabel(341f, rightMetaY(), labels.issueDate)
                metaValue(341f + metaValueOffset, rightMetaY(), CzFormat.date(data.entry.issueDate))
                rightMetaRow++
                if (supplier.isVatPayer) {
                    metaLabel(341f, rightMetaY(), labels.duzp)
                    metaValue(341f + metaValueOffset, rightMetaY(), CzFormat.date(data.entry.duzpDate ?: data.entry.issueDate))
                    rightMetaRow++
                }
                if (data.entry.dueDate != null) {
                    metaLabel(341f, rightMetaY(), labels.dueDate)
                    metaValue(341f + metaValueOffset, rightMetaY(), CzFormat.date(data.entry.dueDate), bold = true)
                    rightMetaRow++
                }

                y = firstMetaRowY + maxOf(leftMetaRow, rightMetaRow) * metaRowStep + 18f
                val lastMetaRow = maxOf(leftMetaRow, rightMetaRow)
                val lastMetaBaseline = if (lastMetaRow > 0) firstMetaRowY + (lastMetaRow - 1) * metaRowStep else firstMetaRowY
                contentBottom = lastMetaBaseline + paint(8.1f, DARK).fontMetrics.descent
                if (isFirst && data.entry.noteBeforeItems.isBlank()) {
                    contentBottom += 20f
                }
            }

            // ---------- notes before items ----------
            if (isFirst && data.entry.noteBeforeItems.isNotBlank()) {
                val p = paint(10.5f, DARK)
                for (l in wrap(p, data.entry.noteBeforeItems, PAGE_W - 2 * MARGIN)) {
                    canvas.drawText(l, MARGIN, y, p); y += 14f
                }
                contentBottom = (y - 14f) + p.fontMetrics.descent
                y += 6f
            }

            // ---------- items table ----------
            val headerPaint = paint(9f, MUTED)
            val headerMetrics = headerPaint.fontMetrics
            val rule = Paint().apply { color = DARK; strokeWidth = 1f }
            val lightRule = Paint().apply { color = BORDER; strokeWidth = 0.7f }
            val colQtyX = MARGIN + 250f
            val colUnitX = MARGIN + 330f
            val colPriceX = MARGIN + 382f
            val rightEdge = PAGE_W - MARGIN
            val headerPadding = 8f
            val rowPadding = 6f
            val headerBaseline = contentBottom - headerMetrics.ascent + headerPadding
            val ruleY = headerBaseline + headerMetrics.descent + headerPadding
            canvas.drawText(labels.description, MARGIN, headerBaseline, headerPaint)
            canvas.drawText(labels.quantity, colQtyX + 40f, headerBaseline, paint(9f, MUTED, align = Paint.Align.RIGHT))
            canvas.drawText(labels.unit, colUnitX + 20f, headerBaseline, paint(9f, MUTED, align = Paint.Align.CENTER))
            canvas.drawText(labels.pricePerUnit, colPriceX + 45f, headerBaseline, paint(9f, MUTED, align = Paint.Align.RIGHT))
            canvas.drawText(labels.total, rightEdge, headerBaseline, paint(9f, MUTED, align = Paint.Align.RIGHT))
            canvas.drawLine(MARGIN, ruleY, rightEdge, ruleY, rule)

            val bodyPaint = paint(11f, DARK)
            val bodyMetrics = bodyPaint.fontMetrics
            val rightP = paint(11f, DARK, align = Paint.Align.RIGHT)
            val centerP = paint(11f, DARK, align = Paint.Align.CENTER)
            y = ruleY + invoiceItemFirstBaselineOffset(bodyMetrics.ascent, rowPadding)
            for (item in items) {
                val descLines = wrap(bodyPaint, item.description, 230f).ifEmpty { listOf("") }
                val lineCount = descLines.size
                val startY = y
                descLines.forEachIndexed { idx, l ->
                    canvas.drawText(l, MARGIN, startY + idx * 15f, bodyPaint)
                }
                canvas.drawText(CzFormat.quantity(item.quantity), colQtyX + 40f, startY, rightP)
                if (item.unit.isNotBlank()) canvas.drawText(item.unit, colUnitX + 20f, startY, centerP)
                canvas.drawText(CzFormat.czkMoney(item.unitPriceHalere), colPriceX + 45f, startY, rightP)
                canvas.drawText(CzFormat.czkMoney(item.lineTotalHalere), rightEdge, startY, rightP)
                val dividerY = startY + (lineCount - 1) * 15f + bodyMetrics.descent + rowPadding
                canvas.drawLine(MARGIN, dividerY, rightEdge, dividerY, lightRule)
                y = dividerY + rowPadding - bodyMetrics.ascent
            }
            if (items.isNotEmpty()) y = y - (rowPadding - bodyMetrics.ascent) + 12f

            // ---------- notes after items (last page) ----------
            if (isLast && data.entry.noteAfterItems.isNotBlank()) {
                val p = paint(10.5f, DARK)
                y += 4f
                for (l in wrap(p, data.entry.noteAfterItems, PAGE_W - 2 * MARGIN)) {
                    canvas.drawText(l, MARGIN, y, p); y += 14f
                }
            }

            // ---------- bottom block (last page) ----------
            if (isLast) {
                y += 18f
                val qrSize = 92f
                if (showQr) {
                    val payload = runCatching {
                        Spayd.build(
                            iban = supplier.iban,
                            amountHalere = totalHalere,
                            variableSymbol = data.entry.variableSymbol,
                            dueDate = data.entry.dueDate,
                            message = if (labels == PdfLabels.EN) "Invoice ${data.entry.displayNumber}" else "Faktura ${data.entry.displayNumber}",
                            constantSymbol = data.entry.supplierConstantSymbol.ifBlank { data.settings.constantSymbol },
                        )
                    }.getOrNull()
                    val bmp = payload?.let { qrBitmap(it) }
                    if (bmp != null) {
                        canvas.drawBitmap(bmp, null, RectF(MARGIN, y, MARGIN + qrSize, y + qrSize), Paint(Paint.FILTER_BITMAP_FLAG))
                        val tx = MARGIN + qrSize + 14f
                        canvas.drawText(labels.qrLabel, tx, y + 20f, paint(10.3f, ACCENT, bold = true))
                        canvas.drawText(CzFormat.czkMoneyWithSuffix(totalHalere), tx, y + 35f, paint(9.4f, MUTED))
                        if (data.entry.variableSymbol.isNotBlank()) {
                            canvas.drawText("VS ${data.entry.variableSymbol}", tx, y + 49f, paint(9f, MUTED))
                        }
                    }
                }
                val totalLabelY = y + 12f
                val totalLineY = y + 22f
                val totalAmountY = y + 55f
                val issuedY = y + 83f
                val totalLabel = if (supplier.isVatPayer) labels.totalWithVat else labels.totalToPay
                canvas.drawText(totalLabel.uppercase(), 330f, totalLabelY, paint(7.6f, ACCENT))
                val totalRule = Paint().apply { color = ACCENT; strokeWidth = 1.15f }
                canvas.drawLine(330f, totalLineY, rightEdge, totalLineY, totalRule)
                canvas.drawText(
                    CzFormat.czkMoneyWithSuffix(totalHalere), rightEdge, totalAmountY,
                    paint(20f, DARK, bold = true, align = Paint.Align.RIGHT),
                )
                val issuerName = resolveIssuerName(
                    entryIssuerName = data.entry.issuerName,
                    entrySupplierName = data.entry.supplierName,
                    supplierIssuerName = data.entry.supplierIssuerName,
                    resolvedSupplierName = supplier.name,
                    legacySettingsIssuerName = data.settings.issuerName,
                )
                canvas.drawText(
                    labels.issuedByFmt.format(issuerName), rightEdge, issuedY,
                    paint(8.2f, MUTED, align = Paint.Align.RIGHT),
                )
            }

            // ---------- footer ----------
            val footerRule = Paint().apply { color = BORDER; strokeWidth = 0.7f }
            canvas.drawLine(MARGIN, PAGE_H - 56f, PAGE_W - MARGIN, PAGE_H - 56f, footerRule)
            canvas.drawText(labels.issuedInApp, MARGIN, PAGE_H - 38f, paint(9f, MUTED))
            canvas.drawText(
                "${labels.pageWord} ${pageIndex + 1}/$totalPages", PAGE_W - MARGIN, PAGE_H - 38f,
                paint(9f, MUTED, align = Paint.Align.RIGHT),
            )

            doc.finishPage(page)
        }
        return doc.writeToBytes()
    }

    private fun upperOffset(showQr: Boolean): Float = if (showQr) 18f else 40f

    private fun drawRoundedBox(canvas: android.graphics.Canvas, x: Float, y: Float, w: Float, h: Float) {
        val p = Paint().apply {
            color = WHITE
            style = Paint.Style.FILL
        }
        val stroke = Paint().apply {
            color = BORDER
            style = Paint.Style.STROKE
            strokeWidth = 1f
        }
        val path = Path().apply {
            addRoundRect(RectF(x, y, x + w, y + h), 6f, 6f, Path.Direction.CW)
        }
        canvas.drawPath(path, p)
        canvas.drawPath(path, stroke)
    }
}

private fun PdfDocument.writeToBytes(): ByteArray {
    val out = java.io.ByteArrayOutputStream()
    writeTo(out)
    return out.toByteArray()
}
