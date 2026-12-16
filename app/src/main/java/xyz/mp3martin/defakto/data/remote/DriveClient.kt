package xyz.mp3martin.defakto.data.remote

import android.util.Log
import org.json.JSONObject
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import kotlinx.serialization.json.add
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import xyz.mp3martin.defakto.data.isCancellationFailure
import java.util.concurrent.TimeUnit

const val DRIVE_LOG_TAG = "DefaktoDrive"

/** Outcome of a Drive delete attempt for the offline delete queue. */
enum class DriveDeleteOutcome { DELETED, NOT_FOUND, FORBIDDEN, RETRY }

/** Result of listing the direct children of a Drive folder for safe deletion. */
sealed class DriveChildrenResult {
    data class Success(val children: List<DriveFile>) : DriveChildrenResult()
    data object NotFound : DriveChildrenResult()
    data object Forbidden : DriveChildrenResult()
    data object Retry : DriveChildrenResult()
}

/** Structured Google Drive API error carrying HTTP status and parsed API details. */
class DriveApiException(
    val httpCode: Int,
    val apiReason: String? = null,
    val apiMessage: String? = null,
    val driveApiDisabled: Boolean = false,
    message: String,
) : Exception(message)

data class DriveErrorInfo(
    val apiMessage: String?,
    val reason: String?,
    val status: String?,
    val driveApiDisabled: Boolean,
)

/** Parses Google's JSON error envelope (error.message, errors[].reason, details[].reason, error.status). */
fun parseDriveErrorInfo(body: String): DriveErrorInfo {
    if (body.isBlank()) return DriveErrorInfo(null, null, null, false)
    return runCatching {
        val root = JSONObject(body)
        val error = root.optJSONObject("error")
        if (error != null) {
            val message = error.optString("message").trim().takeIf { it.isNotEmpty() && it != "null" }
            val status = error.optString("status").trim().takeIf { it.isNotEmpty() && it != "null" }
            var reason: String? = null
            val errors = error.optJSONArray("errors")
            if (errors != null) {
                for (i in 0 until errors.length()) {
                    val item = errors.optJSONObject(i) ?: continue
                    val value = item.optString("reason").trim()
                    if (value.isNotEmpty() && value != "null") {
                        reason = value
                        break
                    }
                }
            }
            var detailReason: String? = null
            val details = error.optJSONArray("details")
            if (details != null) {
                for (i in 0 until details.length()) {
                    val item = details.optJSONObject(i) ?: continue
                    val value = item.optString("reason").trim()
                    if (value.isNotEmpty() && value != "null") {
                        detailReason = value
                        if (value.equals("SERVICE_DISABLED", ignoreCase = true) ||
                            value.equals("accessNotConfigured", ignoreCase = true)
                        ) break
                    }
                }
            }
            val effectiveReason = reason ?: detailReason
            val lowerMessage = message?.lowercase().orEmpty()
            val disabled = effectiveReason.equals("accessNotConfigured", ignoreCase = true) ||
                detailReason.equals("SERVICE_DISABLED", ignoreCase = true) ||
                "has not been used in project" in lowerMessage ||
                "accessnotconfigured" in lowerMessage ||
                ("google drive api" in lowerMessage && "disabled" in lowerMessage)
            DriveErrorInfo(message, effectiveReason, status, disabled)
        } else {
            val message = root.optString("error_description").trim().takeIf { it.isNotEmpty() && it != "null" }
                ?: root.optString("error").trim().takeIf { it.isNotEmpty() && it != "null" }
            DriveErrorInfo(message, null, null, false)
        }
    }.getOrDefault(DriveErrorInfo(null, null, null, false))
}

data class DriveFile(
    val id: String,
    val name: String,
    val mimeType: String = "",
    val modifiedTime: String? = null,
    val size: Long? = null,
    val parents: List<String> = emptyList(),
    val md5Checksum: String? = null,
    val appProperties: Map<String, String> = emptyMap(),
) {
    val isFolder: Boolean get() = mimeType == "application/vnd.google-apps.folder"
}

@Serializable
private data class DriveFileDto(
    val id: String = "",
    val name: String = "",
    val mimeType: String = "",
    val modifiedTime: String? = null,
    val size: String? = null,
    val parents: List<String> = emptyList(),
    val md5Checksum: String? = null,
    val appProperties: Map<String, String>? = null,
)

