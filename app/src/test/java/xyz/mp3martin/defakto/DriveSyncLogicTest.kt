package xyz.mp3martin.defakto

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import xyz.mp3martin.defakto.data.advancePendingDelete
import xyz.mp3martin.defakto.data.cleanupOldRootAfterMigration
import xyz.mp3martin.defakto.data.ensureNoPendingDriveDeletes
import xyz.mp3martin.defakto.data.isCancellationFailure
import xyz.mp3martin.defakto.data.migrateDriveSubfolders
import xyz.mp3martin.defakto.data.nextDeletedFolderName
import xyz.mp3martin.defakto.data.planRootSwitch
import xyz.mp3martin.defakto.data.planDrivePdfId
import xyz.mp3martin.defakto.data.planDriveSubfolder
import xyz.mp3martin.defakto.data.prepareDriveSubfolder
import xyz.mp3martin.defakto.data.syncDrivePdf
import xyz.mp3martin.defakto.data.db.Entry
import xyz.mp3martin.defakto.data.db.PendingDriveDelete
import xyz.mp3martin.defakto.data.remote.DriveApiException
import xyz.mp3martin.defakto.data.remote.DriveChildrenResult
import xyz.mp3martin.defakto.data.remote.DriveDeleteOutcome
import xyz.mp3martin.defakto.data.remote.DriveFile
import xyz.mp3martin.defakto.domain.Numbering
import java.io.IOException

class DriveSyncLogicTest {

    @Test
    fun `gap-free numbering reuses sequence after newest active invoice is deleted`() {
        // Active invoices 1..5 -> next is 6. Deleting 5 lowers active max to 4 -> next reuses 5.
        assertEquals(6, Numbering.nextGapFreeSequence(activeMax = 5))
        assertEquals(5, Numbering.nextGapFreeSequence(activeMax = 4))
        assertEquals(1, Numbering.nextGapFreeSequence(activeMax = null))
        assertEquals(1, Numbering.nextGapFreeSequence(activeMax = 0))
    }

    @Test
    fun `syncEntryToDrive guard aborts when a pending delete remains queued`() {
        val pending = listOf(
            PendingDriveDelete(
                id = 1,
                drivePdfFileId = "pdf",
                driveSubfolderId = "folder",
                folderName = "2026-12-15_20260001_Client",
            )
        )
        val error = assertThrows(IllegalStateException::class.java) {
            ensureNoPendingDriveDeletes(pending, "2026-12-15_20260001_Client")
        }
        // An unrelated pending delete does not block a different invoice folder.
        ensureNoPendingDriveDeletes(pending, "2026-12-15_20260002_Other")
        // Rows with a blank folder name still block (legacy/unknown scope).
        val blankPending = listOf(pending.first().copy(folderName = ""))
        assertThrows(IllegalStateException::class.java) {
            ensureNoPendingDriveDeletes(blankPending, "anything")
        }
        assertEquals("Pending Drive deletes incomplete", error.message)
        // No pending rows passes the guard.
        ensureNoPendingDriveDeletes(emptyList())
    }

    @Test
    fun `deleted folder name gets Deleted prefix and increments on conflicts`() = runBlocking {
        assertEquals("[Deleted] Folder", nextDeletedFolderName("Folder") { false })
        val existing = setOf("[Deleted] Folder", "[Deleted 2] Folder")
        assertEquals("[Deleted 3] Folder", nextDeletedFolderName("Folder") { it in existing })
    }

    @Test
    fun `pending delete lists folder with only invoice PDF and deletes folder atomically`() = runBlocking {
        val listed = mutableListOf<String>()
        val deletes = mutableListOf<String>()
        val row = PendingDriveDelete(
            id = 1,
            drivePdfFileId = "pdf-1",
            driveSubfolderId = "folder-1",
            folderName = "2026-12-15_20260001_Client",
        )
        val step = advancePendingDelete(
            row = row,
            delete = { id ->
                deletes.add(id)
                DriveDeleteOutcome.DELETED
            },
            listChildren = { folderId ->
                listed.add(folderId)
                DriveChildrenResult.Success(
                    listOf(DriveFile(id = "pdf-1", name = "20260001.pdf", mimeType = "application/pdf"))
                )
            },
        )
        assertEquals(listOf("folder-1"), listed)
        assertEquals(listOf("folder-1"), deletes)
        assertNull(step.row)
        assertFalse(step.retry)
    }

