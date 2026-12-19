package xyz.mp3martin.defakto

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import xyz.mp3martin.defakto.data.db.DefaktoDatabase
import xyz.mp3martin.defakto.domain.AppStrings

class LocalizationTest {

    @Test
    fun `resolves czech strings by default`() {
        val cs = AppStrings.forLanguage("cs")
        assertEquals("Přehledy", cs.navOverview)
        assertEquals("Doklady", cs.navDocuments)
        assertEquals("Nastavení", cs.navMore)
    }

    @Test
    fun `resolves english strings`() {
        val en = AppStrings.forLanguage("en")
        assertEquals("Overview", en.navOverview)
        assertEquals("Documents", en.navDocuments)
        assertEquals("Settings", en.navMore)
    }

    @Test
    fun `unknown and null languages fall back to czech`() {
        assertEquals("cs", AppStrings.forLanguage(null).lang)
        assertEquals("cs", AppStrings.forLanguage("de").lang)
        assertEquals("cs", AppStrings.forLanguage("").lang)
    }

    @Test
    fun `statutory terms stay in english mode`() {
        val en = AppStrings.forLanguage("en")
        assertTrue(en.icoLabel.contains("IČO"))
        assertTrue(en.dicOptionalLabel.contains("DIČ"))
        assertTrue(en.loadFromAres.contains("ARES"))
        assertTrue(en.previewQrLabel.contains("QR"))
    }

    @Test
    fun `formatted strings keep placeholders`() {
        val en = AppStrings.forLanguage("en")
        assertEquals("Overview · 2026", en.overviewTitleFmt.format(2026))
        assertEquals("Step 2 of 5", en.stepOfFmt.format(2, 5))
        assertTrue(en.notifTitleFmt.format(2025, 2).contains("2025"))
        val cs = AppStrings.forLanguage("cs")
        assertEquals("Krok 2 z 5", cs.stepOfFmt.format(2, 5))
    }

    @Test
    fun `migration 4 to 5 adds language columns safely`() {
        val sql = DefaktoDatabase.MIGRATION_4_5_SQL.joinToString("\n")
        assertTrue(sql.contains("ADD COLUMN appLanguage TEXT NOT NULL DEFAULT 'cs'"))
        assertTrue(sql.contains("ADD COLUMN pdfLanguage TEXT NOT NULL DEFAULT 'cs'"))
        assertEquals(4, DefaktoDatabase.MIGRATION_4_5.startVersion)
        assertEquals(5, DefaktoDatabase.MIGRATION_4_5.endVersion)
    }

    @Test
    fun `default app language is cs or en`() {
        assertTrue(DefaktoDatabase.defaultAppLanguage() in listOf("cs", "en"))
    }

    @Test
    fun `migration 5 to 6 adds notification prompt columns safely`() {
        val sql = DefaktoDatabase.MIGRATION_5_6_SQL.joinToString("\n")
        assertTrue(sql.contains("ADD COLUMN notifPromptSnoozedUntil INTEGER NOT NULL DEFAULT 0"))
        assertTrue(sql.contains("ADD COLUMN notifPromptDismissedForever INTEGER NOT NULL DEFAULT 0"))
        assertEquals(5, DefaktoDatabase.MIGRATION_5_6.startVersion)
        assertEquals(6, DefaktoDatabase.MIGRATION_5_6.endVersion)
    }

    @Test
    fun `no localized string contains an em dash`() {
        // The tax fallback label is explicitly specified with an em dash; nothing else may use one.
        val allowed = setOf("getFallbackRulesLabelFmt")
        val offenders = mutableListOf<String>()
        for (strings in listOf(AppStrings.CS, AppStrings.EN)) {
            for (method in strings.javaClass.declaredMethods) {
                if (method.name.startsWith("get") && method.returnType == String::class.java && method.name !in allowed) {
                    val value = method.invoke(strings) as String
                    if (value.contains('\u2014')) offenders.add("${strings.lang}.${method.name}: $value")
                }
            }
        }
        assertTrue(offenders.joinToString("\n"), offenders.isEmpty())
    }

