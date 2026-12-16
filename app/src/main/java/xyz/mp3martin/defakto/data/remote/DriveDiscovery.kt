package xyz.mp3martin.defakto.data.remote

/** One selectable Drive backup folder discovered during sign-in. */
data class DriveBackupCandidate(
    val folderId: String,
    val folderName: String,
    val path: String,
    val hasBackup: Boolean,
    val modifiedTime: String? = null,
    val size: Long? = null,
)

/**
 * Groups matched Drive files into one candidate per parent folder.
 * [matchedFiles] contains `defakto.db` files and standalone `Defakto` folders;
 * [folderLookup] maps folder IDs to folder metadata (including ancestors).
 */
internal fun buildDriveBackupCandidates(
    matchedFiles: List<DriveFile>,
    folderLookup: Map<String, DriveFile>,
): List<DriveBackupCandidate> {
    val lookup = LinkedHashMap<String, DriveFile>().apply {
        putAll(folderLookup)
        matchedFiles.filter { it.isFolder && it.name == DriveClient.ROOT_FOLDER }.forEach { put(it.id, it) }
    }
    val dbFiles = matchedFiles.filter { !it.isFolder && it.name == DriveClient.DB_NAME }
    val defaktoFolders = matchedFiles.filter { it.isFolder && it.name == DriveClient.ROOT_FOLDER }

    val rootNames = setOf("My Drive", "Můj disk", "Muj disk")

    fun pathFor(folderId: String): Pair<String, String>? {
        val folder = lookup[folderId] ?: return null
        val names = ArrayList<String>()
        var current: DriveFile? = folder
        val seen = HashSet<String>()
        while (current != null && seen.add(current.id)) {
            val parentId = current.parents.firstOrNull()?.takeIf { it.isNotBlank() }
            if (parentId == null) {
                // Topmost node: skip Drive's own root folder node, but keep
                // genuine top-level folders that simply lack parent metadata.
                if (current.name !in rootNames) names.add(current.name.ifBlank { "?" })
                break
            }
            names.add(current.name.ifBlank { "?" })
            if (parentId == "root") break
            current = lookup[parentId]
        }
        names.reverse()
        while (names.isNotEmpty() && names.first() in rootNames) names.removeAt(0)
        val folderName = names.lastOrNull().orEmpty()
        return folderName to (listOf("My Drive") + names).joinToString(" / ")
    }

    val candidates = LinkedHashMap<String, DriveBackupCandidate>()

    for (db in dbFiles) {
        val parentId = db.parents.firstOrNull()?.takeIf { it.isNotBlank() } ?: continue
        val resolved = pathFor(parentId)
        val folderName = lookup[parentId]?.name?.takeIf { it.isNotBlank() }
            ?: resolved?.first?.takeIf { it.isNotBlank() }
            ?: parentId
        val path = resolved?.second ?: "My Drive / $folderName"
        val candidate = DriveBackupCandidate(
            folderId = parentId,
            folderName = folderName,
            path = path,
            hasBackup = true,
            modifiedTime = db.modifiedTime,
            size = db.size,
        )
        val existing = candidates[parentId]
        if (existing == null || candidate.modifiedTime.orEmpty() > existing.modifiedTime.orEmpty()) {
            candidates[parentId] = candidate
        }
    }

    for (folder in defaktoFolders) {
        if (candidates.containsKey(folder.id)) continue
        val resolved = pathFor(folder.id)
        val folderName = folder.name.ifBlank { DriveClient.ROOT_FOLDER }
        candidates[folder.id] = DriveBackupCandidate(
            folderId = folder.id,
            folderName = folderName,
            path = resolved?.second ?: "My Drive / $folderName",
            hasBackup = false,
            modifiedTime = null,
            size = null,
        )
    }

    return candidates.values.sortedWith(
        compareByDescending<DriveBackupCandidate> { it.hasBackup }
            .thenBy { it.path.lowercase() }
    )
}