    @Test
    fun `pending delete lists user files then deletes PDF and archives folder`() = runBlocking {
        val calls = mutableListOf<String>()
        val renames = mutableListOf<Pair<String, String>>()
        val row = PendingDriveDelete(
            id = 2,
            drivePdfFileId = "pdf-2",
            driveSubfolderId = "folder-2",
            folderName = "2026-12-15_20260002_Client",
        )
        val step = advancePendingDelete(
            row = row,
            delete = { id ->
                calls.add(id)
                DriveDeleteOutcome.DELETED
            },
            listChildren = {
                DriveChildrenResult.Success(
                    listOf(
                        DriveFile(id = "pdf-2", name = "20260002.pdf", mimeType = "application/pdf"),
                        DriveFile(id = "user-file", name = "receipt.jpg", mimeType = "image/jpeg"),
                    )
                )
            },
            archivedNameExists = { false },
            renameFolder = { folderId, archivedName ->
                renames.add(folderId to archivedName)
                true
            },
        )
        assertEquals(listOf("pdf-2"), calls)
        assertEquals(listOf("folder-2" to "[Deleted] 2026-12-15_20260002_Client"), renames)
        assertNull(step.row)
        assertFalse(step.retry)
    }

    @Test
    fun `pending delete on 403 folder delete deletes PDF and archives with Deleted 2 name`() = runBlocking {
        val calls = mutableListOf<String>()
        val renames = mutableListOf<String>()
        val row = PendingDriveDelete(
            id = 3,
            drivePdfFileId = "pdf-3",
            driveSubfolderId = "folder-3",
            folderName = "Folder",
        )
        val step = advancePendingDelete(
            row = row,
            delete = { id ->
                calls.add(id)
                if (id == "folder-3") DriveDeleteOutcome.FORBIDDEN else DriveDeleteOutcome.DELETED
            },
            listChildren = { DriveChildrenResult.Success(emptyList()) },
            archivedNameExists = { it == "[Deleted] Folder" },
            renameFolder = { _, archivedName ->
                renames.add(archivedName)
                true
            },
        )
        assertEquals(listOf("folder-3", "pdf-3"), calls)
        assertEquals(listOf("[Deleted 2] Folder"), renames)
        assertNull(step.row)
        assertFalse(step.retry)
    }

    @Test
    fun `pending delete on listChildren 403 deletes PDF and archives folder`() = runBlocking {
        val calls = mutableListOf<String>()
        val renames = mutableListOf<String>()
        val row = PendingDriveDelete(
            id = 4,
            drivePdfFileId = "pdf-4",
            driveSubfolderId = "folder-4",
            folderName = "2026-12-15_20260004_Client",
        )
        val step = advancePendingDelete(
            row = row,
            delete = { id ->
                calls.add(id)
                DriveDeleteOutcome.DELETED
            },
            listChildren = { DriveChildrenResult.Forbidden },
            renameFolder = { _, archivedName ->
                renames.add(archivedName)
                true
            },
        )
        assertEquals(listOf("pdf-4"), calls)
        assertEquals(listOf("[Deleted] 2026-12-15_20260004_Client"), renames)
        assertNull(step.row)
        assertFalse(step.retry)
    }

    @Test
    fun `pending delete on 403 with blank folder name uses folder id as base`() = runBlocking {
        val renames = mutableListOf<String>()
        val row = PendingDriveDelete(id = 5, drivePdfFileId = null, driveSubfolderId = "folder-5", folderName = "")
        val step = advancePendingDelete(
            row = row,
            delete = { DriveDeleteOutcome.FORBIDDEN },
            listChildren = { DriveChildrenResult.Success(emptyList()) },
            renameFolder = { _, archivedName ->
                renames.add(archivedName)
                true
            },
        )
        assertEquals(listOf("[Deleted] folder-5"), renames)
        assertNull(step.row)
    }

    @Test
    fun `pending delete keeps row when folder archive rename fails`() = runBlocking {
        val row = PendingDriveDelete(
            id = 6,
            drivePdfFileId = "pdf-6",
            driveSubfolderId = "folder-6",
            folderName = "Folder",
        )
        val outcomes = ArrayDeque(listOf(DriveDeleteOutcome.FORBIDDEN, DriveDeleteOutcome.DELETED))
        val step = advancePendingDelete(
            row = row,
            delete = { outcomes.removeFirst() },
            listChildren = { DriveChildrenResult.Success(emptyList()) },
            renameFolder = { _, _ -> false },
        )
        assertTrue(step.retry)
        val remaining = requireNotNull(step.row)
        assertNull(remaining.drivePdfFileId)
        assertEquals("folder-6", remaining.driveSubfolderId)
    }

