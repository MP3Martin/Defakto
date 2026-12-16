package xyz.mp3martin.defakto

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import xyz.mp3martin.defakto.data.remote.DriveClient
import xyz.mp3martin.defakto.data.remote.DriveFile
import xyz.mp3martin.defakto.data.remote.buildDriveBackupCandidates

class DriveDiscoveryTest {

    private fun folder(id: String, name: String, parent: String) = DriveFile(
        id = id,
        name = name,
        mimeType = DriveClient.FOLDER_MIME,
        parents = listOf(parent),
    )

    private fun db(id: String, parent: String, modified: String?, size: Long?) = DriveFile(
        id = id,
        name = DriveClient.DB_NAME,
        mimeType = "application/x-sqlite3",
        parents = listOf(parent),
        modifiedTime = modified,
        size = size,
    )

    @Test
    fun `groups backups by folder and merges empty Defakto folders`() {
        val custom = folder("custom", "CustomFolder", "root")
        val defaultFolder = folder("defakto", DriveClient.ROOT_FOLDER, "root")
        val dbFile = db("db1", "custom", "2026-12-16T10:00:00Z", 123456)
        val matched = listOf(
            dbFile,
            defaultFolder,
            folder("another", DriveClient.ROOT_FOLDER, "root"),
        )
        val lookup = mapOf(
            "custom" to custom,
            "defakto" to defaultFolder,
            "another" to matched.last(),
        )

        val candidates = buildDriveBackupCandidates(matched, lookup)

        assertEquals(3, candidates.size)
        assertTrue(candidates.first().hasBackup)
        assertEquals("custom", candidates.first().folderId)
        assertEquals("My Drive / CustomFolder", candidates.first().path)
        assertEquals("2026-12-16T10:00:00Z", candidates.first().modifiedTime)
        assertEquals(123456L, candidates.first().size)
        assertEquals(2, candidates.count { !it.hasBackup })
        assertTrue(candidates.all { it.path.startsWith("My Drive / ") })
    }

    @Test
    fun `deduplicates multiple db files in same folder by newest modified time`() {
        val custom = folder("custom", "CustomFolder", "root")
        val older = db("db-old", "custom", "2026-12-10T10:00:00Z", 1000)
        val newer = db("db-new", "custom", "2026-12-15T10:00:00Z", 2000)

        val candidates = buildDriveBackupCandidates(
            matchedFiles = listOf(older, newer),
            folderLookup = mapOf("custom" to custom),
        )

        assertEquals(1, candidates.size)
        assertEquals("2026-12-15T10:00:00Z", candidates.single().modifiedTime)
        assertEquals(2000L, candidates.single().size)
    }

    @Test
    fun `merges Defakto folder that contains a backup into one candidate`() {
        val defakto = folder("defakto", DriveClient.ROOT_FOLDER, "root")
        val dbFile = db("db1", "defakto", "2026-12-16T10:00:00Z", 500)

        val candidates = buildDriveBackupCandidates(
            matchedFiles = listOf(dbFile, defakto),
            folderLookup = mapOf("defakto" to defakto),
        )

        assertEquals(1, candidates.size)
        val candidate = candidates.single()
        assertTrue(candidate.hasBackup)
        assertEquals("defakto", candidate.folderId)
        assertEquals("My Drive / Defakto", candidate.path)
        assertFalse(candidate.path.contains("null"))
    }

    @Test
    fun `does not duplicate My Drive when ancestor lookup includes root node`() {
        val driveRoot = DriveFile(
            id = "drive-root-id",
            name = "My Drive",
            mimeType = DriveClient.FOLDER_MIME,
            parents = emptyList(),
        )
        val work = folder("work", "!WORK", "drive-root-id")
        val osvc = folder("osvc", "OSVČ", "work")
        val dbFile = db("db1", "osvc", "2026-12-16T10:00:00Z", 1000)

        val candidates = buildDriveBackupCandidates(
            matchedFiles = listOf(dbFile),
            folderLookup = mapOf("drive-root-id" to driveRoot, "work" to work, "osvc" to osvc),
        )

        val candidate = candidates.single()
        assertEquals("My Drive / !WORK / OSVČ", candidate.path)
        assertFalse(candidate.path.startsWith("My Drive / My Drive"))
    }

    @Test
    fun `formats root-level folder path without duplicate root name`() {
        val rootNode = DriveFile(
            id = "drive-root-id",
            name = "Můj disk",
            mimeType = DriveClient.FOLDER_MIME,
            parents = emptyList(),
        )
        val defakto = folder("defakto", DriveClient.ROOT_FOLDER, "drive-root-id")

        val candidates = buildDriveBackupCandidates(
            matchedFiles = listOf(defakto),
            folderLookup = mapOf("drive-root-id" to rootNode, "defakto" to defakto),
        )

        assertEquals("My Drive / Defakto", candidates.single().path)
    }

    @Test
    fun `resolves nested custom folder path through ancestor lookup`() {
        val parent = folder("parent", "Parent", "root")
        val child = folder("child", "CustomFolder", "parent")
        val dbFile = db("db1", "child", "2026-12-16T10:00:00Z", 777)

        val candidates = buildDriveBackupCandidates(
            matchedFiles = listOf(dbFile),
            folderLookup = mapOf("parent" to parent, "child" to child),
        )

        val candidate = candidates.single()
        assertEquals("child", candidate.folderId)
        assertEquals("CustomFolder", candidate.folderName)
        assertEquals("My Drive / Parent / CustomFolder", candidate.path)
    }
}
