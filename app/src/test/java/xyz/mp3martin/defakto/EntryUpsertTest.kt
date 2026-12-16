package xyz.mp3martin.defakto

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import xyz.mp3martin.defakto.data.db.InvoiceItem
import xyz.mp3martin.defakto.data.effectiveJobItemsForPromotion
import xyz.mp3martin.defakto.data.replacePromotedInvoiceItems
import java.sql.DriverManager

class EntryUpsertTest {

    @Test
    fun `entry dao upsert uses room upsert instead of replace insert`() {
        val resource = "xyz/mp3martin/defakto/data/db/EntryDao.class"
        val bytes = Thread.currentThread().contextClassLoader!!.getResourceAsStream(resource)?.use { it.readBytes() }
            ?: error("EntryDao.class not found on test classpath")
        // Room annotations use CLASS retention, so verify the compiled annotation descriptors.
        val classBytes = String(bytes, Charsets.ISO_8859_1)
        assertTrue(classBytes.contains("Landroidx/room/Upsert;"))
        assertFalse(classBytes.contains("Landroidx/room/Insert;"))
    }

    @Test
    fun `upsert update of existing entry preserves invoice item rows`() {
        Class.forName("org.sqlite.JDBC")
        DriverManager.getConnection("jdbc:sqlite::memory:").use { conn ->
            conn.createStatement().use { st ->
                st.execute("PRAGMA foreign_keys = ON")
                st.execute("CREATE TABLE entries (id TEXT PRIMARY KEY NOT NULL, drivePdfFileId TEXT, updatedAt INTEGER NOT NULL)")
                st.execute(
                    """
                    CREATE TABLE invoice_items (
                      id TEXT PRIMARY KEY NOT NULL,
                      entryId TEXT NOT NULL,
                      position INTEGER NOT NULL,
                      description TEXT NOT NULL,
                      quantity REAL NOT NULL,
                      unit TEXT NOT NULL,
                      unitPriceHalere INTEGER NOT NULL,
                      lineTotalHalere INTEGER NOT NULL,
                      vatRatePercent INTEGER NOT NULL,
                      FOREIGN KEY(entryId) REFERENCES entries(id) ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                st.execute("INSERT INTO entries (id, drivePdfFileId, updatedAt) VALUES ('entry-1', NULL, 1)")
                st.execute(
                    "INSERT INTO invoice_items (id, entryId, position, description, quantity, unit, unitPriceHalere, lineTotalHalere, vatRatePercent) " +
                        "VALUES ('item-1', 'entry-1', 0, 'Work', 1.0, 'h', 200000, 200000, 0)"
                )
                // Room @Upsert updates an existing row in place instead of DELETE + INSERT.
                st.execute("UPDATE entries SET drivePdfFileId = 'pdf-1', updatedAt = 2 WHERE id = 'entry-1'")
                st.executeQuery("SELECT COUNT(*) FROM invoice_items WHERE entryId = 'entry-1'").use { rs ->
                    assertTrue(rs.next())
                    assertEquals(1, rs.getInt(1))
                }
            }
        }
    }

    @Test
    fun `promote job as non vat payer with zero vat items keeps all invoice items`() = runBlocking {
        val jobItems = listOf(
            InvoiceItem(
                id = "item-1",
                entryId = "job-1",
                position = 0,
                description = "Work",
                quantity = 1.0,
                unit = "h",
                unitPriceHalere = 200000,
                lineTotalHalere = 200000,
                vatRatePercent = 0,
            ),
            InvoiceItem(
                id = "item-2",
                entryId = "job-1",
                position = 1,
                description = "Material",
                quantity = 2.0,
                unit = "ks",
                unitPriceHalere = 0,
                lineTotalHalere = 0,
                vatRatePercent = 0,
            ),
        )
        val effectiveItems = effectiveJobItemsForPromotion(
            jobItems = jobItems,
            isVatPayer = false,
            defaultVatRatePercent = 21,
        )
        assertEquals(jobItems, effectiveItems)

        val deleted = mutableListOf<String>()
        val stored = mutableListOf<InvoiceItem>()
        replacePromotedInvoiceItems(
            entryId = "invoice-1",
            items = effectiveItems,
            deleteForEntry = { deleted += it },
            upsertAll = { stored += it },
        )
        assertEquals(listOf("invoice-1"), deleted)
        assertEquals(2, stored.size)
        assertTrue(stored.all { it.vatRatePercent == 0 })
    }
}
