package xyz.mp3martin.defakto

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import xyz.mp3martin.defakto.data.db.DefaktoDatabase
import java.sql.DriverManager

class MigrationTest {

    @Test
    fun `migration 9 to 10 versions`() {
        assertEquals(9, DefaktoDatabase.MIGRATION_9_10.startVersion)
        assertEquals(10, DefaktoDatabase.MIGRATION_9_10.endVersion)
    }

    @Test
    fun `migration 10 to 11 versions`() {
        assertEquals(10, DefaktoDatabase.MIGRATION_10_11.startVersion)
        assertEquals(11, DefaktoDatabase.MIGRATION_10_11.endVersion)
    }

    @Test
    fun `migration 10 to 11 preserves settings and drops googleClientId`() {
        Class.forName("org.sqlite.JDBC")
        DriverManager.getConnection("jdbc:sqlite::memory:").use { conn ->
            conn.createStatement().use { stmt ->
                stmt.execute(
                    """
                    CREATE TABLE app_settings (
                      id INTEGER PRIMARY KEY NOT NULL, name TEXT NOT NULL, ico TEXT NOT NULL, dic TEXT,
                      street TEXT NOT NULL, city TEXT NOT NULL, zip TEXT NOT NULL, email TEXT NOT NULL,
                      phone TEXT NOT NULL, registerNote TEXT NOT NULL, isVatPayer INTEGER NOT NULL,
                      defaultVatRatePercent INTEGER NOT NULL, isSecondaryActivity INTEGER NOT NULL,
                      flatRatePercent INTEGER NOT NULL, taxMode TEXT NOT NULL, isOsvc INTEGER NOT NULL,
                      bankAccount TEXT NOT NULL, iban TEXT NOT NULL, swift TEXT NOT NULL,
                      constantSymbol TEXT NOT NULL, invoiceNumberFormat TEXT NOT NULL,
                      defaultDueDays INTEGER NOT NULL, defaultPaymentMethod TEXT NOT NULL,
                      driveRootFolderId TEXT, driveRootFolderName TEXT, driveInvoicesFolderId TEXT,
                      lastSyncedAt INTEGER, localRevision INTEGER NOT NULL,
                      reminderStartMonth INTEGER NOT NULL, reminderStartDay INTEGER NOT NULL,
                      remindersEnabled INTEGER NOT NULL, notifPromptSnoozedUntil INTEGER NOT NULL,
                      notifPromptDismissedForever INTEGER NOT NULL, onboarded INTEGER NOT NULL,
                      appLanguage TEXT NOT NULL, pdfLanguage TEXT NOT NULL,
                      googleClientId TEXT NOT NULL, googleAccountEmail TEXT NOT NULL, updatedAt INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                stmt.execute(
                    "INSERT INTO app_settings VALUES (1, 'Jan Novak', '12345678', NULL, 'Ulice 1', 'Praha', '110 00', " +
                        "'info@example.cz', '+420 123 456 789', 'Fyzická osoba', 0, 21, 1, 60, 'FLAT_RATE', 1, " +
                        "'123456789/0100', 'CZ65 0100 0000 0001 2345 6789', '', '0308', 'RRRRNNNN', 14, 'BANK_TRANSFER', " +
                        "'root-folder', 'Defakto', 'invoices-folder', NULL, 7, 3, 15, 1, 0, 0, 1, 'cs', 'cs', " +
                        "'legacy-client-id', 'user@example.cz', 123456789)"
                )

                DefaktoDatabase.MIGRATION_10_11_SQL.forEach { sql -> stmt.execute(sql) }

                stmt.executeQuery("SELECT name, ico, googleAccountEmail, localRevision FROM app_settings WHERE id = 1").use { rs ->
                    assertTrue(rs.next())
                    assertEquals("Jan Novak", rs.getString("name"))
                    assertEquals("12345678", rs.getString("ico"))
                    assertEquals("user@example.cz", rs.getString("googleAccountEmail"))
                    assertEquals(7L, rs.getLong("localRevision"))
                }
                val columns = mutableSetOf<String>()
                stmt.executeQuery("PRAGMA table_info(app_settings)").use { rs ->
                    while (rs.next()) columns.add(rs.getString("name"))
                }
                assertTrue(!columns.contains("googleClientId"))
                assertTrue(columns.containsAll(listOf("name", "ico", "googleAccountEmail", "updatedAt")))
                assertEquals(38, columns.size)
            }
        }
    }

    @Test
    fun `migration 9 to 10 preserves existing entries intact`() {
        Class.forName("org.sqlite.JDBC")
        DriverManager.getConnection("jdbc:sqlite::memory:").use { conn ->
            conn.createStatement().use { stmt ->
                // Minimal v9-shaped entries table (columns the migration and
                // assertions care about) with one pre-upgrade invoice row.
                stmt.execute(
                    """
                    CREATE TABLE entries (
                      id TEXT PRIMARY KEY NOT NULL,
                      displayNumber TEXT NOT NULL,
                      clientName TEXT NOT NULL,
                      totalHalere INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                stmt.execute(
                    "INSERT INTO entries (id, displayNumber, clientName, totalHalere) " +
                        "VALUES ('entry-1', '20260001', 'Jan Novak', 1234500)"
                )

                DefaktoDatabase.MIGRATION_9_10_SQL.forEach { sql -> stmt.execute(sql) }

                stmt.executeQuery(
                    "SELECT id, displayNumber, clientName, totalHalere, " +
                        "supplierName, supplierIco, supplierDic, supplierStreet, supplierCity, " +
                        "supplierZip, supplierEmail, supplierPhone, supplierBankAccount, " +
                        "supplierIban, supplierSwift, supplierRegisterNote, supplierIsVatPayer " +
                        "FROM entries WHERE id = 'entry-1'"
                ).use { rs ->
                    assertTrue(rs.next())
                    assertEquals("20260001", rs.getString("displayNumber"))
                    assertEquals("Jan Novak", rs.getString("clientName"))
                    assertEquals(1234500L, rs.getLong("totalHalere"))
                    // New snapshot columns default to empty/false on legacy rows,
                    // which is what makes PDF rendering fall back to settings.
                    assertEquals("", rs.getString("supplierName"))
                    assertEquals("", rs.getString("supplierIco"))
                    assertEquals("", rs.getString("supplierDic"))
                    assertEquals("", rs.getString("supplierStreet"))
                    assertEquals("", rs.getString("supplierCity"))
                    assertEquals("", rs.getString("supplierZip"))
                    assertEquals("", rs.getString("supplierEmail"))
                    assertEquals("", rs.getString("supplierPhone"))
                    assertEquals("", rs.getString("supplierBankAccount"))
                    assertEquals("", rs.getString("supplierIban"))
                    assertEquals("", rs.getString("supplierSwift"))
                    assertEquals("", rs.getString("supplierRegisterNote"))
                    assertEquals(0, rs.getInt("supplierIsVatPayer"))
                    assertTrue(!rs.next())
                }

                val columns = mutableSetOf<String>()
                stmt.executeQuery("PRAGMA table_info(entries)").use { rs ->
                    while (rs.next()) columns.add(rs.getString("name"))
                }
                assertTrue(
                    columns.containsAll(
                        listOf(
                            "supplierName", "supplierIco", "supplierDic", "supplierStreet",
                            "supplierCity", "supplierZip", "supplierEmail", "supplierPhone",
                            "supplierBankAccount", "supplierIban", "supplierSwift",
                            "supplierRegisterNote", "supplierIsVatPayer",
                        )
                    )
                )
            }
        }
    }

    @Test
    fun `migration 14 to 15 adds DPH submission and payment columns`() {
        assertEquals(14, DefaktoDatabase.MIGRATION_14_15.startVersion)
        assertEquals(15, DefaktoDatabase.MIGRATION_14_15.endVersion)
        val sql = DefaktoDatabase.MIGRATION_14_15_SQL.joinToString("\n")
        assertTrue(sql.contains("ADD COLUMN dphSubmitted INTEGER NOT NULL DEFAULT 0"))
        assertTrue(sql.contains("ADD COLUMN dphPaid INTEGER NOT NULL DEFAULT 0"))
    }

    @Test
    fun `migration 15 to 16 adds health insurer code defaulting to 111`() {
        assertEquals(15, DefaktoDatabase.MIGRATION_15_16.startVersion)
        assertEquals(16, DefaktoDatabase.MIGRATION_15_16.endVersion)
        val sql = DefaktoDatabase.MIGRATION_15_16_SQL.joinToString("\n")
        assertTrue(sql.contains("ADD COLUMN healthInsurerCode TEXT NOT NULL DEFAULT '111'"))

        Class.forName("org.sqlite.JDBC")
        DriverManager.getConnection("jdbc:sqlite::memory:").use { conn ->
            conn.createStatement().use { stmt ->
                stmt.execute("CREATE TABLE app_settings (id INTEGER PRIMARY KEY NOT NULL, name TEXT NOT NULL)")
                stmt.execute("INSERT INTO app_settings (id, name) VALUES (1, 'Jan Novak')")
                DefaktoDatabase.MIGRATION_15_16_SQL.forEach { stmt.execute(it) }
                stmt.executeQuery("SELECT name, healthInsurerCode FROM app_settings WHERE id = 1").use { rs ->
                    assertTrue(rs.next())
                    assertEquals("Jan Novak", rs.getString("name"))
                    assertEquals("111", rs.getString("healthInsurerCode"))
                }
            }
        }
    }

    @Test
    fun `migration 16 to 17 adds optional issuer fields with empty defaults`() {
        assertEquals(16, DefaktoDatabase.MIGRATION_16_17.startVersion)
        assertEquals(17, DefaktoDatabase.MIGRATION_16_17.endVersion)
        val sql = DefaktoDatabase.MIGRATION_16_17_SQL.joinToString("\n")
        assertTrue(sql.contains("ALTER TABLE app_settings ADD COLUMN issuerName TEXT NOT NULL DEFAULT ''"))
        assertTrue(sql.contains("ALTER TABLE entries ADD COLUMN issuerName TEXT NOT NULL DEFAULT ''"))
        assertTrue(sql.contains("ALTER TABLE entries ADD COLUMN supplierIssuerName TEXT NOT NULL DEFAULT ''"))

        Class.forName("org.sqlite.JDBC")
        DriverManager.getConnection("jdbc:sqlite::memory:").use { conn ->
            conn.createStatement().use { stmt ->
                stmt.execute(
                    "CREATE TABLE app_settings (id INTEGER PRIMARY KEY NOT NULL, name TEXT NOT NULL, ico TEXT NOT NULL)"
                )
                stmt.execute("INSERT INTO app_settings VALUES (1, 'Jan Novak', '12345678')")
                stmt.execute(
                    "CREATE TABLE entries (" +
                        "id TEXT PRIMARY KEY NOT NULL, displayNumber TEXT NOT NULL, clientName TEXT NOT NULL, " +
                        "totalHalere INTEGER NOT NULL, issuerNameOld TEXT)"
                )
                stmt.execute(
                    "INSERT INTO entries VALUES ('e1', '20260001', 'Odběratel s.r.o.', 1234500, 'legacy')"
                )

                DefaktoDatabase.MIGRATION_16_17_SQL.forEach { stmt.execute(it) }

                stmt.executeQuery("SELECT id, name, ico, issuerName FROM app_settings WHERE id = 1").use { rs ->
                    assertTrue(rs.next())
                    assertEquals("Jan Novak", rs.getString("name"))
                    assertEquals("12345678", rs.getString("ico"))
                    assertEquals("", rs.getString("issuerName"))
                }
                stmt.executeQuery(
                    "SELECT id, displayNumber, clientName, totalHalere, issuerName, supplierIssuerName " +
                        "FROM entries WHERE id = 'e1'"
                ).use { rs ->
                    assertTrue(rs.next())
                    assertEquals("20260001", rs.getString("displayNumber"))
                    assertEquals("Odběratel s.r.o.", rs.getString("clientName"))
                    assertEquals(1234500L, rs.getLong("totalHalere"))
                    assertEquals("", rs.getString("issuerName"))
                    assertEquals("", rs.getString("supplierIssuerName"))
                }
            }
        }
    }

    @Test
    fun `migration 17 to 18 adds mandatory VAT column`() {
        assertEquals(17, DefaktoDatabase.MIGRATION_17_18.startVersion)
        assertEquals(18, DefaktoDatabase.MIGRATION_17_18.endVersion)
        val sql = DefaktoDatabase.MIGRATION_17_18_SQL.joinToString("\n")
        assertTrue(sql.contains("ADD COLUMN vatTurnoverMandatoryLimitCzk INTEGER NOT NULL DEFAULT 2536500"))
        assertTrue(sql.contains("DELETE FROM tax_rules WHERE year > 2027"))

        Class.forName("org.sqlite.JDBC")
        DriverManager.getConnection("jdbc:sqlite::memory:").use { conn ->
            conn.createStatement().use { stmt ->
                stmt.execute(
                    "CREATE TABLE tax_rules (year INTEGER PRIMARY KEY NOT NULL, dpfoRevenueThresholdCzk INTEGER NOT NULL, " +
                        "csszSideActivityProfitLimitCzk INTEGER NOT NULL, vatTurnoverLimitCzk INTEGER NOT NULL, " +
                        "basicTaxpayerCreditCzk INTEGER NOT NULL, flatRate60CapCzk INTEGER NOT NULL)"
                )
                stmt.execute("INSERT INTO tax_rules VALUES (2026, 1, 2, 3, 4, 5)")
                stmt.execute("INSERT INTO tax_rules VALUES (2027, 1, 2, 3, 4, 5)")
                stmt.execute("INSERT INTO tax_rules VALUES (2028, 1, 2, 3, 4, 5)")
                DefaktoDatabase.MIGRATION_17_18_SQL.forEach { stmt.execute(it) }
                stmt.executeQuery(
                    "SELECT dpfoRevenueThresholdCzk, csszSideActivityProfitLimitCzk, vatTurnoverLimitCzk, " +
                        "vatTurnoverMandatoryLimitCzk FROM tax_rules WHERE year = 2026"
                ).use { rs ->
                    assertTrue(rs.next())
                    assertEquals(50000L, rs.getLong("dpfoRevenueThresholdCzk"))
                    assertEquals(117521L, rs.getLong("csszSideActivityProfitLimitCzk"))
                    assertEquals(2000000L, rs.getLong("vatTurnoverLimitCzk"))
                    assertEquals(2536500L, rs.getLong("vatTurnoverMandatoryLimitCzk"))
                }
                stmt.executeQuery(
                    "SELECT dpfoRevenueThresholdCzk, csszSideActivityProfitLimitCzk, vatTurnoverLimitCzk, " +
                        "vatTurnoverMandatoryLimitCzk FROM tax_rules WHERE year = 2027"
                ).use { rs ->
                    assertTrue(rs.next())
                    assertEquals(100000L, rs.getLong("dpfoRevenueThresholdCzk"))
                    assertEquals(123991L, rs.getLong("csszSideActivityProfitLimitCzk"))
                    assertEquals(2000000L, rs.getLong("vatTurnoverLimitCzk"))
                    assertEquals(2536500L, rs.getLong("vatTurnoverMandatoryLimitCzk"))
                }
                val years = mutableListOf<Int>()
                stmt.executeQuery("SELECT year FROM tax_rules").use { rs -> while (rs.next()) years.add(rs.getInt(1)) }
                assertTrue(years.contains(2026))
                assertFalse(years.contains(2028))
            }
        }
    }

    @Test
    fun `migration 11 to 12 versions`() {
        assertEquals(11, DefaktoDatabase.MIGRATION_11_12.startVersion)
        assertEquals(12, DefaktoDatabase.MIGRATION_11_12.endVersion)
    }

    @Test
    fun `migration 11 to 12 adds high-water, snapshot fields and pending deletes table`() {
        Class.forName("org.sqlite.JDBC")
        DriverManager.getConnection("jdbc:sqlite::memory:").use { conn ->
            conn.createStatement().use { stmt ->
                stmt.execute(
                    """
                    CREATE TABLE app_settings (
                      id INTEGER PRIMARY KEY NOT NULL, name TEXT NOT NULL, ico TEXT NOT NULL, dic TEXT,
                      street TEXT NOT NULL, city TEXT NOT NULL, zip TEXT NOT NULL, email TEXT NOT NULL,
                      phone TEXT NOT NULL, registerNote TEXT NOT NULL, isVatPayer INTEGER NOT NULL,
                      defaultVatRatePercent INTEGER NOT NULL, isSecondaryActivity INTEGER NOT NULL,
                      flatRatePercent INTEGER NOT NULL, taxMode TEXT NOT NULL, isOsvc INTEGER NOT NULL,
                      bankAccount TEXT NOT NULL, iban TEXT NOT NULL, swift TEXT NOT NULL,
                      constantSymbol TEXT NOT NULL, invoiceNumberFormat TEXT NOT NULL,
                      defaultDueDays INTEGER NOT NULL, defaultPaymentMethod TEXT NOT NULL,
                      driveRootFolderId TEXT, driveRootFolderName TEXT, driveInvoicesFolderId TEXT,
                      lastSyncedAt INTEGER, localRevision INTEGER NOT NULL,
                      reminderStartMonth INTEGER NOT NULL, reminderStartDay INTEGER NOT NULL,
                      remindersEnabled INTEGER NOT NULL, notifPromptSnoozedUntil INTEGER NOT NULL,
                      notifPromptDismissedForever INTEGER NOT NULL, onboarded INTEGER NOT NULL,
                      appLanguage TEXT NOT NULL, pdfLanguage TEXT NOT NULL,
                      googleAccountEmail TEXT NOT NULL, updatedAt INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                stmt.execute(
                    "INSERT INTO app_settings VALUES (1, 'Jan Novak', '12345678', NULL, 'Ulice 1', 'Praha', '110 00', " +
                        "'info@example.cz', '+420 123 456 789', 'Fyzická osoba', 0, 21, 1, 60, 'FLAT_RATE', 1, " +
                        "'123456789/0100', 'CZ65 0100 0000 0001 2345 6789', '', '0308', 'RRRRNNNN', 14, 'BANK_TRANSFER', " +
                        "'root-folder', 'Defakto', 'invoices-folder', NULL, 7, 3, 15, 1, 0, 0, 1, 'cs', 'cs', " +
                        "'user@example.cz', 123456789)"
                )
                stmt.execute("CREATE TABLE entries (id TEXT PRIMARY KEY NOT NULL, displayNumber TEXT NOT NULL)")
                stmt.execute("INSERT INTO entries (id, displayNumber) VALUES ('e1', '20260001')")

                DefaktoDatabase.MIGRATION_11_12_SQL.forEach { sql -> stmt.execute(sql) }

                stmt.executeQuery("SELECT name, localRevision, maxInvoiceSequences, maxJobSequence FROM app_settings WHERE id = 1").use { rs ->
                    assertTrue(rs.next())
                    assertEquals("Jan Novak", rs.getString("name"))
                    assertEquals(7L, rs.getLong("localRevision"))
                    assertEquals("", rs.getString("maxInvoiceSequences"))
                    assertEquals(0, rs.getInt("maxJobSequence"))
                }
                val entryColumns = mutableSetOf<String>()
                stmt.executeQuery("PRAGMA table_info(entries)").use { rs ->
                    while (rs.next()) entryColumns.add(rs.getString("name"))
                }
                assertTrue(entryColumns.containsAll(listOf("supplierConstantSymbol", "supplierPdfLanguage")))
                stmt.executeQuery("SELECT id, supplierConstantSymbol, supplierPdfLanguage FROM entries WHERE id = 'e1'").use { rs ->
                    assertTrue(rs.next())
                    assertEquals("", rs.getString("supplierConstantSymbol"))
                    assertEquals("", rs.getString("supplierPdfLanguage"))
                }
                val pendingColumns = mutableSetOf<String>()
                stmt.executeQuery("PRAGMA table_info(pending_drive_deletes)").use { rs ->
                    while (rs.next()) pendingColumns.add(rs.getString("name"))
                }
                assertEquals(setOf("id", "drivePdfFileId", "driveSubfolderId", "createdAt"), pendingColumns)
            }
        }
    }

    @Test
    fun `migration 12 to 13 versions`() {
        assertEquals(12, DefaktoDatabase.MIGRATION_12_13.startVersion)
        assertEquals(13, DefaktoDatabase.MIGRATION_12_13.endVersion)
    }

    @Test
    fun `migration 13 to 14 versions`() {
        assertEquals(13, DefaktoDatabase.MIGRATION_13_14.startVersion)
        assertEquals(14, DefaktoDatabase.MIGRATION_13_14.endVersion)
    }

    @Test
    fun `full migration chain is contiguous from 1 to 18`() {
        val migrations = listOf(
            DefaktoDatabase.MIGRATION_1_2,
            DefaktoDatabase.MIGRATION_2_3,
            DefaktoDatabase.MIGRATION_3_4,
            DefaktoDatabase.MIGRATION_4_5,
            DefaktoDatabase.MIGRATION_5_6,
            DefaktoDatabase.MIGRATION_6_7,
            DefaktoDatabase.MIGRATION_7_8,
            DefaktoDatabase.MIGRATION_8_9,
            DefaktoDatabase.MIGRATION_9_10,
            DefaktoDatabase.MIGRATION_10_11,
            DefaktoDatabase.MIGRATION_11_12,
            DefaktoDatabase.MIGRATION_12_13,
            DefaktoDatabase.MIGRATION_13_14,
            DefaktoDatabase.MIGRATION_14_15,
            DefaktoDatabase.MIGRATION_15_16,
            DefaktoDatabase.MIGRATION_16_17,
            DefaktoDatabase.MIGRATION_17_18,
        )
        assertEquals((1..18).toList(), migrations.map { it.startVersion } + 18)
        migrations.zipWithNext().forEach { (a, b) -> assertEquals(a.endVersion, b.startVersion) }
    }

    @Test
    fun `migration 12 to 13 adds folderName to pending deletes`() {
        Class.forName("org.sqlite.JDBC")
        DriverManager.getConnection("jdbc:sqlite::memory:").use { conn ->
            conn.createStatement().use { stmt ->
                stmt.execute(
                    "CREATE TABLE pending_drive_deletes (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "drivePdfFileId TEXT, driveSubfolderId TEXT, createdAt INTEGER NOT NULL)"
                )
                stmt.execute(
                    "INSERT INTO pending_drive_deletes (id, drivePdfFileId, driveSubfolderId, createdAt) " +
                        "VALUES (1, 'pdf-old', 'folder-old', 123)"
                )

                DefaktoDatabase.MIGRATION_12_13_SQL.forEach { sql -> stmt.execute(sql) }

                stmt.executeQuery("SELECT id, drivePdfFileId, driveSubfolderId, folderName FROM pending_drive_deletes WHERE id = 1").use { rs ->
                    assertTrue(rs.next())
                    assertEquals("pdf-old", rs.getString("drivePdfFileId"))
                    assertEquals("folder-old", rs.getString("driveSubfolderId"))
                    assertEquals("", rs.getString("folderName"))
                }
                val columns = mutableSetOf<String>()
                stmt.executeQuery("PRAGMA table_info(pending_drive_deletes)").use { rs ->
                    while (rs.next()) columns.add(rs.getString("name"))
                }
                assertEquals(setOf("id", "drivePdfFileId", "driveSubfolderId", "createdAt", "folderName"), columns)
            }
        }
    }

    @Test
    fun `migration 13 to 14 preserves settings and drops dormant sequence columns`() {
        Class.forName("org.sqlite.JDBC")
        DriverManager.getConnection("jdbc:sqlite::memory:").use { conn ->
            conn.createStatement().use { stmt ->
                stmt.execute(
                    """
                    CREATE TABLE app_settings (
                      id INTEGER PRIMARY KEY NOT NULL, name TEXT NOT NULL, ico TEXT NOT NULL, dic TEXT,
                      street TEXT NOT NULL, city TEXT NOT NULL, zip TEXT NOT NULL, email TEXT NOT NULL,
                      phone TEXT NOT NULL, registerNote TEXT NOT NULL, isVatPayer INTEGER NOT NULL,
                      defaultVatRatePercent INTEGER NOT NULL, isSecondaryActivity INTEGER NOT NULL,
                      flatRatePercent INTEGER NOT NULL, taxMode TEXT NOT NULL, isOsvc INTEGER NOT NULL,
                      bankAccount TEXT NOT NULL, iban TEXT NOT NULL, swift TEXT NOT NULL,
                      constantSymbol TEXT NOT NULL, invoiceNumberFormat TEXT NOT NULL,
                      defaultDueDays INTEGER NOT NULL, defaultPaymentMethod TEXT NOT NULL,
                      driveRootFolderId TEXT, driveRootFolderName TEXT, driveInvoicesFolderId TEXT,
                      lastSyncedAt INTEGER, localRevision INTEGER NOT NULL,
                      maxInvoiceSequences TEXT NOT NULL, maxJobSequence INTEGER NOT NULL,
                      reminderStartMonth INTEGER NOT NULL, reminderStartDay INTEGER NOT NULL,
                      remindersEnabled INTEGER NOT NULL, notifPromptSnoozedUntil INTEGER NOT NULL,
                      notifPromptDismissedForever INTEGER NOT NULL, onboarded INTEGER NOT NULL,
                      appLanguage TEXT NOT NULL, pdfLanguage TEXT NOT NULL,
                      googleAccountEmail TEXT NOT NULL, updatedAt INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                stmt.execute(
                    "INSERT INTO app_settings VALUES (1, 'Jan Novak', '12345678', NULL, 'Ulice 1', 'Praha', '110 00', " +
                        "'info@example.cz', '+420 123 456 789', 'Fyzická osoba', 0, 21, 1, 60, 'FLAT_RATE', 1, " +
                        "'123456789/0100', 'CZ65 0100 0000 0001 2345 6789', '', '0308', 'RRRRNNNN', 14, 'BANK_TRANSFER', " +
                        "'root-folder', 'Defakto', 'invoices-folder', NULL, 7, '2026:5', 3, 3, 15, 1, 0, 0, 1, 'cs', 'cs', " +
                        "'user@example.cz', 123456789)"
                )

                DefaktoDatabase.MIGRATION_13_14_SQL.forEach { sql -> stmt.execute(sql) }

                stmt.executeQuery("SELECT name, ico, googleAccountEmail, localRevision FROM app_settings WHERE id = 1").use { rs ->
                    assertTrue(rs.next())
                    assertEquals("Jan Novak", rs.getString("name"))
                    assertEquals("12345678", rs.getString("ico"))
                    assertEquals("user@example.cz", rs.getString("googleAccountEmail"))
                    assertEquals(7L, rs.getLong("localRevision"))
                }
                val columns = mutableSetOf<String>()
                stmt.executeQuery("PRAGMA table_info(app_settings)").use { rs ->
                    while (rs.next()) columns.add(rs.getString("name"))
                }
                assertTrue(!columns.contains("maxInvoiceSequences"))
                assertTrue(!columns.contains("maxJobSequence"))
                assertTrue(columns.containsAll(listOf("name", "ico", "googleAccountEmail", "updatedAt")))
                assertEquals(38, columns.size)
            }
        }
    }

    @Test
    fun `upgrade path 11 to 14 applies sequentially and preserves data`() {
        Class.forName("org.sqlite.JDBC")
        DriverManager.getConnection("jdbc:sqlite::memory:").use { conn ->
            conn.createStatement().use { stmt ->
                // Minimal v11-shaped tables: settings (pre high-water columns added in
                // 11->12), entries (pre supplierConstantSymbol), no pending_drive_deletes yet.
                stmt.execute(
                    """
                    CREATE TABLE app_settings (
                      id INTEGER PRIMARY KEY NOT NULL, name TEXT NOT NULL, ico TEXT NOT NULL, dic TEXT,
                      street TEXT NOT NULL, city TEXT NOT NULL, zip TEXT NOT NULL, email TEXT NOT NULL,
                      phone TEXT NOT NULL, registerNote TEXT NOT NULL, isVatPayer INTEGER NOT NULL,
                      defaultVatRatePercent INTEGER NOT NULL, isSecondaryActivity INTEGER NOT NULL,
                      flatRatePercent INTEGER NOT NULL, taxMode TEXT NOT NULL, isOsvc INTEGER NOT NULL,
                      bankAccount TEXT NOT NULL, iban TEXT NOT NULL, swift TEXT NOT NULL,
                      constantSymbol TEXT NOT NULL, invoiceNumberFormat TEXT NOT NULL,
                      defaultDueDays INTEGER NOT NULL, defaultPaymentMethod TEXT NOT NULL,
                      driveRootFolderId TEXT, driveRootFolderName TEXT, driveInvoicesFolderId TEXT,
                      lastSyncedAt INTEGER, localRevision INTEGER NOT NULL,
                      reminderStartMonth INTEGER NOT NULL, reminderStartDay INTEGER NOT NULL,
                      remindersEnabled INTEGER NOT NULL, notifPromptSnoozedUntil INTEGER NOT NULL,
                      notifPromptDismissedForever INTEGER NOT NULL, onboarded INTEGER NOT NULL,
                      appLanguage TEXT NOT NULL, pdfLanguage TEXT NOT NULL,
                      googleAccountEmail TEXT NOT NULL, updatedAt INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                stmt.execute(
                    "INSERT INTO app_settings VALUES (1, 'Jan Novak', '12345678', NULL, 'Ulice 1', 'Praha', '110 00', " +
                        "'info@example.cz', '+420 123 456 789', 'Fyzická osoba', 0, 21, 1, 60, 'FLAT_RATE', 1, " +
                        "'123456789/0100', 'CZ65 0100 0000 0001 2345 6789', '', '0308', 'RRRRNNNN', 14, 'BANK_TRANSFER', " +
                        "'root-folder', 'Defakto', 'invoices-folder', NULL, 7, 3, 15, 1, 0, 0, 1, 'cs', 'cs', " +
                        "'user@example.cz', 123456789)"
                )
                stmt.execute("CREATE TABLE entries (id TEXT PRIMARY KEY NOT NULL, displayNumber TEXT NOT NULL, totalHalere INTEGER NOT NULL)")
                stmt.execute("INSERT INTO entries (id, displayNumber, totalHalere) VALUES ('e1', '20260001', 1234500)")

                val chain = listOf(
                    DefaktoDatabase.MIGRATION_11_12_SQL,
                    DefaktoDatabase.MIGRATION_12_13_SQL,
                    DefaktoDatabase.MIGRATION_13_14_SQL,
                )
                chain.forEach { sqls -> sqls.forEach { sql -> stmt.execute(sql) } }

                stmt.executeQuery("SELECT name, googleAccountEmail FROM app_settings WHERE id = 1").use { rs ->
                    assertTrue(rs.next())
                    assertEquals("Jan Novak", rs.getString("name"))
                    assertEquals("user@example.cz", rs.getString("googleAccountEmail"))
                }
                val settingsColumns = mutableSetOf<String>()
                stmt.executeQuery("PRAGMA table_info(app_settings)").use { rs ->
                    while (rs.next()) settingsColumns.add(rs.getString("name"))
                }
                assertTrue(!settingsColumns.contains("maxInvoiceSequences"))
                assertTrue(!settingsColumns.contains("maxJobSequence"))
                assertEquals(38, settingsColumns.size)

                val entryColumns = mutableSetOf<String>()
                stmt.executeQuery("PRAGMA table_info(entries)").use { rs ->
                    while (rs.next()) entryColumns.add(rs.getString("name"))
                }
                assertTrue(entryColumns.containsAll(listOf("supplierConstantSymbol", "supplierPdfLanguage")))

                val pendingColumns = mutableSetOf<String>()
                stmt.executeQuery("PRAGMA table_info(pending_drive_deletes)").use { rs ->
                    while (rs.next()) pendingColumns.add(rs.getString("name"))
                }
                assertEquals(setOf("id", "drivePdfFileId", "driveSubfolderId", "createdAt", "folderName"), pendingColumns)
            }
        }
    }
}