    @Test
    fun `pending delete keeps both ids when atomic folder delete retries`() = runBlocking {
        val row = PendingDriveDelete(id = 7, drivePdfFileId = "pdf-7", driveSubfolderId = "folder-7", folderName = "Folder")
        val step = advancePendingDelete(
            row = row,
            delete = { DriveDeleteOutcome.RETRY },
            listChildren = { DriveChildrenResult.Success(emptyList()) },
        )
        assertTrue(step.retry)
        assertEquals(row, step.row)
    }

    @Test
    fun `pending delete retries PDF without touching folder when PDF delete returns retry`() = runBlocking {
        val calls = mutableListOf<String>()
        val row = PendingDriveDelete(id = 8, drivePdfFileId = "pdf-8", driveSubfolderId = "folder-8")
        val step = advancePendingDelete(
            row = row,
            delete = { id ->
                calls.add(id)
                DriveDeleteOutcome.RETRY
            },
            listChildren = { DriveChildrenResult.Forbidden },
        )
        assertEquals(listOf("pdf-8"), calls)
        assertTrue(step.retry)
        assertEquals(row, step.row)
    }

    @Test
    fun `pending delete keeps row untouched when listChildren retries`() = runBlocking {
        val calls = mutableListOf<String>()
        val row = PendingDriveDelete(id = 9, drivePdfFileId = "pdf-9", driveSubfolderId = "folder-9", folderName = "Folder")
        val step = advancePendingDelete(
            row = row,
            delete = { id ->
                calls.add(id)
                DriveDeleteOutcome.DELETED
            },
            listChildren = { DriveChildrenResult.Retry },
        )
        assertTrue(step.retry)
        assertEquals(row, step.row)
        assertTrue(calls.isEmpty())
    }

    @Test
    fun `pending delete treats PDF 403 as finished before archiving folder`() = runBlocking {
        val renames = mutableListOf<String>()
        val row = PendingDriveDelete(id = 10, drivePdfFileId = "pdf-10", driveSubfolderId = "folder-10", folderName = "Folder")
        val step = advancePendingDelete(
            row = row,
            delete = { DriveDeleteOutcome.FORBIDDEN },
            listChildren = { DriveChildrenResult.Forbidden },
            renameFolder = { _, archivedName ->
                renames.add(archivedName)
                true
            },
        )
        assertEquals(listOf("[Deleted] Folder"), renames)
        assertNull(step.row)
        assertFalse(step.retry)
    }

    @Test
    fun `legacy root level pending delete deletes PDF directly`() = runBlocking {
        val calls = mutableListOf<String>()
        val row = PendingDriveDelete(id = 11, drivePdfFileId = "pdf-11", driveSubfolderId = null, folderName = "")
        val step = advancePendingDelete(
            row = row,
            delete = { id ->
                calls.add(id)
                DriveDeleteOutcome.DELETED
            },
            listChildren = { error("no folder to list") },
        )
        assertEquals(listOf("pdf-11"), calls)
        assertNull(step.row)
        assertFalse(step.retry)
    }

    @Test
    fun `planDriveSubfolder adopts existing unowned folder without creating a duplicate`() = runBlocking {
        val entry = Entry(id = "e1", displayNumber = "20260006", driveSubfolderId = null)
        val created = mutableListOf<String>()
        val result = planDriveSubfolder(
            entry = entry,
            desiredName = "2026-12-15_20260006_Client",
            invoicesFolderId = "invoices-id",
            findFolder = { parent, name ->
                if (parent == "invoices-id" && name == "2026-12-15_20260006_Client") {
                    DriveFile(id = "existing-folder", name = name)
                } else null
            },
            isFolderBound = { _, _ -> false },
            createFolder = { name, _ ->
                created.add(name)
                DriveFile(id = "new", name = name)
            },
        )
        assertEquals("existing-folder", result.driveSubfolderId)
        assertEquals("2026-12-15_20260006_Client", result.driveSubfolderName)
        assertTrue(created.isEmpty())
    }

