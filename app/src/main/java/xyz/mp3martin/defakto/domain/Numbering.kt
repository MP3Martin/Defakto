package xyz.mp3martin.defakto.domain

import java.time.LocalDate

/** Invoice number masks, job numbers, Drive subfolder names and smart-delete decisions. Pure Kotlin. */
object Numbering {

    const val DEFAULT_INVOICE_MASK = "RRRRNNNN"

    /**
     * Formats an invoice display number from a mask.
     * Tokens: `RRRR` = 4-digit year, `RR` = 2-digit year, a contiguous run of
     * `N`s = sequence zero-padded to the run length (e.g. `NNNN` in `RRRRNNNN`
     * pads to width 4). Anything else is kept literally (prefix/suffix).
     * If the mask has no `N` run, the sequence is appended zero-padded to 4 digits.
     */
    fun formatInvoiceNumber(mask: String, year: Int, sequence: Int): String {
        val m = mask.ifBlank { DEFAULT_INVOICE_MASK }
        val sb = StringBuilder()
        var i = 0
        var seqWritten = false
        while (i < m.length) {
            when {
                m.startsWith("RRRR", i) -> { sb.append(year.toString().padStart(4, '0')); i += 4 }
                m.startsWith("RR", i) -> { sb.append((year % 100).toString().padStart(2, '0')); i += 2 }
                m[i] == 'N' -> {
                    var j = i
                    while (j < m.length && m[j] == 'N') j++
                    sb.append(sequence.toString().padStart(j - i, '0'))
                    seqWritten = true
                    i = j
                }
                else -> { sb.append(m[i]); i++ }
            }
        }
        if (!seqWritten) sb.append(sequence.toString().padStart(4, '0'))
        return sb.toString()
    }

    fun formatJobNumber(sequence: Int): String = "JOB-" + sequence.toString().padStart(3, '0')

    /** Variable symbol = digits of the display number (empty for jobs). */
    fun variableSymbolFor(displayNumber: String, isInvoice: Boolean): String =
        if (!isInvoice) "" else displayNumber.filter { it.isDigit() }.take(10)

    private val ILLEGAL_FS = Regex("[\\\\/:*?\"<>|]")

    private const val MAX_SUBFOLDER_CLIENT_CHARS = 60

    fun sanitizeFolderComponent(raw: String): String =
        sanitizeFolderComponent(raw, maxChars = null)

    private fun sanitizeFolderComponent(raw: String, maxChars: Int?): String {
        val cleaned = raw.replace(ILLEGAL_FS, "-")
            .replace(Regex("\\s+"), "-")
            .replace(Regex("-+"), "-")
            .trim('-', ' ')
        return if (maxChars != null && cleaned.length > maxChars) {
            cleaned.take(maxChars).trimEnd('-', ' ')
        } else {
            cleaned
        }
    }

    /**
     * Drive subfolder name, e.g. `2026-12-15_20260001_SVJ-Kamenna` or
     * `2026-12-18_JOB-001_Souseda-Notebook`. The client part is omitted when blank.
     */
    fun subfolderName(issueDate: LocalDate, displayNumber: String, clientName: String): String {
        val date = issueDate.toString() // ISO yyyy-MM-dd
        val client = sanitizeFolderComponent(clientName, MAX_SUBFOLDER_CLIENT_CHARS)
        return if (client.isBlank()) "${date}_$displayNumber" else "${date}_${displayNumber}_$client"
    }

    /** New subfolder name after a JOB -> INVOICE promotion (date and client kept). */
    fun promotedSubfolderName(oldSubfolderName: String, oldDisplayNumber: String, newDisplayNumber: String): String =
        if (oldDisplayNumber.isNotBlank() && oldSubfolderName.contains(oldDisplayNumber)) {
            oldSubfolderName.replace(oldDisplayNumber, newDisplayNumber)
        } else oldSubfolderName

    /** Gap-free numbering: the next sequence is always activeDbMax + 1. */
    fun nextGapFreeSequence(activeMax: Int?): Int = (activeMax ?: 0) + 1
}
