package xyz.mp3martin.defakto.data.db

import android.content.Context
import androidx.room.Database
import xyz.mp3martin.defakto.BuildConfig
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.sqlite.db.SupportSQLiteDatabase
import xyz.mp3martin.defakto.domain.TaxRules
import java.io.File

@Database(
    entities = [
        AppSettings::class,
        Client::class,
        Entry::class,
        InvoiceItem::class,
        TaxYearStatus::class,
        TaxRuleRow::class,
        PendingDriveDelete::class,
    ],
    version = 18,
    exportSchema = true,
)
@TypeConverters(Converters::class)
abstract class DefaktoDatabase : RoomDatabase() {
    abstract fun settingsDao(): AppSettingsDao
    abstract fun clientDao(): ClientDao
    abstract fun entryDao(): EntryDao
    abstract fun itemDao(): InvoiceItemDao
    abstract fun taxDao(): TaxDao
    abstract fun pendingDriveDeleteDao(): PendingDriveDeleteDao

    companion object {
        const val DB_NAME = "defakto.db"

        /** v1 -> v2: remember the original JOB number across JOB -> INVOICE promotion. */
        val MIGRATION_1_2 = object : androidx.room.migration.Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE entries ADD COLUMN jobSequenceNumber INTEGER NOT NULL DEFAULT 0")
                db.execSQL("UPDATE entries SET jobSequenceNumber = sequenceNumber WHERE kind = 'JOB'")
            }
        }

        /** SQL for v4 -> v5, exposed for unit tests. */
        val MIGRATION_4_5_SQL = listOf(
            "ALTER TABLE app_settings ADD COLUMN appLanguage TEXT NOT NULL DEFAULT 'cs'",
            "ALTER TABLE app_settings ADD COLUMN pdfLanguage TEXT NOT NULL DEFAULT 'cs'",
        )

        /** v4 -> v5: UI language and PDF language settings. */
        val MIGRATION_4_5 = object : androidx.room.migration.Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                MIGRATION_4_5_SQL.forEach { db.execSQL(it) }
            }
        }

        /** SQL for v5 -> v6, exposed for unit tests. */
        val MIGRATION_5_6_SQL = listOf(
            "ALTER TABLE app_settings ADD COLUMN notifPromptSnoozedUntil INTEGER NOT NULL DEFAULT 0",
            "ALTER TABLE app_settings ADD COLUMN notifPromptDismissedForever INTEGER NOT NULL DEFAULT 0",
        )

        /** v5 -> v6: notification permission prompt snooze / dismiss-forever state. */
        val MIGRATION_5_6 = object : androidx.room.migration.Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                MIGRATION_5_6_SQL.forEach { db.execSQL(it) }
            }
        }

        /** v3 -> v4: paid flags for the two-step filing completion (podáno + zaplaceno). */
        val MIGRATION_3_4 = object : androidx.room.migration.Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE tax_year_status ADD COLUMN vzpPaid INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE tax_year_status ADD COLUMN csszPaid INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE tax_year_status ADD COLUMN dpfoPaid INTEGER NOT NULL DEFAULT 0")
            }
        }

        /** SQL for v6 -> v7, exposed for unit tests. */
        val MIGRATION_6_7_SQL = listOf(
            "UPDATE app_settings SET invoiceNumberFormat = replace(replace(replace(replace(replace(invoiceNumberFormat, '0001', 'NNNN'), '000', 'NNN'), '001', 'NNN'), '00', 'NN'), '0', 'N') WHERE invoiceNumberFormat LIKE '%0%'",
        )

        /** v6 -> v7: invoice mask sequence tokens switch from 0-runs to pure N-runs. */
        val MIGRATION_6_7 = object : androidx.room.migration.Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                MIGRATION_6_7_SQL.forEach { db.execSQL(it) }
            }
        }

        /** SQL for v7 -> v8, exposed for unit tests. */
        val MIGRATION_7_8_SQL = listOf(
            "ALTER TABLE app_settings ADD COLUMN debugFpsOverlay INTEGER NOT NULL DEFAULT 0",
        )

        /** v7 -> v8: persisted debug FPS overlay toggle (off by default). */
        val MIGRATION_7_8 = object : androidx.room.migration.Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                MIGRATION_7_8_SQL.forEach { db.execSQL(it) }
            }
        }

        /** SQL for v8 -> v9, exposed for unit tests. */
        val MIGRATION_8_9_SQL = listOf(
            "CREATE TABLE IF NOT EXISTS `app_settings_new` (`id` INTEGER PRIMARY KEY NOT NULL, `name` TEXT NOT NULL, `ico` TEXT NOT NULL, `dic` TEXT, `street` TEXT NOT NULL, `city` TEXT NOT NULL, `zip` TEXT NOT NULL, `email` TEXT NOT NULL, `phone` TEXT NOT NULL, `registerNote` TEXT NOT NULL, `isVatPayer` INTEGER NOT NULL, `defaultVatRatePercent` INTEGER NOT NULL, `isSecondaryActivity` INTEGER NOT NULL, `flatRatePercent` INTEGER NOT NULL, `taxMode` TEXT NOT NULL, `isOsvc` INTEGER NOT NULL, `bankAccount` TEXT NOT NULL, `iban` TEXT NOT NULL, `swift` TEXT NOT NULL, `constantSymbol` TEXT NOT NULL, `invoiceNumberFormat` TEXT NOT NULL, `defaultDueDays` INTEGER NOT NULL, `defaultPaymentMethod` TEXT NOT NULL, `driveRootFolderId` TEXT, `driveRootFolderName` TEXT, `driveInvoicesFolderId` TEXT, `lastSyncedAt` INTEGER, `localRevision` INTEGER NOT NULL, `reminderStartMonth` INTEGER NOT NULL, `reminderStartDay` INTEGER NOT NULL, `remindersEnabled` INTEGER NOT NULL, `notifPromptSnoozedUntil` INTEGER NOT NULL, `notifPromptDismissedForever` INTEGER NOT NULL, `onboarded` INTEGER NOT NULL, `appLanguage` TEXT NOT NULL, `pdfLanguage` TEXT NOT NULL, `googleClientId` TEXT NOT NULL, `googleAccountEmail` TEXT NOT NULL, `updatedAt` INTEGER NOT NULL)",
            "INSERT INTO `app_settings_new` (`id`, `name`, `ico`, `dic`, `street`, `city`, `zip`, `email`, `phone`, `registerNote`, `isVatPayer`, `defaultVatRatePercent`, `isSecondaryActivity`, `flatRatePercent`, `taxMode`, `isOsvc`, `bankAccount`, `iban`, `swift`, `constantSymbol`, `invoiceNumberFormat`, `defaultDueDays`, `defaultPaymentMethod`, `driveRootFolderId`, `driveRootFolderName`, `driveInvoicesFolderId`, `lastSyncedAt`, `localRevision`, `reminderStartMonth`, `reminderStartDay`, `remindersEnabled`, `notifPromptSnoozedUntil`, `notifPromptDismissedForever`, `onboarded`, `appLanguage`, `pdfLanguage`, `googleClientId`, `googleAccountEmail`, `updatedAt`) SELECT `id`, `name`, `ico`, `dic`, `street`, `city`, `zip`, `email`, `phone`, `registerNote`, `isVatPayer`, `defaultVatRatePercent`, `isSecondaryActivity`, `flatRatePercent`, `taxMode`, `isOsvc`, `bankAccount`, `iban`, `swift`, `constantSymbol`, `invoiceNumberFormat`, `defaultDueDays`, `defaultPaymentMethod`, `driveRootFolderId`, `driveRootFolderName`, `driveInvoicesFolderId`, `lastSyncedAt`, `localRevision`, `reminderStartMonth`, `reminderStartDay`, `remindersEnabled`, `notifPromptSnoozedUntil`, `notifPromptDismissedForever`, `onboarded`, `appLanguage`, `pdfLanguage`, `googleClientId`, `googleAccountEmail`, `updatedAt` FROM `app_settings`",
            "DROP TABLE `app_settings`",
            "ALTER TABLE `app_settings_new` RENAME TO `app_settings`",
        )

        /** v8 -> v9: remove the debug FPS overlay setting column (table rebuild). */
        val MIGRATION_8_9 = object : androidx.room.migration.Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                MIGRATION_8_9_SQL.forEach { db.execSQL(it) }
            }
        }

        /** SQL for v9 -> v10, exposed for unit tests. */
        val MIGRATION_9_10_SQL = listOf(
            "ALTER TABLE entries ADD COLUMN supplierName TEXT NOT NULL DEFAULT ''",
            "ALTER TABLE entries ADD COLUMN supplierIco TEXT NOT NULL DEFAULT ''",
            "ALTER TABLE entries ADD COLUMN supplierDic TEXT NOT NULL DEFAULT ''",
            "ALTER TABLE entries ADD COLUMN supplierStreet TEXT NOT NULL DEFAULT ''",
            "ALTER TABLE entries ADD COLUMN supplierCity TEXT NOT NULL DEFAULT ''",
            "ALTER TABLE entries ADD COLUMN supplierZip TEXT NOT NULL DEFAULT ''",
            "ALTER TABLE entries ADD COLUMN supplierEmail TEXT NOT NULL DEFAULT ''",
            "ALTER TABLE entries ADD COLUMN supplierPhone TEXT NOT NULL DEFAULT ''",
            "ALTER TABLE entries ADD COLUMN supplierBankAccount TEXT NOT NULL DEFAULT ''",
            "ALTER TABLE entries ADD COLUMN supplierIban TEXT NOT NULL DEFAULT ''",
            "ALTER TABLE entries ADD COLUMN supplierSwift TEXT NOT NULL DEFAULT ''",
            "ALTER TABLE entries ADD COLUMN supplierRegisterNote TEXT NOT NULL DEFAULT ''",
            "ALTER TABLE entries ADD COLUMN supplierIsVatPayer INTEGER NOT NULL DEFAULT 0",
        )

        /** v9 -> v10: supplier snapshot columns on entries for stable local PDF rendering. */
        val MIGRATION_9_10 = object : androidx.room.migration.Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                MIGRATION_9_10_SQL.forEach { db.execSQL(it) }
            }
        }

        /** SQL for v10 -> v11, exposed for unit tests: rebuild app_settings without legacy googleClientId. */
        val MIGRATION_10_11_SQL = listOf(
            "CREATE TABLE IF NOT EXISTS `app_settings_new` (`id` INTEGER PRIMARY KEY NOT NULL, `name` TEXT NOT NULL, `ico` TEXT NOT NULL, `dic` TEXT, `street` TEXT NOT NULL, `city` TEXT NOT NULL, `zip` TEXT NOT NULL, `email` TEXT NOT NULL, `phone` TEXT NOT NULL, `registerNote` TEXT NOT NULL, `isVatPayer` INTEGER NOT NULL, `defaultVatRatePercent` INTEGER NOT NULL, `isSecondaryActivity` INTEGER NOT NULL, `flatRatePercent` INTEGER NOT NULL, `taxMode` TEXT NOT NULL, `isOsvc` INTEGER NOT NULL, `bankAccount` TEXT NOT NULL, `iban` TEXT NOT NULL, `swift` TEXT NOT NULL, `constantSymbol` TEXT NOT NULL, `invoiceNumberFormat` TEXT NOT NULL, `defaultDueDays` INTEGER NOT NULL, `defaultPaymentMethod` TEXT NOT NULL, `driveRootFolderId` TEXT, `driveRootFolderName` TEXT, `driveInvoicesFolderId` TEXT, `lastSyncedAt` INTEGER, `localRevision` INTEGER NOT NULL, `reminderStartMonth` INTEGER NOT NULL, `reminderStartDay` INTEGER NOT NULL, `remindersEnabled` INTEGER NOT NULL, `notifPromptSnoozedUntil` INTEGER NOT NULL, `notifPromptDismissedForever` INTEGER NOT NULL, `onboarded` INTEGER NOT NULL, `appLanguage` TEXT NOT NULL, `pdfLanguage` TEXT NOT NULL, `googleAccountEmail` TEXT NOT NULL, `updatedAt` INTEGER NOT NULL)",
            "INSERT INTO `app_settings_new` (`id`, `name`, `ico`, `dic`, `street`, `city`, `zip`, `email`, `phone`, `registerNote`, `isVatPayer`, `defaultVatRatePercent`, `isSecondaryActivity`, `flatRatePercent`, `taxMode`, `isOsvc`, `bankAccount`, `iban`, `swift`, `constantSymbol`, `invoiceNumberFormat`, `defaultDueDays`, `defaultPaymentMethod`, `driveRootFolderId`, `driveRootFolderName`, `driveInvoicesFolderId`, `lastSyncedAt`, `localRevision`, `reminderStartMonth`, `reminderStartDay`, `remindersEnabled`, `notifPromptSnoozedUntil`, `notifPromptDismissedForever`, `onboarded`, `appLanguage`, `pdfLanguage`, `googleAccountEmail`, `updatedAt`) SELECT `id`, `name`, `ico`, `dic`, `street`, `city`, `zip`, `email`, `phone`, `registerNote`, `isVatPayer`, `defaultVatRatePercent`, `isSecondaryActivity`, `flatRatePercent`, `taxMode`, `isOsvc`, `bankAccount`, `iban`, `swift`, `constantSymbol`, `invoiceNumberFormat`, `defaultDueDays`, `defaultPaymentMethod`, `driveRootFolderId`, `driveRootFolderName`, `driveInvoicesFolderId`, `lastSyncedAt`, `localRevision`, `reminderStartMonth`, `reminderStartDay`, `remindersEnabled`, `notifPromptSnoozedUntil`, `notifPromptDismissedForever`, `onboarded`, `appLanguage`, `pdfLanguage`, `googleAccountEmail`, `updatedAt` FROM `app_settings`",
            "DROP TABLE `app_settings`",
            "ALTER TABLE `app_settings_new` RENAME TO `app_settings`",
        )

        /** v10 -> v11: remove BYOK Client ID column (table rebuild). */
        val MIGRATION_10_11 = object : androidx.room.migration.Migration(10, 11) {
            override fun migrate(db: SupportSQLiteDatabase) {
                MIGRATION_10_11_SQL.forEach { db.execSQL(it) }
            }
        }

        /** SQL for v11 -> v12, exposed for unit tests. */
        val MIGRATION_11_12_SQL = listOf(
            "ALTER TABLE app_settings ADD COLUMN maxInvoiceSequences TEXT NOT NULL DEFAULT ''",
            "ALTER TABLE app_settings ADD COLUMN maxJobSequence INTEGER NOT NULL DEFAULT 0",
            "ALTER TABLE entries ADD COLUMN supplierConstantSymbol TEXT NOT NULL DEFAULT ''",
            "ALTER TABLE entries ADD COLUMN supplierPdfLanguage TEXT NOT NULL DEFAULT ''",
            "CREATE TABLE IF NOT EXISTS `pending_drive_deletes` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `drivePdfFileId` TEXT, `driveSubfolderId` TEXT, `createdAt` INTEGER NOT NULL)",
        )

        /** v11 -> v12: monotonic sequence high-water marks, PDF snapshot fields, pending Drive deletes. */
        val MIGRATION_11_12 = object : androidx.room.migration.Migration(11, 12) {
            override fun migrate(db: SupportSQLiteDatabase) {
                MIGRATION_11_12_SQL.forEach { db.execSQL(it) }
            }
        }

        /** SQL for v12 -> v13, exposed for unit tests. */
        val MIGRATION_12_13_SQL = listOf(
            "ALTER TABLE pending_drive_deletes ADD COLUMN folderName TEXT NOT NULL DEFAULT ''",
        )

        /** v12 -> v13: keep the original folder name for 403 [Deleted] archiving. */
        val MIGRATION_12_13 = object : androidx.room.migration.Migration(12, 13) {
            override fun migrate(db: SupportSQLiteDatabase) {
                MIGRATION_12_13_SQL.forEach { db.execSQL(it) }
            }
        }

        /** SQL for v13 -> v14, exposed for unit tests: rebuild app_settings without dormant sequence columns. */
        val MIGRATION_13_14_SQL = listOf(
            "CREATE TABLE IF NOT EXISTS `app_settings_new` (`id` INTEGER PRIMARY KEY NOT NULL, `name` TEXT NOT NULL, `ico` TEXT NOT NULL, `dic` TEXT, `street` TEXT NOT NULL, `city` TEXT NOT NULL, `zip` TEXT NOT NULL, `email` TEXT NOT NULL, `phone` TEXT NOT NULL, `registerNote` TEXT NOT NULL, `isVatPayer` INTEGER NOT NULL, `defaultVatRatePercent` INTEGER NOT NULL, `isSecondaryActivity` INTEGER NOT NULL, `flatRatePercent` INTEGER NOT NULL, `taxMode` TEXT NOT NULL, `isOsvc` INTEGER NOT NULL, `bankAccount` TEXT NOT NULL, `iban` TEXT NOT NULL, `swift` TEXT NOT NULL, `constantSymbol` TEXT NOT NULL, `invoiceNumberFormat` TEXT NOT NULL, `defaultDueDays` INTEGER NOT NULL, `defaultPaymentMethod` TEXT NOT NULL, `driveRootFolderId` TEXT, `driveRootFolderName` TEXT, `driveInvoicesFolderId` TEXT, `lastSyncedAt` INTEGER, `localRevision` INTEGER NOT NULL, `reminderStartMonth` INTEGER NOT NULL, `reminderStartDay` INTEGER NOT NULL, `remindersEnabled` INTEGER NOT NULL, `notifPromptSnoozedUntil` INTEGER NOT NULL, `notifPromptDismissedForever` INTEGER NOT NULL, `onboarded` INTEGER NOT NULL, `appLanguage` TEXT NOT NULL, `pdfLanguage` TEXT NOT NULL, `googleAccountEmail` TEXT NOT NULL, `updatedAt` INTEGER NOT NULL)",
            "INSERT INTO `app_settings_new` (`id`, `name`, `ico`, `dic`, `street`, `city`, `zip`, `email`, `phone`, `registerNote`, `isVatPayer`, `defaultVatRatePercent`, `isSecondaryActivity`, `flatRatePercent`, `taxMode`, `isOsvc`, `bankAccount`, `iban`, `swift`, `constantSymbol`, `invoiceNumberFormat`, `defaultDueDays`, `defaultPaymentMethod`, `driveRootFolderId`, `driveRootFolderName`, `driveInvoicesFolderId`, `lastSyncedAt`, `localRevision`, `reminderStartMonth`, `reminderStartDay`, `remindersEnabled`, `notifPromptSnoozedUntil`, `notifPromptDismissedForever`, `onboarded`, `appLanguage`, `pdfLanguage`, `googleAccountEmail`, `updatedAt`) SELECT `id`, `name`, `ico`, `dic`, `street`, `city`, `zip`, `email`, `phone`, `registerNote`, `isVatPayer`, `defaultVatRatePercent`, `isSecondaryActivity`, `flatRatePercent`, `taxMode`, `isOsvc`, `bankAccount`, `iban`, `swift`, `constantSymbol`, `invoiceNumberFormat`, `defaultDueDays`, `defaultPaymentMethod`, `driveRootFolderId`, `driveRootFolderName`, `driveInvoicesFolderId`, `lastSyncedAt`, `localRevision`, `reminderStartMonth`, `reminderStartDay`, `remindersEnabled`, `notifPromptSnoozedUntil`, `notifPromptDismissedForever`, `onboarded`, `appLanguage`, `pdfLanguage`, `googleAccountEmail`, `updatedAt` FROM `app_settings`",
            "DROP TABLE `app_settings`",
            "ALTER TABLE `app_settings_new` RENAME TO `app_settings`",
        )

        /** v13 -> v14: remove dormant sequence high-water columns (table rebuild). */
        val MIGRATION_13_14 = object : androidx.room.migration.Migration(13, 14) {
            override fun migrate(db: SupportSQLiteDatabase) {
                MIGRATION_13_14_SQL.forEach { db.execSQL(it) }
            }
        }

        /** SQL for v14 -> v15, exposed for unit tests: separate DPH submission/payment tracking. */
        val MIGRATION_14_15_SQL = listOf(
            "ALTER TABLE tax_year_status ADD COLUMN dphSubmitted INTEGER NOT NULL DEFAULT 0",
            "ALTER TABLE tax_year_status ADD COLUMN dphPaid INTEGER NOT NULL DEFAULT 0",
        )

        /** v14 -> v15: track VAT return submission/payment per year. */
        val MIGRATION_14_15 = object : androidx.room.migration.Migration(14, 15) {
            override fun migrate(db: SupportSQLiteDatabase) {
                MIGRATION_14_15_SQL.forEach { db.execSQL(it) }
            }
        }

        /** SQL for v15 -> v16, exposed for unit tests: configurable health insurer code. */
        val MIGRATION_15_16_SQL = listOf(
            "ALTER TABLE app_settings ADD COLUMN healthInsurerCode TEXT NOT NULL DEFAULT '111'",
        )

        /** v15 -> v16: remember the selected health insurer (default VZP 111). */
        val MIGRATION_15_16 = object : androidx.room.migration.Migration(15, 16) {
            override fun migrate(db: SupportSQLiteDatabase) {
                MIGRATION_15_16_SQL.forEach { db.execSQL(it) }
            }
        }

        /** SQL for v16 -> v17, exposed for unit tests: optional issuer name default + snapshots. */
        val MIGRATION_16_17_SQL = listOf(
            "ALTER TABLE app_settings ADD COLUMN issuerName TEXT NOT NULL DEFAULT ''",
            "ALTER TABLE entries ADD COLUMN issuerName TEXT NOT NULL DEFAULT ''",
            "ALTER TABLE entries ADD COLUMN supplierIssuerName TEXT NOT NULL DEFAULT ''",
        )

        /** v16 -> v17: optional issuer (Vystavil) default and per-entry/supplier snapshots. */
        val MIGRATION_16_17 = object : androidx.room.migration.Migration(16, 17) {
            override fun migrate(db: SupportSQLiteDatabase) {
                MIGRATION_16_17_SQL.forEach { db.execSQL(it) }
            }
        }

        /** SQL for v17 -> v18, exposed for unit tests: mandatory VAT threshold column + verified rows. */
        val MIGRATION_17_18_SQL = listOf(
            "ALTER TABLE tax_rules ADD COLUMN vatTurnoverMandatoryLimitCzk INTEGER NOT NULL DEFAULT 2536500",
            "UPDATE tax_rules SET dpfoRevenueThresholdCzk = 50000, csszSideActivityProfitLimitCzk = 117521, vatTurnoverLimitCzk = 2000000, vatTurnoverMandatoryLimitCzk = 2536500 WHERE year = 2026",
            "UPDATE tax_rules SET dpfoRevenueThresholdCzk = 100000, csszSideActivityProfitLimitCzk = 123991, vatTurnoverLimitCzk = 2000000, vatTurnoverMandatoryLimitCzk = 2536500 WHERE year = 2027",
            "DELETE FROM tax_rules WHERE year > 2027",
        )

        /** v17 -> v18: store the mandatory VAT threshold per year; keep only verified years. */
        val MIGRATION_17_18 = object : androidx.room.migration.Migration(17, 18) {
            override fun migrate(db: SupportSQLiteDatabase) {
                MIGRATION_17_18_SQL.forEach { db.execSQL(it) }
            }
        }

        /** v2 -> v3: VAT payer support, configurable tax mode, per-item VAT, DUZP, actual expenses. */
        val MIGRATION_2_3 = object : androidx.room.migration.Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE app_settings ADD COLUMN defaultVatRatePercent INTEGER NOT NULL DEFAULT 21")
                db.execSQL("ALTER TABLE app_settings ADD COLUMN taxMode TEXT NOT NULL DEFAULT 'FLAT_RATE'")
                db.execSQL("ALTER TABLE app_settings ADD COLUMN isOsvc INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE entries ADD COLUMN duzpDate TEXT")
                db.execSQL("ALTER TABLE entries ADD COLUMN baseAmountHalere INTEGER NOT NULL DEFAULT 0")
                db.execSQL("UPDATE entries SET baseAmountHalere = totalHalere")
                db.execSQL("ALTER TABLE invoice_items ADD COLUMN vatRatePercent INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE tax_year_status ADD COLUMN actualExpensesCzk INTEGER NOT NULL DEFAULT 0")
            }
        }

        @Volatile
        private var instance: DefaktoDatabase? = null

        fun get(context: Context): DefaktoDatabase {
            return instance ?: synchronized(this) {
                instance ?: build(context).also { instance = it }
            }
        }

        private fun build(context: Context): DefaktoDatabase {
            val builder = Room.databaseBuilder(context.applicationContext, DefaktoDatabase::class.java, DB_NAME)
                // TRUNCATE journal: the whole database stays in one portable file,
                // with no -wal / -shm sidecar files to sync or lose.
                .setJournalMode(JournalMode.TRUNCATE)
                .addCallback(object : Callback() {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        super.onCreate(db)
                        seed(db)
                    }
                })
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10, MIGRATION_10_11, MIGRATION_11_12, MIGRATION_12_13, MIGRATION_13_14, MIGRATION_14_15, MIGRATION_15_16, MIGRATION_16_17, MIGRATION_17_18)
            // Destructive fallback is acceptable only for debug/dev builds;
            // release builds must fail safely rather than wipe user invoices.
            if (BuildConfig.DEBUG) {
                builder.fallbackToDestructiveMigration(dropAllTables = true)
            }
            return builder.build()
        }

        /** UI language for a fresh install: device locale cs/en, otherwise Czech. */
        fun defaultAppLanguage(): String {
            val lang = java.util.Locale.getDefault().language
            return if (lang == "cs" || lang == "en") lang else "cs"
        }

        private fun seed(db: SupportSQLiteDatabase) {
            // All NOT NULL columns need explicit values (Room does not add SQL defaults).
            db.execSQL(
                "INSERT OR IGNORE INTO app_settings (id, name, issuerName, ico, dic, street, city, zip, email, phone, registerNote, isVatPayer, defaultVatRatePercent, isSecondaryActivity, flatRatePercent, taxMode, isOsvc, healthInsurerCode, bankAccount, iban, swift, constantSymbol, invoiceNumberFormat, defaultDueDays, defaultPaymentMethod, driveRootFolderId, driveRootFolderName, driveInvoicesFolderId, lastSyncedAt, localRevision, reminderStartMonth, reminderStartDay, remindersEnabled, notifPromptSnoozedUntil, notifPromptDismissedForever, onboarded, appLanguage, pdfLanguage, googleAccountEmail, updatedAt) VALUES (1, '', '', '', NULL, '', '', '', '', '', 'Fyzická osoba zapsaná v živnostenském rejstříku.', 0, 21, 1, 60, 'FLAT_RATE', 1, '111', '', '', '', '0308', 'RRRRNNNN', 14, 'BANK_TRANSFER', NULL, NULL, NULL, NULL, 0, 3, 15, 1, 0, 0, 0, ?, 'cs', '', ?)",
                arrayOf<Any>(defaultAppLanguage(), System.currentTimeMillis()),
            )
            val years = 2025..2027
            for (y in years) {
                val r = TaxRules.forYear(y)
                db.execSQL(
                    "INSERT OR IGNORE INTO tax_rules (year, dpfoRevenueThresholdCzk, csszSideActivityProfitLimitCzk, vatTurnoverLimitCzk, vatTurnoverMandatoryLimitCzk, basicTaxpayerCreditCzk, flatRate60CapCzk) VALUES (?, ?, ?, ?, ?, ?, ?)",
                    arrayOf<Any>(y, r.dpfoRevenueThresholdCzk, r.csszSideActivityProfitLimitCzk, r.vatTurnoverLimitCzk, r.vatTurnoverMandatoryLimitCzk, r.basicTaxpayerCreditCzk, r.flatRate60CapCzk),
                )
            }
        }

        fun dbFile(context: Context): File = context.getDatabasePath(DB_NAME)

        /** Closes the singleton (needed before overwriting the file during restore). */
        fun close() {
            synchronized(this) {
                instance?.close()
                instance = null
            }
        }

        /** Consistent snapshot copy of defakto.db for Drive upload / export. */
        fun snapshotFile(context: Context, dest: File): File {
            val db = get(context)
            val src = dbFile(context)
            // Flush any committed WAL frames into the main .db file before the
            // snapshot (and its MD5) is produced.
            try {
                db.openHelper.writableDatabase.execSQL("PRAGMA wal_checkpoint(TRUNCATE)")
            } catch (_: Exception) {
            }
            return snapshotDatabase(
                dest = dest,
                execVacuumInto = { sql -> db.openHelper.writableDatabase.execSQL(sql) },
                runFallback = { block ->
                    db.runInTransaction {
                        try {
                            db.openHelper.writableDatabase.execSQL("PRAGMA wal_checkpoint(TRUNCATE)")
                        } catch (_: Exception) {
                        }
                        block()
                    }
                },
                sourceFile = { src },
            )
        }
    }
}

/**
 * Writes a transactionally consistent snapshot to [dest] using SQLite
 * `VACUUM INTO`, falling back to the supplied transaction-wrapped file copy
 * only when `VACUUM INTO` is unsupported. Ensures the result exists and is
 * non-empty.
 */
internal fun snapshotDatabase(
    dest: File,
    execVacuumInto: (String) -> Unit,
    runFallback: ((() -> Unit) -> Unit),
    sourceFile: () -> File,
): File {
    dest.parentFile?.mkdirs()
    if (dest.exists()) dest.delete()
    val escaped = dest.absolutePath.replace("'", "''")
    try {
        execVacuumInto("VACUUM INTO '$escaped'")
    } catch (_: Exception) {
        if (dest.exists()) dest.delete()
        runFallback {
            if (dest.exists()) dest.delete()
            sourceFile().copyTo(dest, overwrite = true)
        }
    }
    check(dest.exists() && dest.length() > 0L) {
        "Database snapshot was not created or is empty: ${dest.absolutePath}"
    }
    return dest
}