    @Test
    fun `planDriveSubfolder creates desired name without _2 suffix when folder is bound`() = runBlocking {
        val entry = Entry(id = "e2", displayNumber = "20260007", driveSubfolderId = null)
        val created = mutableListOf<String>()
        val result = planDriveSubfolder(
            entry = entry,
            desiredName = "shared-name",
            invoicesFolderId = "invoices-id",
            findFolder = { _, name -> if (name == "shared-name") DriveFile(id = "bound-folder", name = name) else null },
            isFolderBound = { folderId, _ -> folderId == "bound-folder" },
            createFolder = { name, _ ->
                created.add(name)
                DriveFile(id = "new-folder", name = name)
            },
        )
        assertEquals(listOf("shared-name"), created)
        assertFalse(created.any { it.contains("_2") })
        assertEquals("new-folder", result.driveSubfolderId)
        assertEquals("shared-name", result.driveSubfolderName)
    }

    @Test
    fun `planDriveSubfolder creates folder when none exists`() = runBlocking {
        val entry = Entry(id = "e3", displayNumber = "20260008", driveSubfolderId = null)
        val created = mutableListOf<String>()
        val result = planDriveSubfolder(
            entry = entry,
            desiredName = "desired",
            invoicesFolderId = "invoices-id",
            findFolder = { _, _ -> null },
            isFolderBound = { _, _ -> false },
            createFolder = { name, parent ->
                created.add("$parent/$name")
                DriveFile(id = "new-folder", name = name)
            },
        )
        assertEquals(listOf("invoices-id/desired"), created)
        assertEquals("new-folder", result.driveSubfolderId)
        assertEquals("desired", result.driveSubfolderName)
    }

    @Test
    fun `prepareDriveSubfolder recovers from 404 rename by clearing stale ids and recreating folder`() = runBlocking {
        val entry = Entry(
            id = "e4",
            displayNumber = "20260001",
            driveSubfolderId = "stale-folder",
            driveSubfolderName = "old-name",
            drivePdfFileId = "stale-pdf",
        )
        val created = mutableListOf<String>()
        val result = prepareDriveSubfolder(
            entry = entry,
            desiredName = "new-name",
            invoicesFolderId = "invoices-id",
            findFolder = { _, _ -> null },
            isFolderBound = { _, _ -> false },
            createFolder = { name, _ ->
                created.add(name)
                DriveFile(id = "recreated-folder", name = name)
            },
            renameFolder = { _, _ -> throw DriveApiException(httpCode = 404, message = "404: Not found") },
        )
        assertEquals(listOf("new-name"), created)
        assertEquals("recreated-folder", result.driveSubfolderId)
        assertEquals("new-name", result.driveSubfolderName)
        assertNull(result.drivePdfFileId)
    }

    @Test
    fun `syncDrivePdf recovers from 404 update by clearing stale pdf id and uploading cleanly`() = runBlocking {
        val entry = Entry(
            id = "e5",
            displayNumber = "20260001",
            driveSubfolderId = "folder-5",
            drivePdfFileId = "stale-pdf",
        )
        val bytes = byteArrayOf(1, 2, 3)
        val updated = mutableListOf<String>()
        val uploaded = mutableListOf<String>()
        val result = syncDrivePdf(
            entry = entry,
            pdfName = "20260001.pdf",
            pdfBytes = bytes,
            findFile = { _, _ -> null },
            isPdfBound = { _, _ -> false },
            updateFile = { fileId, _ ->
                updated.add(fileId)
                throw DriveApiException(httpCode = 404, message = "404: Not found")
            },
            uploadFile = { folderId, _ ->
                uploaded.add(folderId)
                "fresh-pdf"
            },
            recreateFolder = { error("folder recreation should not be needed") },
        )
        assertEquals(listOf("stale-pdf"), updated)
        assertEquals(listOf("folder-5"), uploaded)
        assertEquals("fresh-pdf", result.drivePdfFileId)
    }

