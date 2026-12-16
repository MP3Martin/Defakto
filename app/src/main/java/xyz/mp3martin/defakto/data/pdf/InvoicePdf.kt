package xyz.mp3martin.defakto.data.pdf

import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.ui.graphics.toArgb
import xyz.mp3martin.defakto.ui.theme.Accent
import xyz.mp3martin.defakto.ui.theme.BorderLight
import xyz.mp3martin.defakto.ui.theme.Ink900
import xyz.mp3martin.defakto.ui.theme.MutedLight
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
            description = "POPIS", quantity = "MNOŽSTVÍ", unit = "MJ", pricePerUnit = "CENA/MJ", total = "CELKEM",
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
            description = "DESCRIPTION", quantity = "QUANTITY", unit = "UNIT", pricePerUnit = "PRICE/UNIT", total = "TOTAL",
            qrLabel = "QR Platba", totalToPay = "Total to pay", totalWithVat = "Total incl. VAT",
            baseLabel = "Tax base", vatLabelFmt = "VAT %d %%",
            issuedByFmt = "Issued by: %s", issuedInApp = "Issued in the Defakto app", pageWord = "Page",
        )
    }
}

/**
 * Native A4 (595 x 842 pt) invoice renderer matching the reference layout:
 * terracotta accent #B45309, dark text #111827, muted #6B7280, borders #E5E7EB.
 */
object InvoicePdfRenderer {

    const val PAGE_W = 595
    const val PAGE_H = 842
    private const val MARGIN = 48f
    private val ACCENT = Accent.toArgb()
    private val DARK = Ink900.toArgb()
    private val MUTED = MutedLight.toArgb()
    private val BORDER = BorderLight.toArgb()
    private val WHITE = Color.WHITE

