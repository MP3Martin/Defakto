package xyz.mp3martin.defakto.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow
import java.time.LocalDate

@Dao
interface AppSettingsDao {
    @Query("SELECT * FROM app_settings WHERE id = 1")
    fun observe(): Flow<AppSettings?>

    @Query("SELECT * FROM app_settings WHERE id = 1")
    suspend fun get(): AppSettings?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(settings: AppSettings)

    @Query("UPDATE app_settings SET localRevision = localRevision + 1, updatedAt = :now WHERE id = 1")
    suspend fun bumpRevision(now: Long = System.currentTimeMillis())

    @Query("UPDATE app_settings SET lastSyncedAt = :ts WHERE id = 1")
    suspend fun setLastSyncedAt(ts: Long)
}

@Dao
interface ClientDao {
    @Query("SELECT * FROM clients ORDER BY name COLLATE NOCASE ASC")
    fun observeAll(): Flow<List<Client>>

    @Query("SELECT * FROM clients WHERE id = :id")
    suspend fun getById(id: String): Client?

    @Query("SELECT * FROM clients WHERE ico = :ico AND ico != '' LIMIT 1")
    suspend fun getByIco(ico: String): Client?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(client: Client)

    @Query("DELETE FROM clients WHERE id = :id")
    suspend fun deleteById(id: String)
}

@Dao
interface EntryDao {
    @Query("SELECT * FROM entries ORDER BY issueDate DESC, sequenceNumber DESC, createdAt DESC")
    fun observeAll(): Flow<List<Entry>>

    @Query("SELECT * FROM entries WHERE id = :id")
    suspend fun getById(id: String): Entry?

    /** Highest JOB number ever assigned, including jobs later promoted to invoices. */
    @Query("SELECT MAX(jobSequenceNumber) FROM entries WHERE jobSequenceNumber > 0")
    suspend fun maxJobSequence(): Int?

    @Query("SELECT MAX(sequenceNumber) FROM entries WHERE kind = :kind AND issueDate >= :from AND issueDate < :to")
    suspend fun maxSequenceForYear(kind: String, from: LocalDate, to: LocalDate): Int?

    @Query("SELECT COUNT(*) FROM entries WHERE kind = :kind AND displayNumber = :displayNumber AND id != :excludeId")
    suspend fun countDuplicateDisplayNumber(kind: String, displayNumber: String, excludeId: String): Int

    @Query("SELECT COUNT(*) FROM entries WHERE driveSubfolderId = :folderId AND id != :excludeId")
    suspend fun countByDriveSubfolderId(folderId: String, excludeId: String): Int

    @Query("SELECT COUNT(*) FROM entries WHERE drivePdfFileId = :pdfFileId AND id != :excludeId")
    suspend fun countByDrivePdfFileId(pdfFileId: String, excludeId: String): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entry: Entry)

    @Query("UPDATE entries SET isPaid = :paid, paidDate = :paidDate, updatedAt = :now WHERE id = :id")
    suspend fun setPaid(id: String, paid: Boolean, paidDate: LocalDate?, now: Long = System.currentTimeMillis())

    @Query("DELETE FROM entries WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("SELECT COUNT(*) FROM entries")
    suspend fun count(): Int

    @Query("SELECT * FROM entries")
    suspend fun listAll(): List<Entry>
}

@Dao
interface InvoiceItemDao {
    @Query("SELECT * FROM invoice_items WHERE entryId = :entryId ORDER BY position ASC")
    fun observeForEntry(entryId: String): Flow<List<InvoiceItem>>

    @Query("SELECT * FROM invoice_items WHERE entryId = :entryId ORDER BY position ASC")
    suspend fun listForEntry(entryId: String): List<InvoiceItem>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(items: List<InvoiceItem>)

    @Query("DELETE FROM invoice_items WHERE entryId = :entryId")
    suspend fun deleteForEntry(entryId: String)
}

@Dao
interface TaxDao {
    @Query("SELECT * FROM tax_year_status ORDER BY year DESC")
    fun observeStatuses(): Flow<List<TaxYearStatus>>

    @Query("SELECT * FROM tax_year_status WHERE year = :year")
    suspend fun getStatus(year: Int): TaxYearStatus?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertStatus(status: TaxYearStatus)

    @Query("SELECT * FROM tax_rules WHERE year = :year")
    suspend fun getRules(year: Int): TaxRuleRow?

    @Query("SELECT * FROM tax_rules ORDER BY year ASC")
    fun observeRules(): Flow<List<TaxRuleRow>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertRules(rules: List<TaxRuleRow>)

    @Query("SELECT COUNT(*) FROM tax_rules")
    suspend fun rulesCount(): Int
}

@Dao
interface PendingDriveDeleteDao {
    @Query("SELECT * FROM pending_drive_deletes ORDER BY createdAt ASC, id ASC")
    suspend fun getAll(): List<PendingDriveDelete>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(item: PendingDriveDelete): Long

    @Update
    suspend fun update(item: PendingDriveDelete)

    @Query("DELETE FROM pending_drive_deletes WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM pending_drive_deletes")
    suspend fun clearAll()

    @Query("SELECT COUNT(*) FROM pending_drive_deletes")
    fun observeCount(): Flow<Int>
}
