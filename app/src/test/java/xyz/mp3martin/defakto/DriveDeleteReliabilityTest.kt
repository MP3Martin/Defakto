package xyz.mp3martin.defakto

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import xyz.mp3martin.defakto.data.advancePendingDelete
import xyz.mp3martin.defakto.data.pendingDeleteFlushWithoutDriveResult
import xyz.mp3martin.defakto.data.pendingDriveDeleteFromEntrySnapshot
import xyz.mp3martin.defakto.data.db.Entry
import xyz.mp3martin.defakto.data.db.PendingDriveDelete
import xyz.mp3martin.defakto.data.remote.DriveChildrenResult
import xyz.mp3martin.defakto.data.remote.DriveDeleteOutcome
import xyz.mp3martin.defakto.data.remote.DriveFile

class DriveDeleteReliabilityTest {

    @Test
    fun `room checkpoint clears pdf id before folder archive rename runs`() = runBlocking {
        val row = PendingDriveDelete(
            id = 8,
            drivePdfFileId = "pdf-8",
            driveSubfolderId = "folder-8",
            folderName = "2026-12-16_20260001_Client",
        )
        var roomRow = row
        val calls = mutableListOf<String>()
        val step = advancePendingDelete(
            row = row,
            delete = { fileId ->
                assertEquals("pdf-8", fileId)
                calls.add("delete-pdf")
                DriveDeleteOutcome.DELETED
            },
            listChildren = {
                DriveChildrenResult.Success(
                    listOf(DriveFile(id = "user-file", name = "photo.jpg", mimeType = "image/jpeg"))
                )
            },
            checkpoint = { updated ->
                roomRow = updated
                calls.add("checkpoint roomPdf=${updated.drivePdfFileId} roomFolder=${updated.driveSubfolderId}")
            },
            renameFolder = { _, _ ->
                calls.add("rename-folder roomPdf=${roomRow.drivePdfFileId}")
                true
            },
        )
        assertEquals(
            listOf(
                "delete-pdf",
                "checkpoint roomPdf=null roomFolder=folder-8",
                "rename-folder roomPdf=null",
            ),
            calls,
        )
        assertNull(roomRow.drivePdfFileId)
        assertEquals("folder-8", roomRow.driveSubfolderId)
        assertNull(step.row)
        assertFalse(step.retry)
    }

    @Test
    fun `flush retries instead of dropping queued rows when signed in but drive client is null`() {
        val rows = listOf(
            PendingDriveDelete(
                id = 9,
                drivePdfFileId = "pdf-9",
                driveSubfolderId = "folder-9",
                folderName = "2026-12-16_20260002_Client",
            )
        )
        assertFalse(pendingDeleteFlushWithoutDriveResult(rows, "user@example.com"))
        assertTrue(pendingDeleteFlushWithoutDriveResult(rows, null))
        assertTrue(pendingDeleteFlushWithoutDriveResult(rows, "   "))
        assertTrue(pendingDeleteFlushWithoutDriveResult(emptyList(), "user@example.com"))
    }

    @Test
    fun `smartDelete snapshot prefers fresh database drive ids over stale ui entry`() {
        val staleUiEntry = Entry(
            id = "entry-1",
            displayNumber = "20260003",
            drivePdfFileId = "old-pdf",
            driveSubfolderId = "old-folder",
            driveSubfolderName = "old-folder-name",
        )
        val freshDbEntry = Entry(
            id = "entry-1",
            displayNumber = "20260003",
            drivePdfFileId = "fresh-pdf",
            driveSubfolderId = "fresh-folder",
            driveSubfolderName = "2026-12-16_20260003_Client",
        )
        val pending = pendingDriveDeleteFromEntrySnapshot(staleUiEntry, freshDbEntry)!!
        assertEquals("fresh-pdf", pending.drivePdfFileId)
        assertEquals("fresh-folder", pending.driveSubfolderId)
        assertEquals("2026-12-16_20260003_Client", pending.folderName)

        val blankFreshDbEntry = freshDbEntry.copy(
            drivePdfFileId = "",
            driveSubfolderId = "   ",
            driveSubfolderName = "",
        )
        val fallback = pendingDriveDeleteFromEntrySnapshot(staleUiEntry, blankFreshDbEntry)!!
        assertEquals("old-pdf", fallback.drivePdfFileId)
        assertEquals("old-folder", fallback.driveSubfolderId)
        assertEquals("old-folder-name", fallback.folderName)

        assertNull(
            pendingDriveDeleteFromEntrySnapshot(
                staleUiEntry.copy(drivePdfFileId = null, driveSubfolderId = null),
                null,
            )
        )
    }
}