    @Test
    fun `syncDrivePdf recreates folder and uploads when folder was deleted`() = runBlocking {
        val entry = Entry(
            id = "e6",
            displayNumber = "20260002",
            driveSubfolderId = "stale-folder",
            driveSubfolderName = "old",
            drivePdfFileId = null,
        )
        val bytes = byteArrayOf(4, 5)
        val uploadFolders = mutableListOf<String>()
        var recreated = 0
        val result = syncDrivePdf(
            entry = entry,
            pdfName = "20260002.pdf",
            pdfBytes = bytes,
            findFile = { _, _ -> null },
            isPdfBound = { _, _ -> false },
            updateFile = { _, _ -> error("no existing PDF to update") },
            uploadFile = { folderId, _ ->
                uploadFolders.add(folderId)
                if (folderId == "stale-folder") {
                    throw DriveApiException(httpCode = 404, message = "404: Not found")
                }
                "fresh-pdf"
            },
            recreateFolder = {
                recreated++
                entry.copy(driveSubfolderId = "recreated-folder", driveSubfolderName = "2026-12-15_20260002_Client")
            },
        )
        assertEquals(1, recreated)
        assertEquals(listOf("stale-folder", "recreated-folder"), uploadFolders)
        assertEquals("recreated-folder", result.driveSubfolderId)
        assertEquals("fresh-pdf", result.drivePdfFileId)
    }

    @Test
    fun `root switch prompts restore before migrating when target already has defakto db`() {
        val conflict = planRootSwitch(oldRootId = "old-root", newRootId = "new-root", existingDbFileId = "db-file")
        assertTrue(conflict.promptRestore)
        assertFalse(conflict.migrateFolders)

        val clean = planRootSwitch(oldRootId = "old-root", newRootId = "new-root", existingDbFileId = null)
        assertFalse(clean.promptRestore)
        assertTrue(clean.migrateFolders)

        val same = planRootSwitch(oldRootId = "old-root", newRootId = "old-root", existingDbFileId = "db-file")
        assertFalse(same.promptRestore)
        assertFalse(same.migrateFolders)

        val firstLink = planRootSwitch(oldRootId = null, newRootId = "new-root", existingDbFileId = null)
        assertFalse(firstLink.promptRestore)
        assertFalse(firstLink.migrateFolders)
    }

    @Test
    fun `root migration moves folders and clears stale ids with requeue on 404`() = runBlocking {
        val entries = listOf(
            Entry(id = "e1", displayNumber = "20260001", driveSubfolderId = "folder-1", drivePdfFileId = "pdf-1"),
            Entry(id = "e2", displayNumber = "20260002", driveSubfolderId = "folder-2", drivePdfFileId = "pdf-2"),
            Entry(id = "e3", displayNumber = "20260003", driveSubfolderId = null),
        )
        val moves = mutableListOf<Triple<String, String, String>>()
        val cleared = mutableListOf<String>()
        val requeued = mutableListOf<String>()
        val result = migrateDriveSubfolders(
            entries = entries,
            oldInvoicesId = "old-invoices",
            newInvoicesId = "new-invoices",
            moveItem = { fileId, oldParent, newParent ->
                moves.add(Triple(fileId, oldParent, newParent))
                if (fileId == "folder-2") {
                    throw DriveApiException(httpCode = 404, message = "404: Not found")
                }
            },
            clearDriveIds = { entry -> cleared.add(entry.id) },
            enqueuePdfSync = { entryId -> requeued.add(entryId) },
        )
        assertEquals(
            listOf(
                Triple("folder-1", "old-invoices", "new-invoices"),
                Triple("folder-2", "old-invoices", "new-invoices"),
            ),
            moves,
        )
        assertEquals(listOf("e2"), cleared)
        assertEquals(listOf("e2"), requeued)
        assertEquals(1, result.moved)
        assertEquals(1, result.requeued)
    }

    @Test
    fun `root migration requeues when old invoices parent id is unknown`() = runBlocking {
        val cleared = mutableListOf<String>()
        val requeued = mutableListOf<String>()
        var moveCalls = 0
        val result = migrateDriveSubfolders(
            entries = listOf(Entry(id = "e1", displayNumber = "20260001", driveSubfolderId = "folder-1")),
            oldInvoicesId = null,
            newInvoicesId = "new-invoices",
            moveItem = { _, _, _ -> moveCalls++ },
            clearDriveIds = { entry -> cleared.add(entry.id) },
            enqueuePdfSync = { entryId -> requeued.add(entryId) },
        )
        assertEquals(0, moveCalls)
        assertEquals(listOf("e1"), cleared)
        assertEquals(listOf("e1"), requeued)
        assertEquals(1, result.requeued)
    }

