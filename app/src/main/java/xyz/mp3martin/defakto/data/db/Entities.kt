package xyz.mp3martin.defakto.data.db

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import java.time.LocalDate
import java.util.UUID

enum class EntryKind { INVOICE, JOB }
enum class PaymentMethod { BANK_TRANSFER, CASH }

/** Singleton row (id = 1). 100 % of app state lives in defakto.db. */
@Entity(tableName = "app_settings")
data class AppSettings(
    @PrimaryKey val id: Int = 1,
    val name: String = "",
    /** Optional default issuer shown in PDF "Vystavil:"; blank falls back to company name. */
    val issuerName: String = "",
    val ico: String = "",
    val dic: String? = null,
    val street: String = "",
    val city: String = "",
    val zip: String = "",
    val email: String = "",
    val phone: String = "",
    val registerNote: String = "Fyzická osoba zapsaná v živnostenském rejstříku.",
    val isVatPayer: Boolean = false,
    /** Default VAT rate (%) for new invoice items when isVatPayer. */
    val defaultVatRatePercent: Int = 21,
    val isSecondaryActivity: Boolean = true,
    val flatRatePercent: Int = 60,
    /** TaxMode name: FLAT_RATE / ACTUAL / OVERVIEW. */
    val taxMode: String = "FLAT_RATE",
    /** Plain OSVČ-style insurance estimates apply only when true; s.r.o. etc. use OVERVIEW. */
    val isOsvc: Boolean = true,
    /** Selected Czech public health insurer code (see HealthInsurer); default 111 = VZP. */
    val healthInsurerCode: String = "111",
    val bankAccount: String = "",
    val iban: String = "",
    val swift: String = "",
    val constantSymbol: String = "0308",
    val invoiceNumberFormat: String = "RRRRNNNN",
    val defaultDueDays: Int = 14,
    val defaultPaymentMethod: String = PaymentMethod.BANK_TRANSFER.name,
    val driveRootFolderId: String? = null,
    val driveRootFolderName: String? = null,
    val driveInvoicesFolderId: String? = null,
    val lastSyncedAt: Long? = null,
    val localRevision: Long = 0,
    val reminderStartMonth: Int = 3,
    val reminderStartDay: Int = 15,
    val remindersEnabled: Boolean = true,
    /** Epoch millis until which the notification-permission recovery card is snoozed (0 = not snoozed). */
    val notifPromptSnoozedUntil: Long = 0L,
    /** True once the user chose "don't show again" on the notification recovery card. */
    val notifPromptDismissedForever: Boolean = false,
    val onboarded: Boolean = false,
    /** UI language: "cs" or "en". */
    val appLanguage: String = "cs",
    /** Language of generated PDF documents: "cs" or "en" (independent of UI language). */
    val pdfLanguage: String = "cs",
    val googleAccountEmail: String = "",
    val updatedAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "clients", indices = [Index(value = ["ico"])])
data class Client(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val name: String = "",
    val ico: String = "",
    val dic: String? = null,
    val street: String = "",
    val city: String = "",
    val zip: String = "",
    val email: String = "",
    val phone: String = "",
    val defaultDueDays: Int? = null,
    val note: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
)

@Entity(
    tableName = "entries",
    indices = [Index(value = ["kind", "issueDate"]), Index(value = ["clientId"])]
)
data class Entry(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val kind: String = EntryKind.INVOICE.name,
    val sequenceNumber: Int = 0,
    /** Original JOB sequence, kept after JOB -> INVOICE promotion so numbers are never reused. */
    val jobSequenceNumber: Int = 0,
    val displayNumber: String = "",
    /** Optional per-document issuer override for PDF "Vystavil:"; blank uses supplier snapshot/default. */
    val issuerName: String = "",
    val variableSymbol: String = "",
    val clientId: String? = null,
    val clientName: String = "",
    val clientIco: String = "",
    val clientDic: String? = null,
    val clientStreet: String = "",
    val clientCity: String = "",
    val clientZip: String = "",
    val title: String = "",
    val description: String = "",
    val issueDate: LocalDate = LocalDate.now(),
    /** DUZP (datum uskutečnění zdanitelného plnění); null means issueDate. */
    val duzpDate: LocalDate? = null,
    val dueDate: LocalDate? = null,
    val paidDate: LocalDate? = null,
    val isPaid: Boolean = false,
    val paymentMethod: String = PaymentMethod.BANK_TRANSFER.name,
    val noteBeforeItems: String = "",
    val noteAfterItems: String = "",
    /** Amount due in halere (s DPH for VAT payers, otherwise the plain total). */
    val totalHalere: Long = 0,
    /** Tax base in halere (bez DPH for VAT payers, otherwise equal to the total). */
    val baseAmountHalere: Long = 0,
    val driveSubfolderId: String? = null,
    val driveSubfolderName: String = "",
    val drivePdfFileId: String? = null,
    /** Supplier details snapshotted from AppSettings at save time so the invoice PDF renders identically forever. Empty on legacy rows from before the v10 migration (PDF rendering falls back to current settings then). */
    val supplierName: String = "",
    val supplierIssuerName: String = "",
    val supplierIco: String = "",
    val supplierDic: String = "",
    val supplierStreet: String = "",
    val supplierCity: String = "",
    val supplierZip: String = "",
    val supplierEmail: String = "",
    val supplierPhone: String = "",
    val supplierBankAccount: String = "",
    val supplierIban: String = "",
    val supplierSwift: String = "",
    val supplierRegisterNote: String = "",
    val supplierIsVatPayer: Boolean = false,
    val supplierConstantSymbol: String = "",
    val supplierPdfLanguage: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
) {
    val isInvoice: Boolean get() = kind == EntryKind.INVOICE.name
}