    private fun paint(size: Float, color: Int, bold: Boolean = false, align: Paint.Align = Paint.Align.LEFT): Paint =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = size
            this.color = color
            typeface = if (bold) Typeface.create(Typeface.DEFAULT, Typeface.BOLD) else Typeface.DEFAULT
            textAlign = align
        }

    private fun wrap(paint: Paint, text: String, maxWidth: Float): List<String> {
        if (text.isBlank()) return emptyList()
        val lines = mutableListOf<String>()
        for (paragraph in text.split("\n")) {
            var current = ""
            for (word in paragraph.split(" ")) {
                val tentative = if (current.isEmpty()) word else "$current $word"
                if (paint.measureText(tentative) <= maxWidth || current.isEmpty()) {
                    current = tentative
                } else {
                    lines.add(current)
                    current = word
                }
            }
            if (current.isNotEmpty()) lines.add(current)
        }
        return lines
    }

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
        fun rowHeight(item: InvoiceItem): Float =
            maxOf(1, wrap(rowPaint, item.description, 230f).size) * 15f + 6f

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

            // ---------- header ----------
            if (isFirst) {
                canvas.drawText(
                    if (data.entry.isInvoice) labels.invoiceTitleFmt.format(data.entry.displayNumber)
                    else labels.jobTitleFmt.format(data.entry.displayNumber),
                    MARGIN, 72f, paint(20f, DARK, bold = true),
                )
                canvas.drawText(
                    if (supplier.isVatPayer) labels.vatNote else labels.nonVatNote,
                    MARGIN, 94f, paint(10f, MUTED),
                )
                val namePaint = paint(12f, ACCENT, bold = true, align = Paint.Align.RIGHT)
                canvas.drawText(supplier.name, PAGE_W - MARGIN, 68f, namePaint)
                val line = Paint().apply { color = ACCENT; strokeWidth = 2.5f }
                canvas.drawLine(MARGIN, 108f, PAGE_W - MARGIN, 108f, line)
                y = 124f
            } else {
                canvas.drawText(labels.continuationFmt.format(data.entry.displayNumber), MARGIN, 56f, paint(13f, DARK, bold = true))
                val line = Paint().apply { color = ACCENT; strokeWidth = 2f }
                canvas.drawLine(MARGIN, 68f, PAGE_W - MARGIN, 68f, line)
                y = 84f
            }

            // ---------- two rounded boxes (first page only) ----------
            if (isFirst) {
                val boxW = 242f
                val label = paint(9f, MUTED)
                val bold = paint(12f, DARK, bold = true)
                val normal = paint(11f, DARK)
                val mutedSmall = paint(10f, MUTED)
                // Box height follows the actual content so nothing spills over the border.
                val showSupplierDic = supplier.isVatPayer && !supplier.dic.isNullOrBlank()
                val noteLines = if (supplier.registerNote.isNotBlank())
                    wrap(mutedSmall, supplier.registerNote, boxW - 28f).size else 0
                val supplierLines = 2 + (if (supplier.street.isNotBlank()) 1 else 0) + 1 +
                    (if (supplier.ico.isNotBlank()) 1 else 0) +
                    (if (showSupplierDic) 1 else 0) + noteLines +
                    (if (supplier.email.isNotBlank()) 1 else 0) +
                    (if (supplier.phone.isNotBlank()) 1 else 0)
                val clientLines = 2 + (if (data.entry.clientStreet.isNotBlank()) 1 else 0) + 1 +
                    (if (data.entry.clientIco.isNotBlank()) 1 else 0) +
                    (if (!data.entry.clientDic.isNullOrBlank()) 1 else 0)
                val boxH = 36f + maxOf(supplierLines, clientLines) * 15.5f
                drawRoundedBox(canvas, MARGIN, y, boxW, boxH)
                drawRoundedBox(canvas, MARGIN + boxW + 15f, y, boxW, boxH)

                var ly = y + 22f
                canvas.drawText(labels.supplier, MARGIN + 14f, ly, label); ly += 18f
                canvas.drawText(supplier.name, MARGIN + 14f, ly, bold); ly += 16f
                if (supplier.street.isNotBlank()) { canvas.drawText(supplier.street, MARGIN + 14f, ly, normal); ly += 15f }
                canvas.drawText("${supplier.zip} ${supplier.city}".trim(), MARGIN + 14f, ly, normal); ly += 15f
                if (supplier.ico.isNotBlank()) {
                    canvas.drawText("IČO: ", MARGIN + 14f, ly, mutedSmall)
                    val icoW = mutedSmall.measureText("IČO: ")
                    canvas.drawText(supplier.ico, MARGIN + 14f + icoW, ly, normal); ly += 15f
                }
                if (showSupplierDic) {
                    canvas.drawText("DIČ: ", MARGIN + 14f, ly, mutedSmall)
                    val dicW = mutedSmall.measureText("DIČ: ")
                    canvas.drawText(supplier.dic.orEmpty(), MARGIN + 14f + dicW, ly, bold); ly += 15f
                }
                if (supplier.registerNote.isNotBlank()) {
                    for (lineText in wrap(mutedSmall, supplier.registerNote, boxW - 28f)) {
                        canvas.drawText(lineText, MARGIN + 14f, ly, mutedSmall); ly += 13f
                    }
                }
                if (supplier.email.isNotBlank()) { canvas.drawText(supplier.email, MARGIN + 14f, ly, normal); ly += 15f }
                if (supplier.phone.isNotBlank()) canvas.drawText(supplier.phone, MARGIN + 14f, ly, normal)

                var ry = y + 22f
                val rx = MARGIN + boxW + 15f + 14f
                canvas.drawText(labels.customer, rx, ry, label); ry += 18f
                canvas.drawText(data.entry.clientName, rx, ry, bold); ry += 16f
                if (data.entry.clientStreet.isNotBlank()) { canvas.drawText(data.entry.clientStreet, rx, ry, normal); ry += 15f }
                canvas.drawText("${data.entry.clientZip} ${data.entry.clientCity}".trim(), rx, ry, normal); ry += 15f
                if (data.entry.clientIco.isNotBlank()) {
                    canvas.drawText("IČO: ", rx, ry, mutedSmall)
                    val icoW = mutedSmall.measureText("IČO: ")
                    canvas.drawText(data.entry.clientIco, rx + icoW, ry, normal); ry += 15f
                }
                if (!data.entry.clientDic.isNullOrBlank()) {
                    canvas.drawText("DIČ: ", rx, ry, mutedSmall)
                    val dicW = mutedSmall.measureText("DIČ: ")
                    canvas.drawText(data.entry.clientDic, rx + dicW, ry, normal)
                }
                y += boxH + 18f

                // ---------- payment & date metadata ----------
                val mLabel = paint(11f, MUTED)
                val mValue = paint(11f, DARK)
                val mValueBold = paint(11f, DARK, bold = true)
                val leftX = MARGIN
                val midX = MARGIN + 124f
                val rightX = MARGIN + 342f
                val rightValX = MARGIN + 442f
                var my = y
                fun metaRow(label: String, value: String, bold: Boolean = false) {
                    canvas.drawText(label, leftX, my, mLabel)
                    canvas.drawText(value, midX, my, if (bold) mValueBold else mValue)
                    my += 16f
                }
                if (supplier.bankAccount.isNotBlank()) metaRow(labels.bankAccount, supplier.bankAccount, bold = true)
                if (supplier.iban.isNotBlank()) metaRow(labels.iban, CzechIban.formatIban(supplier.iban))
                if (supplier.swift.isNotBlank()) metaRow(labels.swift, supplier.swift)
                if (data.entry.isInvoice) metaRow(labels.variableSymbol, data.entry.variableSymbol, bold = true)
                metaRow(labels.constantSymbol, data.entry.supplierConstantSymbol.ifBlank { data.settings.constantSymbol })
                metaRow(
                    labels.paymentMethod,
                    if (data.entry.paymentMethod == PaymentMethod.CASH.name) labels.cash else labels.bankTransfer,
                )
                var dy = y
                canvas.drawText(labels.issueDate, rightX, dy, mLabel)
                canvas.drawText(CzFormat.date(data.entry.issueDate), rightValX, dy, mValue); dy += 16f
                if (supplier.isVatPayer) {
                    canvas.drawText(labels.duzp, rightX, dy, mLabel)
                    canvas.drawText(CzFormat.date(data.entry.duzpDate ?: data.entry.issueDate), rightValX, dy, mValue); dy += 16f
                }
                if (data.entry.dueDate != null) {
                    canvas.drawText(labels.dueDate, rightX, dy, mLabel)
                    canvas.drawText(CzFormat.date(data.entry.dueDate), rightValX, dy, mValueBold); dy += 16f
                }
                y = maxOf(my, dy) + 18f
            }

            // ---------- notes before items ----------
            if (isFirst && data.entry.noteBeforeItems.isNotBlank()) {
                val p = paint(10.5f, DARK)
                for (l in wrap(p, data.entry.noteBeforeItems, PAGE_W - 2 * MARGIN)) {
                    canvas.drawText(l, MARGIN, y, p); y += 14f
                }
                y += 6f
            }

            // ---------- items table ----------
            val headerPaint = paint(9f, MUTED)
            val rule = Paint().apply { color = DARK; strokeWidth = 1f }
            val lightRule = Paint().apply { color = BORDER; strokeWidth = 0.7f }
            val colQtyX = MARGIN + 250f
            val colUnitX = MARGIN + 330f
            val colPriceX = MARGIN + 390f
            val rightEdge = PAGE_W - MARGIN
            canvas.drawText(labels.description, MARGIN, y, headerPaint)
            canvas.drawText(labels.quantity, colQtyX + 40f, y, paint(9f, MUTED, align = Paint.Align.RIGHT))
            canvas.drawText(labels.unit, colUnitX + 20f, y, paint(9f, MUTED, align = Paint.Align.CENTER))
            canvas.drawText(labels.pricePerUnit, colPriceX + 45f, y, paint(9f, MUTED, align = Paint.Align.RIGHT))
            canvas.drawText(labels.total, rightEdge, y, paint(9f, MUTED, align = Paint.Align.RIGHT))
            y += 6f
            canvas.drawLine(MARGIN, y, rightEdge, y, rule)
            y += 18f

            val bodyPaint = paint(11f, DARK)
            val rightP = paint(11f, DARK, align = Paint.Align.RIGHT)
            val centerP = paint(11f, DARK, align = Paint.Align.CENTER)
            for (item in items) {
                val descLines = wrap(bodyPaint, item.description, 230f).ifEmpty { listOf("") }
                val startY = y
                descLines.forEachIndexed { idx, l ->
                    canvas.drawText(l, MARGIN, startY + idx * 15f, bodyPaint)
                }
                canvas.drawText(CzFormat.quantity(item.quantity), colQtyX + 40f, startY, rightP)
                if (item.unit.isNotBlank()) canvas.drawText(item.unit, colUnitX + 20f, startY, centerP)
                canvas.drawText(CzFormat.czkMoney(item.unitPriceHalere), colPriceX + 45f, startY, rightP)
                canvas.drawText(CzFormat.czkMoney(item.lineTotalHalere), rightEdge, startY, rightP)
                y = startY + maxOf(1, descLines.size) * 15f
                canvas.drawLine(MARGIN, y + 4f, rightEdge, y + 4f, lightRule)
                y += 12f
            }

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
                val qrSize = 110f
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
                        canvas.drawText(labels.qrLabel, tx, y + 26f, paint(11f, DARK, bold = true))
                        canvas.drawText(CzFormat.czkMoneyWithSuffix(totalHalere), tx, y + 42f, paint(10.5f, MUTED))
                        if (data.entry.variableSymbol.isNotBlank()) {
                            canvas.drawText("VS ${data.entry.variableSymbol}", tx, y + 58f, paint(10.5f, MUTED))
                        }
                    }
                }
                // total block on the right
                val lineY = y + qrSize - upperOffset(showQr)
                if (supplier.isVatPayer) {
                    val rows = mutableListOf<Pair<String, Long>>()
                    rows.add(labels.baseLabel to vatBreakdown.baseHalere)
                    vatBreakdown.perRate.forEach { (rate, pair) -> rows.add(labels.vatLabelFmt.format(rate) to pair.second) }
                    var by = lineY - 12f - (rows.size - 1) * 16f
                    rows.forEach { (rowLabel, amount) ->
                        canvas.drawText(rowLabel, MARGIN + 220f, by, paint(10.5f, MUTED))
                        canvas.drawText(
                            CzFormat.czkMoneyWithSuffix(amount), rightEdge, by,
                            paint(10.5f, DARK, align = Paint.Align.RIGHT),
                        )
                        by += 16f
                    }
                }
                val totalRule = Paint().apply { color = DARK; strokeWidth = 2f }
                canvas.drawLine(MARGIN + 220f, lineY, rightEdge, lineY, totalRule)
                canvas.drawText(
                    if (supplier.isVatPayer) labels.totalWithVat else labels.totalToPay,
                    MARGIN + 220f, lineY + 24f, paint(15f, ACCENT, bold = true),
                )
                canvas.drawText(
                    CzFormat.czkMoneyWithSuffix(totalHalere), rightEdge, lineY + 24f,
                    paint(15f, ACCENT, bold = true, align = Paint.Align.RIGHT),
                )
                canvas.drawText(
                    labels.issuedByFmt.format(supplier.name), rightEdge, lineY + 52f,
                    paint(10.5f, MUTED, align = Paint.Align.RIGHT),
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