    @Test
    fun `old default Defakto root cleanup deletes stale db, empty Invoices and empty root`() = runBlocking {
        val deleted = mutableListOf<String>()
        val result = cleanupOldRootAfterMigration(
            oldRootId = "old-defakto",
            oldRootName = "Defakto",
            oldInvoicesId = "old-invoices",
            findDb = { parentId, name ->
                if (parentId == "old-defakto" && name == "defakto.db") DriveFile(id = "old-db", name = name) else null
            },
            deleteFile = { id ->
                deleted.add(id)
                DriveDeleteOutcome.DELETED
            },
        )
        assertEquals(listOf("old-db", "old-invoices", "old-defakto"), deleted)
        assertTrue(result.deletedDb)
        assertTrue(result.deletedInvoices)
        assertTrue(result.deletedRoot)
        assertTrue(result.completed)
    }

    @Test
    fun `old root cleanup treats 403 as safe and keeps folders with user files`() = runBlocking {
        val deleted = mutableListOf<String>()
        val result = cleanupOldRootAfterMigration(
            oldRootId = "old-defakto",
            oldRootName = "Defakto",
            oldInvoicesId = "old-invoices",
            findDb = { _, _ -> DriveFile(id = "old-db", name = "defakto.db") },
            deleteFile = { id ->
                deleted.add(id)
                when (id) {
                    "old-db" -> DriveDeleteOutcome.DELETED
                    else -> DriveDeleteOutcome.FORBIDDEN
                }
            },
        )
        assertEquals(listOf("old-db", "old-invoices", "old-defakto"), deleted)
        assertTrue(result.deletedDb)
        assertFalse(result.deletedInvoices)
        assertFalse(result.deletedRoot)
        assertTrue(result.completed)
    }

    @Test
    fun `old root cleanup stays pending for retryable delete outcomes`() = runBlocking {
        val result = cleanupOldRootAfterMigration(
            oldRootId = "old-defakto",
            oldRootName = "Defakto",
            oldInvoicesId = "old-invoices",
            findDb = { _, _ -> DriveFile(id = "old-db", name = "defakto.db") },
            deleteFile = { DriveDeleteOutcome.RETRY },
        )
        assertFalse(result.deletedDb)
        assertFalse(result.deletedInvoices)
        assertFalse(result.deletedRoot)
        assertFalse(result.completed)
    }

    @Test
    fun `cancellation failures are detected for coroutine and okhttp cancellation`() {
        assertTrue(isCancellationFailure(CancellationException("cancelled")))
        assertTrue(isCancellationFailure(IOException("Canceled")))
        assertTrue(isCancellationFailure(IOException("call canceled")))
        assertFalse(isCancellationFailure(IOException("connection reset")))
        assertFalse(isCancellationFailure(IllegalStateException("boom")))
    }

    @Test
    fun `old custom backup root folder is preserved during cleanup`() = runBlocking {
        val deleted = mutableListOf<String>()
        val result = cleanupOldRootAfterMigration(
            oldRootId = "custom-osvc-root",
            oldRootName = "OSVČ",
            oldInvoicesId = "old-invoices",
            findDb = { _, _ -> DriveFile(id = "old-db", name = "defakto.db") },
            deleteFile = { id ->
                deleted.add(id)
                DriveDeleteOutcome.DELETED
            },
        )
        assertEquals(listOf("old-db", "old-invoices"), deleted)
        assertTrue(result.deletedDb)
        assertTrue(result.deletedInvoices)
        assertFalse(result.deletedRoot)
        assertTrue(result.completed)
        assertFalse("custom-osvc-root" in deleted)
    }

    @Test
    fun `planDrivePdfId adopts unowned existing PDF and skips owned one`() = runBlocking {
        val entry = Entry(id = "e7", displayNumber = "20260006", driveSubfolderId = "folder-a", drivePdfFileId = null)
        val adopted = planDrivePdfId(
            entry = entry,
            pdfName = "20260006.pdf",
            findFile = { parent, name ->
                if (parent == "folder-a" && name == "20260006.pdf") DriveFile(id = "pdf-existing", name = name) else null
            },
            isPdfBound = { _, _ -> false },
        )
        assertEquals("pdf-existing", adopted)
        val ignored = planDrivePdfId(
            entry = entry,
            pdfName = "20260006.pdf",
            findFile = { _, name -> DriveFile(id = "pdf-owned", name = name) },
            isPdfBound = { fileId, _ -> fileId == "pdf-owned" },
        )
        assertNull(ignored)
    }
}