/** Effective supplier settings for PDF rendering: this entry's snapshot when present, otherwise [base]. */
fun Entry.toSupplierSettings(base: AppSettings): AppSettings =
    if (supplierName.isNotBlank()) {
        base.copy(
            name = supplierName,
            issuerName = supplierIssuerName,
            ico = supplierIco,
            dic = supplierDic.ifBlank { null },
            street = supplierStreet,
            city = supplierCity,
            zip = supplierZip,
            email = supplierEmail,
            phone = supplierPhone,
            registerNote = supplierRegisterNote,
            isVatPayer = supplierIsVatPayer,
            bankAccount = supplierBankAccount,
            iban = supplierIban,
            swift = supplierSwift,
        )
    } else {
        base
    }

@Entity(
    tableName = "invoice_items",
    indices = [Index(value = ["entryId"])],
    foreignKeys = [
        androidx.room.ForeignKey(
            entity = Entry::class,
            parentColumns = ["id"],
            childColumns = ["entryId"],
            onDelete = androidx.room.ForeignKey.CASCADE,
        )
    ]
)
data class InvoiceItem(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val entryId: String = "",
    val position: Int = 0,
    val description: String = "",
    val quantity: Double = 1.0,
    val unit: String = "",
    /** Unit price in halere. */
    val unitPriceHalere: Long = 0,
    /** Line total in halere (bez DPH for VAT payers). */
    val lineTotalHalere: Long = 0,
    /** Per-item VAT rate (%); 0 for non-VAT payers. */
    val vatRatePercent: Int = 0,
)

@Entity(tableName = "tax_year_status")
data class TaxYearStatus(
    @PrimaryKey val year: Int,
    val vzpSubmitted: Boolean = false,
    val csszSubmitted: Boolean = false,
    val dpfoSubmitted: Boolean = false,
    val dphSubmitted: Boolean = false,
    /** Doplatek po podání přehledu zaplacen (second step when the estimate is > 0). */
    val vzpPaid: Boolean = false,
    val csszPaid: Boolean = false,
    val dpfoPaid: Boolean = false,
    val dphPaid: Boolean = false,
    val dpfoRequiredOverride: Boolean? = null,
    val activeMonths: Int = 12,
    val paidVzpAdvancesCzk: Long = 0,
    val paidCsszAdvancesCzk: Long = 0,
    /** Skutečné výdaje for the year, Kc (ACTUAL / OVERVIEW modes). */
    val actualExpensesCzk: Long = 0,
)

@Entity(tableName = "tax_rules")
data class TaxRuleRow(
    @PrimaryKey val year: Int,
    val dpfoRevenueThresholdCzk: Long,
    val csszSideActivityProfitLimitCzk: Long,
    val vatTurnoverLimitCzk: Long,
    val basicTaxpayerCreditCzk: Long,
    val flatRate60CapCzk: Long,
    val vatTurnoverMandatoryLimitCzk: Long,
)

/** PDF-first offline delete queue for Drive files/folders belonging to deleted entries. */
@Entity(tableName = "pending_drive_deletes")
data class PendingDriveDelete(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val drivePdfFileId: String?,
    val driveSubfolderId: String?,
    val folderName: String = "",
    val createdAt: Long = System.currentTimeMillis(),
)