    @Test
    fun `new onboarding and notification copy resolves`() {
        val cs = AppStrings.forLanguage("cs")
        assertEquals("Připomínky termínů jsou vypnuté", cs.notifCardTitle)
        assertEquals("Nastavte si formát číslování faktur, splatnost a připomínky.", cs.numberingStepSubtitle)
        assertEquals("Vyberte jazyk", cs.languageStepTitle)
        assertEquals("Vyberte datum", cs.pickDateLabel)
        assertEquals("Vyplňte prosím jméno/název firmy (nebo načtěte z ARES).", cs.fillNameMsg)
        assertEquals("Formát čísla faktury", cs.invoiceMaskLabel)
        assertEquals("Dokončit nastavení", cs.finishButton)
        assertEquals("RRRR = rok, RR = dvojčíslí roku, NNNN = pořadové číslo", cs.maskFormatHint)
        assertEquals("Přeskočit", cs.skipWord)
        assertEquals("Přihlásit se přes Google", cs.signInGoogle)
        assertEquals("Změnit složku zálohy", cs.changeBackupFolder)
        assertEquals("Použít výchozí složku Defakto", cs.useDefaultDefaktoFolder)
        val en = AppStrings.forLanguage("en")
        assertEquals("Deadline reminders are off", en.notifCardTitle)
        assertEquals("Set your invoice numbering format, default due days, and reminders.", en.numberingStepSubtitle)
        assertEquals("Invoice number format", en.invoiceMaskLabel)
        assertEquals("Finish setup", en.finishButton)
        assertEquals("Skip", en.skipWord)
    }

    @Test
    fun `drive task status strings resolve in both languages`() {
        val cs = AppStrings.forLanguage("cs")
        assertEquals("Vytvářím složku Defakto…", cs.driveTaskCreatingFolderFmt.format("Defakto"))
        assertEquals("Zálohuji databázi…", cs.driveTaskBackingUp)
        assertEquals("Synchronizuji doklad 20260001…", cs.driveTaskSyncingEntryFmt.format("20260001"))
        assertEquals("Odstraňuji smazané soubory z Disku…", cs.driveTaskCleaningDeleted)
        assertEquals("Přesouvám složky na Disku…", cs.driveTaskMovingFolders)
        assertEquals("Zkusit znovu", cs.retryNow)
        val en = AppStrings.forLanguage("en")
        assertEquals("Creating Defakto folder…", en.driveTaskCreatingFolderFmt.format("Defakto"))
        assertEquals("Backing up database…", en.driveTaskBackingUp)
        assertEquals("Syncing invoice 20260001…", en.driveTaskSyncingEntryFmt.format("20260001"))
        assertEquals("Cleaning up deleted Drive files…", en.driveTaskCleaningDeleted)
        assertEquals("Moving Drive folders…", en.driveTaskMovingFolders)
        assertEquals("Retry now", en.retryNow)
    }

