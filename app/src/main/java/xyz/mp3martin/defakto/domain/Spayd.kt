package xyz.mp3martin.defakto.domain

import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/** QR Platba is only valid for invoice bank transfers with a positive amount. */
fun shouldRenderPaymentQr(
    isInvoice: Boolean,
    isBankTransfer: Boolean,
    iban: String,
    totalHalere: Long,
): Boolean = isInvoice && isBankTransfer && CzechIban.isValidIban(iban) && totalHalere > 0

/** Czech QR Platba (SPD 1.0) payload builder. Pure Kotlin. */
object Spayd {
    private val dtFmt = DateTimeFormatter.ofPattern("yyyyMMdd")

    /**
     * Builds `SPD*1.0*ACC:<IBAN>*AM:<amount>*CC:CZK*X-VS:<vs>*DT:<YYYYMMDD>*MSG:<msg>`.
     * Amount is given in halere (100 = 1 Kc) and rendered with a dot decimal separator.
     */
    fun build(
        iban: String,
        amountHalere: Long,
        variableSymbol: String,
        dueDate: LocalDate?,
        message: String = "Faktura",
        constantSymbol: String? = null,
    ): String {
        val ibanClean = iban.replace(" ", "").uppercase()
        require(CzechIban.isValidIban(ibanClean)) { "Invalid IBAN" }
        require(amountHalere > 0) { "Amount must be positive" }
        val vs = variableSymbol.filter { it.isDigit() }.take(10)
        val amount = String.format(Locale.US, "%.2f", amountHalere / 100.0)
        val msg = message.replace("*", "").replace("\n", " ").trim().take(60)
        val sb = StringBuilder()
        sb.append("SPD*1.0")
        sb.append("*ACC:").append(ibanClean)
        sb.append("*AM:").append(amount)
        sb.append("*CC:CZK")
        if (vs.isNotEmpty()) sb.append("*X-VS:").append(vs)
        if (!constantSymbol.isNullOrBlank()) {
            sb.append("*X-KS:").append(constantSymbol.filter { it.isDigit() }.take(4))
        }
        if (dueDate != null) sb.append("*DT:").append(dtFmt.format(dueDate))
        if (msg.isNotEmpty()) sb.append("*MSG:").append(msg)
        return sb.toString()
    }
}