private fun DriveFileDto.toDriveFile(): DriveFile = DriveFile(
    id = id,
    name = name,
    mimeType = mimeType,
    modifiedTime = modifiedTime,
    size = size?.toLongOrNull(),
    parents = parents,
    md5Checksum = md5Checksum,
    appProperties = appProperties.orEmpty(),
)

@Serializable
private data class DriveListDto(val files: List<DriveFileDto> = emptyList())

/**
 * Google Drive REST API v3 client (non-sensitive `drive.file` scope bearer token).
 * Manages only files/folders created by Defakto or picked by the user
 * (the Defakto backup root, defakto.db, and Invoices/).
 */
class DriveClient(
    private val tokenProvider: suspend () -> String?,
    private val refreshAccessToken: suspend (String) -> String? = { null },
    private val languageProvider: suspend () -> String = { "cs" },
    private val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build(),
    private val json: Json = Json { ignoreUnknownKeys = true },
) {
    private class UnauthorizedTokenException(val usedToken: String) : Exception()

    private fun reauthMessage(en: Boolean): String =
        if (en) "Google Drive sign-in expired or permission was revoked. Open Settings -> Google Drive backup and sign in again."
        else "Přihlášení k Google Disku vypršelo nebo bylo odvoláno oprávnění. Otevřete Nastavení -> Google Drive záloha a přihlaste se znovu."

    private suspend fun obtainToken(): String {
        val en = languageProvider() == "en"
        val provided = try {
            tokenProvider()
        } catch (e: DriveReauthRequiredException) {
            Log.e(DRIVE_LOG_TAG, "Google Drive token requires re-sign-in: ${e.message}", e)
            throw DriveReauthRequiredException(reauthMessage(en), e)
        } catch (e: Throwable) {
            Log.e(DRIVE_LOG_TAG, "Acquiring Google Drive access token failed: ${e.message}", e)
            throw IllegalStateException(
                if (en) "401: Google Drive authorization failed (${e.message ?: e.javaClass.simpleName})"
                else "401: Autorizace Google Disku se nezdařila (${e.message ?: e.javaClass.simpleName})",
                e,
            )
        }
        return provided ?: throw DriveApiException(
            httpCode = 401,
            apiReason = "NOT_SIGNED_IN",
            apiMessage = null,
            driveApiDisabled = false,
            message = if (en) "401: Unauthorized. You are not signed in to Google Drive."
            else "401: Neautorizováno. Nejste přihlášeni ke Google Disku.",
        )
    }

    private suspend fun refreshAfterUnauthorized(staleToken: String): String {
        val en = languageProvider() == "en"
        val refreshed = try {
            refreshAccessToken(staleToken)
        } catch (e: DriveReauthRequiredException) {
            Log.e(DRIVE_LOG_TAG, "Refreshing Google Drive token requires re-sign-in: ${e.message}", e)
            throw DriveReauthRequiredException(reauthMessage(en), e)
        } catch (e: Throwable) {
            Log.e(DRIVE_LOG_TAG, "Refreshing Google Drive access token failed: ${e.message}", e)
            throw e
        }
        return refreshed?.takeIf { it.isNotBlank() }
            ?: throw DriveReauthRequiredException(reauthMessage(en))
    }

    /** Runs [block] with a bearer token and retries once with a refreshed token after HTTP 401. */
    private suspend fun <T> withAccessToken(block: suspend (String) -> T): T {
        val initialToken = obtainToken()
        return try {
            block(initialToken)
        } catch (e: UnauthorizedTokenException) {
            val refreshed = refreshAfterUnauthorized(e.usedToken)
            try {
                block(refreshed)
            } catch (e2: UnauthorizedTokenException) {
                val en = languageProvider() == "en"
                throw DriveApiException(
                    httpCode = 401,
                    apiReason = "REAUTH_REQUIRED",
                    apiMessage = null,
                    driveApiDisabled = false,
                    message = "401: ${reauthMessage(en)}",
                )
            }
        }
    }

    private fun authorized(url: String, token: String): Request.Builder =
        Request.Builder().url(url).header("Authorization", "Bearer $token")

    /** Builds a DriveApiException with the parsed Google JSON error reason/code included in the message. */
    private suspend fun buildDriveException(code: Int, body: String): DriveApiException {
        val parsed = parseDriveErrorInfo(body)
        val en = languageProvider() == "en"
        val fallback = when (code) {
            401 -> if (en) "Unauthorized" else "Neautorizováno"
            403 -> if (en) "Permission denied" else "Přístup odepřen"
            404 -> if (en) "Not found" else "Nenalezeno"
            429 -> if (en) "Too many requests" else "Příliš mnoho požadavků"
            in 500..599 -> if (en) "Google Drive server error" else "Chyba serveru Google Disku"
            else -> if (en) "Request failed" else "Požadavek se nezdařil"
        }
        val reasonText = when {
            parsed.driveApiDisabled -> if (en) "Google Drive API is disabled" else "Google Drive API není zapnuté"
            parsed.apiMessage != null -> parsed.apiMessage
            parsed.reason != null -> parsed.reason
            parsed.status != null -> parsed.status
            else -> fallback
        }
        return DriveApiException(
            httpCode = code,
            apiReason = parsed.reason,
            apiMessage = parsed.apiMessage,
            driveApiDisabled = parsed.driveApiDisabled,
            message = "$code: $reasonText",
        )
    }

    private suspend fun executeText(buildRequest: (String) -> Request): String = withAccessToken { token ->
        val request = buildRequest(token)
        try {
            http.newCall(request).execute().use { resp ->
                val body = resp.body.string()
                if (!resp.isSuccessful) {
                    if (resp.code == 401) throw UnauthorizedTokenException(token)
                    val error = buildDriveException(resp.code, body)
                    Log.e(DRIVE_LOG_TAG, "Drive API request failed (${request.method} ${request.url}): ${error.message}", error)
                    throw error
                }
                body
            }
        } catch (e: UnauthorizedTokenException) {
            throw e
        } catch (e: DriveApiException) {
            throw e
        } catch (e: Throwable) {
            Log.e(DRIVE_LOG_TAG, "Drive API request failed (${request.method} ${request.url})", e)
            throw e
        }
    }

    private fun q(value: String): String = value.replace("'", "\\'")

    suspend fun listChildrenOrEmpty(folderId: String?, foldersOnly: Boolean = false): List<DriveFile> {
        val query = if (folderId == null) {
            "mimeType = 'application/vnd.google-apps.folder' and trashed = false and 'root' in parents"
        } else {
            "'${q(folderId)}' in parents and trashed = false" +
                if (foldersOnly) " and mimeType = 'application/vnd.google-apps.folder'" else ""
        }
        val url = "https://www.googleapis.com/drive/v3/files" +
            "?q=${java.net.URLEncoder.encode(query, "UTF-8")}" +
            "&fields=files(id,name,mimeType,modifiedTime,size,parents,md5Checksum,appProperties)&pageSize=200&orderBy=name&supportsAllDrives=true&includeItemsFromAllDrives=true"
        val body = executeText { token -> authorized(url, token).get().build() }
        val dto = json.decodeFromString<DriveListDto>(body)
        return dto.files.map { it.toDriveFile() }
    }

    /**
     * Lists direct children of [folderId] for safe delete classification.
     * HTTP 404/403 are reported explicitly so callers can distinguish a gone
     * folder from a protected folder; transient failures return [DriveChildrenResult.Retry].
     */
    suspend fun listChildren(folderId: String): DriveChildrenResult {
        val query = "'${q(folderId)}' in parents and trashed = false"
        val url = "https://www.googleapis.com/drive/v3/files" +
            "?q=${java.net.URLEncoder.encode(query, "UTF-8")}" +
            "&fields=files(id,name,mimeType)&pageSize=1000&supportsAllDrives=true&includeItemsFromAllDrives=true"
        return try {
            withAccessToken { token ->
                val request = authorized(url, token).get().build()
                try {
                    http.newCall(request).execute().use { resp ->
                        val code = resp.code
                        when {
                            resp.isSuccessful -> {
                                val body = resp.body.string()
                                val dto = json.decodeFromString<DriveListDto>(body)
                                DriveChildrenResult.Success(dto.files.map { it.toDriveFile() })
                            }
                            code == 404 -> DriveChildrenResult.NotFound
                            code == 403 -> DriveChildrenResult.Forbidden
                            code == 401 -> throw UnauthorizedTokenException(token)
                            else -> {
                                val error = buildDriveException(code, resp.body.string())
                                Log.e(DRIVE_LOG_TAG, "Drive listChildren failed (${request.url}): ${error.message}", error)
                                DriveChildrenResult.Retry
                            }
                        }
                    }
                } catch (e: UnauthorizedTokenException) {
                    throw e
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    if (isCancellationFailure(e)) throw e
                    Log.e(DRIVE_LOG_TAG, "Drive listChildren failed (folderId=$folderId)", e)
                    DriveChildrenResult.Retry
                }
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: DriveReauthRequiredException) {
            throw e
        } catch (e: Throwable) {
            if (isCancellationFailure(e)) throw e
            Log.e(DRIVE_LOG_TAG, "Drive listChildren failed (folderId=$folderId)", e)
            DriveChildrenResult.Retry
        }
    }

    suspend fun findByName(parentId: String, name: String): DriveFile? {
        val query = "'${q(parentId)}' in parents and name = '${q(name)}' and trashed = false"
        val url = "https://www.googleapis.com/drive/v3/files" +
            "?q=${java.net.URLEncoder.encode(query, "UTF-8")}" +
            "&fields=files(id,name,mimeType,modifiedTime,size,parents,md5Checksum,appProperties)&pageSize=10&supportsAllDrives=true&includeItemsFromAllDrives=true"
        val body = executeText { token -> authorized(url, token).get().build() }
        val dto = json.decodeFromString<DriveListDto>(body)
        return dto.files.firstOrNull()?.toDriveFile()
    }

    suspend fun findFile(parentId: String, name: String): DriveFile? = findByName(parentId, name)

    suspend fun getFileMetadata(fileId: String): DriveFile? = getFile(fileId)

    suspend fun getFile(fileId: String): DriveFile? = try {
        val url = "https://www.googleapis.com/drive/v3/files/$fileId?fields=id,name,mimeType,modifiedTime,size,parents,md5Checksum,appProperties&supportsAllDrives=true"
        val body = executeText { token -> authorized(url, token).get().build() }
        val dto = json.decodeFromString<DriveFileDto>(body)
        dto.toDriveFile()
    } catch (e: DriveReauthRequiredException) {
        throw e
    } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
    } catch (_: Throwable) {
        null
    }

    /**
     * Searches Drive for existing defakto.db files and Defakto folders, resolves
     * their parent paths, and returns one candidate per folder.
     */
    suspend fun discoverDriveBackups(): List<DriveBackupCandidate> {
        val query = "(name = '${q(DB_NAME)}' or (name = '${q(ROOT_FOLDER)}' and mimeType = '${FOLDER_MIME}')) and trashed = false"
        val url = "https://www.googleapis.com/drive/v3/files" +
            "?q=${java.net.URLEncoder.encode(query, "UTF-8")}" +
            "&fields=files(id,name,mimeType,parents,modifiedTime,size)&pageSize=200&supportsAllDrives=true&includeItemsFromAllDrives=true"
        val body = executeText { token -> authorized(url, token).get().build() }
        val dto = json.decodeFromString<DriveListDto>(body)
        val matched = dto.files.map { it.toDriveFile() }
        val folderLookup = LinkedHashMap<String, DriveFile>()
        matched.filter { it.isFolder }.forEach { folderLookup[it.id] = it }

        val queue = ArrayDeque<String>()
        matched.filter { !it.isFolder }.mapNotNull { it.parents.firstOrNull() }.forEach { queue.add(it) }
        val seen = HashSet<String>()
        while (queue.isNotEmpty()) {
            val id = queue.removeFirst()
            if (id.isBlank() || id == "root" || !seen.add(id)) continue
            val folder = folderLookup[id] ?: getFile(id)?.takeIf { it.isFolder }?.also { folderLookup[id] = it }
            val parentId = folder?.parents?.firstOrNull()?.takeIf { it.isNotBlank() && it != "root" }
            if (parentId != null) queue.add(parentId)
        }
        return buildDriveBackupCandidates(matched, folderLookup)
    }

    suspend fun createFolder(name: String, parentId: String?): DriveFile {
        val meta = buildJsonObject {
            put("name", name)
            put("mimeType", "application/vnd.google-apps.folder")
            if (parentId != null) putJsonArray("parents") { add(parentId) }
        }
        val metadataJson = json.encodeToString(JsonObject.serializer(), meta)
        val body = executeText { token ->
            authorized("https://www.googleapis.com/drive/v3/files?supportsAllDrives=true&fields=id,name,mimeType,modifiedTime,md5Checksum,appProperties", token)
                .post(metadataJson.toRequestBody("application/json".toMediaType()))
                .build()
        }
        val dto = json.decodeFromString<DriveFileDto>(body)
        return dto.toDriveFile()
    }

    suspend fun ensureFolder(name: String, parentId: String?): DriveFile =
        (parentId?.let { findByName(it, name) }) ?: createFolder(name, parentId)

    /** Uploads (create) a file into a folder using multipart upload. */
    suspend fun uploadFile(
        name: String,
        mimeType: String,
        bytes: ByteArray,
        parentId: String,
        appProperties: Map<String, String> = emptyMap(),
    ): DriveFile {
        val meta = buildJsonObject {
            put("name", name)
            putJsonArray("parents") { add(parentId) }
            if (appProperties.isNotEmpty()) {
                putJsonObject("appProperties") { appProperties.forEach { (key, value) -> put(key, value) } }
            }
        }
        val metadataJson = json.encodeToString(JsonObject.serializer(), meta)
        val body = executeText { token ->
            buildUploadRequest(
                token = token,
                fileId = null,
                metadataJson = metadataJson,
                mimeType = mimeType,
                bytes = bytes,
            )
        }
        val dto = json.decodeFromString<DriveFileDto>(body)
        return dto.toDriveFile()
    }

    /** Overwrites the content of an existing file in place (same fileId) and returns the updated file metadata. */
    suspend fun updateFileContent(
        fileId: String,
        mimeType: String,
        bytes: ByteArray,
        newName: String? = null,
        appProperties: Map<String, String> = emptyMap(),
    ): DriveFile {
        val meta = buildJsonObject {
            if (newName != null) put("name", newName)
            put("mimeType", mimeType)
            if (appProperties.isNotEmpty()) {
                putJsonObject("appProperties") { appProperties.forEach { (key, value) -> put(key, value) } }
            }
        }
        val metadataJson = json.encodeToString(JsonObject.serializer(), meta)
        val body = executeText { token ->
            buildUploadRequest(
                token = token,
                fileId = fileId,
                metadataJson = metadataJson,
                mimeType = mimeType,
                bytes = bytes,
            )
        }
        val dto = json.decodeFromString<DriveFileDto>(body)
        return dto.toDriveFile()
    }

    /**
     * Builds the actual Drive multipart upload request against /upload/drive/v3/files
     * (POST create, PATCH update). The body owns the Content-Type header so the JSON
     * metadata part and binary part are delimited by the same boundary; no JSON
     * Content-Type header is set on Request.Builder.
     */
    internal fun buildUploadRequest(
        token: String,
        fileId: String?,
        metadataJson: String,
        mimeType: String,
        bytes: ByteArray,
    ): Request {
        val path = if (fileId == null) {
            "https://www.googleapis.com/upload/drive/v3/files"
        } else {
            "https://www.googleapis.com/upload/drive/v3/files/$fileId"
        }
        val url = "$path?uploadType=multipart&fields=id,name,mimeType,modifiedTime,md5Checksum,appProperties&supportsAllDrives=true"
        val body = multipartBody(metadataJson, mimeType, bytes)
        val builder = authorized(url, token)
        if (fileId == null) builder.post(body) else builder.patch(body)
        return builder.build()
    }

    suspend fun renameFile(fileId: String, newName: String) {
        val meta = buildJsonObject { put("name", newName) }
        val body = json.encodeToString(JsonObject.serializer(), meta)
        executeText { token ->
            authorized("https://www.googleapis.com/drive/v3/files/$fileId?supportsAllDrives=true", token)
                .patch(body.toRequestBody("application/json".toMediaType()))
                .build()
        }
    }

    /** Moves a file/folder between parents using Drive's addParents/removeParents PATCH. */
    suspend fun moveItem(fileId: String, oldParentId: String, newParentId: String) {
        val url = "https://www.googleapis.com/drive/v3/files/$fileId" +
            "?addParents=${java.net.URLEncoder.encode(newParentId, "UTF-8")}" +
            "&removeParents=${java.net.URLEncoder.encode(oldParentId, "UTF-8")}" +
            "&supportsAllDrives=true"
        executeText { token ->
            authorized(url, token)
                .patch("{}".toRequestBody("application/json".toMediaType()))
                .build()
        }
    }

    suspend fun downloadBytes(fileId: String): ByteArray {
        val url = "https://www.googleapis.com/drive/v3/files/$fileId?alt=media&supportsAllDrives=true"
        return downloadBytesAuthorized { token -> authorized(url, token).get().build() }
    }

    private suspend fun downloadBytesAuthorized(buildRequest: (String) -> Request): ByteArray =
        withAccessToken { token ->
            val request = buildRequest(token)
            try {
                http.newCall(request).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        if (resp.code == 401) throw UnauthorizedTokenException(token)
                        val error = buildDriveException(resp.code, resp.body.string())
                        Log.e(DRIVE_LOG_TAG, "Drive download failed (${request.url}): ${error.message}", error)
                        throw error
                    }
                    resp.body.bytes()
                }
            } catch (e: UnauthorizedTokenException) {
                throw e
            } catch (e: DriveApiException) {
                throw e
            } catch (e: Throwable) {
                Log.e(DRIVE_LOG_TAG, "Drive download failed (${request.url})", e)
                throw e
            }
        }

    /**
     * Permanently deletes a file/folder on Drive. HTTP 2xx, 404 and 403 are
     * reported as finished outcomes (403 e.g. a folder containing user files);
     * network/5xx/other failures return RETRY so the queued delete is kept.
     */
    suspend fun deleteFile(fileId: String): DriveDeleteOutcome {
        return try {
            withAccessToken { token ->
                val request = authorized("https://www.googleapis.com/drive/v3/files/$fileId?supportsAllDrives=true", token).delete().build()
                try {
                    http.newCall(request).execute().use { resp ->
                        val code = resp.code
                        when {
                            resp.isSuccessful -> DriveDeleteOutcome.DELETED
                            code == 404 -> DriveDeleteOutcome.NOT_FOUND
                            code == 403 -> {
                                val message = parseDriveErrorInfo(resp.body.string()).apiMessage
                                Log.i(DRIVE_LOG_TAG, "Drive delete forbidden (403) for $fileId, treating as finished: ${message ?: "Forbidden (folder may contain user files)"}")
                                DriveDeleteOutcome.FORBIDDEN
                            }
                            code == 401 -> throw UnauthorizedTokenException(token)
                            else -> {
                                val error = buildDriveException(code, resp.body.string())
                                Log.e(DRIVE_LOG_TAG, "Drive delete failed (${request.url}): ${error.message}", error)
                                DriveDeleteOutcome.RETRY
                            }
                        }
                    }
                } catch (e: UnauthorizedTokenException) {
                    throw e
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    if (isCancellationFailure(e)) throw e
                    Log.e(DRIVE_LOG_TAG, "Drive delete failed (fileId=$fileId)", e)
                    DriveDeleteOutcome.RETRY
                }
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: DriveReauthRequiredException) {
            throw e
        } catch (e: Throwable) {
            if (isCancellationFailure(e)) throw e
            Log.e(DRIVE_LOG_TAG, "Drive delete failed (fileId=$fileId)", e)
            DriveDeleteOutcome.RETRY
        }
    }

    private fun multipartBody(metadataJson: String, mimeType: String, bytes: ByteArray): okhttp3.RequestBody {
        val boundary = "defakto_boundary_7MA4YWxkTrZu0gW"
        val partHeaders = "--$boundary\r\nContent-Type: application/json; charset=UTF-8\r\n\r\n$metadataJson\r\n--$boundary\r\nContent-Type: $mimeType\r\n\r\n"
        val closing = "\r\n--$boundary--\r\n"
        val data = partHeaders.toByteArray(Charsets.UTF_8) + bytes + closing.toByteArray(Charsets.UTF_8)
        return data.toRequestBody("multipart/related; boundary=$boundary".toMediaType())
    }

    companion object {
        const val FOLDER_MIME = "application/vnd.google-apps.folder"
        const val ROOT_FOLDER = "Defakto"
        const val DB_NAME = "defakto.db"
        const val INVOICES_FOLDER = "Invoices"
    }
}