    @Test
    fun `drive settings card and folder switch strings resolve`() {
        val cs = AppStrings.forLanguage("cs")
        assertEquals("Stav zálohy", cs.driveCardStatusTitle)
        assertEquals("Umístění na Google Disku", cs.driveCardLocationTitle)
        assertEquals("Obnova a lokální export", cs.driveCardRestoreTitle)
        assertEquals("Záloha je aktuální", cs.driveStatusSynced)
        assertEquals("Změny čekají na synchronizaci", cs.driveStatusPending)
        assertEquals("Právě se zálohuje…", cs.driveStatusSyncing)
        assertEquals("Synchronizace selhala", cs.driveStatusError)
        assertEquals("Jste offline", cs.driveStatusOffline)
        assertEquals("Google Disk není připojený", cs.driveStatusDisconnected)
        assertEquals("Účet:", cs.driveMetaAccount)
        assertEquals("Složka zálohy:", cs.driveMetaBackupFolder)
        assertEquals("Poslední záloha:", cs.driveMetaLastBackup)
        assertEquals("zatím nikdy", cs.driveNeverSynced)
        assertEquals("Přesunout stávající složky dokladů do nově vybrané složky na Disku?", cs.changeBackupFolderConfirmText)
        assertEquals("Exportovat lokální zálohu", cs.exportLocalBackup)
        val en = AppStrings.forLanguage("en")
        assertEquals("Backup status", en.driveCardStatusTitle)
        assertEquals("Backup location on Google Drive", en.driveCardLocationTitle)
        assertEquals("Restore & local export", en.driveCardRestoreTitle)
        assertEquals("Backup is up to date", en.driveStatusSynced)
        assertEquals("Changes waiting to sync", en.driveStatusPending)
        assertEquals("Backing up…", en.driveStatusSyncing)
        assertEquals("Sync failed", en.driveStatusError)
        assertEquals("You are offline", en.driveStatusOffline)
        assertEquals("Google Drive is not connected", en.driveStatusDisconnected)
        assertEquals("Account:", en.driveMetaAccount)
        assertEquals("Backup folder:", en.driveMetaBackupFolder)
        assertEquals("Last backup:", en.driveMetaLastBackup)
        assertEquals("never yet", en.driveNeverSynced)
        assertEquals("Move existing invoice folders to the newly selected Drive folder?", en.changeBackupFolderConfirmText)
        assertEquals("Export local backup", en.exportLocalBackup)
    }

    @Test
    fun `tax filings, figures and portal strings resolve`() {
        val cs = AppStrings.forLanguage("cs")
        assertEquals("Přehled podání a plateb", cs.taxFilingsTitle)
        assertEquals("Podáno", cs.taxFilingSubmitted)
        assertEquals("Zaplaceno", cs.taxFilingPaid)
        assertEquals("Označit vše jako podané", cs.taxMarkAllSubmitted)
        assertEquals("DPFO (daň z příjmů)", cs.taxFilingDpfo)
        assertEquals("ČSSZ (přehled OSVČ)", cs.taxFilingCssz)
        assertEquals("VZP (přehled OSVČ)", cs.taxFilingVzp)
        assertEquals("DPH (přiznání k DPH)", cs.taxFilingDph)
        assertEquals("Údaje pro podání", cs.taxFiguresTitle)
        assertEquals("Vyměřovací základ (50 %)", cs.taxFigureAssessmentBase)
        assertEquals("Doplatek VZP po zálohách", cs.taxFigureVzpShortfall)
        assertEquals("DPH (nepodáno)", cs.filingDphNotSubmitted)
        assertEquals("Moje daně / EPO", cs.taxPortalMojeDane)
        assertEquals("ČSSZ ePortál", cs.taxPortalCssz)
        assertEquals("Moje VZP", cs.taxPortalVzp)
        val en = AppStrings.forLanguage("en")
        assertEquals("Filings & Payments", en.taxFilingsTitle)
        assertEquals("Submitted", en.taxFilingSubmitted)
        assertEquals("Paid", en.taxFilingPaid)
        assertEquals("Mark all as submitted", en.taxMarkAllSubmitted)
        assertEquals("DPH (VAT return)", en.taxFilingDph)
        assertEquals("Figures for filing", en.taxFiguresTitle)
        assertEquals("Assessment base (50%)", en.taxFigureAssessmentBase)
        assertEquals("VZP shortfall after advances", en.taxFigureVzpShortfall)
        assertEquals("DPH (not submitted)", en.filingDphNotSubmitted)
        assertEquals("Moje daně / EPO", en.taxPortalMojeDane)
        assertEquals("ČSSZ ePortál", en.taxPortalCssz)
        assertEquals("Moje VZP", en.taxPortalVzp)
    }

    @Test
    fun `ui state starts with settings unloaded`() {
        assertTrue(!xyz.mp3martin.defakto.ui.UiState().isSettingsLoaded)
    }
}
