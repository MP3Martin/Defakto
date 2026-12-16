package xyz.mp3martin.defakto.data.remote

import android.accounts.Account
import android.content.Context
import android.util.Log
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.CommonStatusCodes
import com.google.android.gms.common.api.Scope
import com.google.android.gms.tasks.Task
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import java.util.UUID

/**
 * Thrown when Google needs interactive consent resolution for the Drive
 * scopes (AuthorizationResult.hasResolution()); the user must sign in again.
 */
class DriveReauthRequiredException(message: String, cause: Throwable? = null) : IllegalStateException(message, cause)

/** Resolves a Play services Task without pulling in the coroutines-play-services artifact. */
internal suspend fun <T : Any> Task<T>.awaitTask(): T = suspendCancellableCoroutine { cont ->
    addOnCompleteListener { task ->
        if (task.isSuccessful) {
            val value = task.result
            if (value != null) cont.resume(value)
            else cont.resumeWithException(IllegalStateException("Google Play services returned an empty result"))
        } else {
            cont.resumeWithException(task.exception ?: IllegalStateException("Google Play services call failed"))
        }
    }
}

/** Pending cleanup of an old Drive backup location after a root migration. */
data class PendingRootCleanup(
    val oldRootId: String,
    val oldInvoicesId: String?,
    val oldRootName: String,
)

internal const val TRANSIENT_DRIVE_ERROR_TTL_MS = 2 * 60 * 1000L

/** Detects old/raw transient network error text persisted by earlier builds. */
internal fun looksLikeTransientDriveError(message: String): Boolean {
    val lower = message.lowercase()
    return listOf(
        "unable to resolve host",
        "unknownhostexception",
        "sockettimeout",
        "failed to connect",
        "connection reset",
        "no route to host",
        "timed out",
        "timeout",
        "canceled",
        "cancelled",
        "interrupted",
    ).any { it in lower }
}

/** True when a transient error is older than its display TTL and should be ignored/cleared. */
internal fun isStaleTransientDriveError(
    transient: Boolean,
    errorAt: Long,
    now: Long,
    ttlMs: Long = TRANSIENT_DRIVE_ERROR_TTL_MS,
): Boolean = transient && (errorAt <= 0L || now - errorAt > ttlMs)

/** Holds the Google account + cached Drive access token outside the DB (prefs). */
object GoogleDriveAuth {
    private const val TAG = "GoogleDriveAuth"
    private const val PREFS = "defakto_auth"
    private const val KEY_EMAIL = "account_email"
    private const val KEY_TOKEN = "access_token"
    private const val KEY_TOKEN_AT = "access_token_at"
    private const val KEY_RESTORE_PENDING = "restore_pending"
    private const val KEY_LAST_SYNCED_REMOTE_MODIFIED_TIME = "last_synced_remote_modified_time"
    private const val KEY_LAST_SYNCED_MD5 = "last_synced_md5"
    private const val KEY_LOCAL_DIRTY_SINCE_SYNC = "local_dirty_since_sync"
    private const val KEY_LOCAL_DIRTY_GENERATION = "local_dirty_generation"
    private const val KEY_IN_FLIGHT_UPLOAD_MD5 = "in_flight_upload_md5"
    private const val KEY_IN_FLIGHT_UPLOAD_GENERATION = "in_flight_upload_generation"
    private const val KEY_DEVICE_ID = "device_id"
    private const val KEY_LAST_DRIVE_SYNC_ERROR = "last_drive_sync_error"
    private const val KEY_LAST_DRIVE_SYNC_ERROR_AT = "last_drive_sync_error_at"
    private const val KEY_LAST_DRIVE_SYNC_ERROR_TRANSIENT = "last_drive_sync_error_transient"
    private const val KEY_PENDING_CLEANUP_ROOT_ID = "pending_root_cleanup_root_id"
    private const val KEY_PENDING_CLEANUP_INVOICES_ID = "pending_root_cleanup_invoices_id"
    private const val KEY_PENDING_CLEANUP_ROOT_NAME = "pending_root_cleanup_root_name"
    /** Non-sensitive Drive scope: only files/folders created or picked by Defakto. */
    const val DRIVE_SCOPE = "https://www.googleapis.com/auth/drive.file"
    const val EMAIL_SCOPE = "https://www.googleapis.com/auth/userinfo.email"
    const val PICKED_FILE_IDS_KEY = "picked_file_ids"

    fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun accountEmail(context: Context): String? = prefs(context).getString(KEY_EMAIL, null)

    fun saveAccount(context: Context, email: String) {
        prefs(context).edit().putString(KEY_EMAIL, email).apply()
    }

    fun saveToken(context: Context, token: String) {
        prefs(context).edit()
            .putString(KEY_TOKEN, token)
            .putLong(KEY_TOKEN_AT, System.currentTimeMillis())
            .commit()
    }

    fun cachedToken(context: Context): String? {
        val p = prefs(context)
        val token = p.getString(KEY_TOKEN, null) ?: return null
        val at = p.getLong(KEY_TOKEN_AT, 0L)
        // Access tokens live ~1 h; refresh proactively after 50 minutes.
        return if (System.currentTimeMillis() - at < 50 * 60 * 1000L) token else null
    }

    /** Removes the cached access token (optionally only if it still equals [staleToken]). */
    fun invalidateToken(context: Context, staleToken: String? = null) {
        val p = prefs(context)
        val current = p.getString(KEY_TOKEN, null)
        if (staleToken.isNullOrBlank() || current == null || current == staleToken) {
            p.edit().remove(KEY_TOKEN).remove(KEY_TOKEN_AT).commit()
        }
    }

    fun clear(context: Context) {
        val p = prefs(context)
        val installationId = p.getString(KEY_DEVICE_ID, null)
        val editor = p.edit().clear()
        if (!installationId.isNullOrBlank()) editor.putString(KEY_DEVICE_ID, installationId)
        editor.commit()
    }

    /** Stable installation identifier persisted once; survives sign-out. */
    fun deviceId(context: Context): String {
        val p = prefs(context)
        p.getString(KEY_DEVICE_ID, null)?.takeIf { it.isNotBlank() }?.let { return it }
        synchronized(this) {
            p.getString(KEY_DEVICE_ID, null)?.takeIf { it.isNotBlank() }?.let { return it }
            val created = UUID.randomUUID().toString()
            p.edit().putString(KEY_DEVICE_ID, created).commit()
            return p.getString(KEY_DEVICE_ID, null)?.takeIf { it.isNotBlank() } ?: created
        }
    }

    /** True while an existing remote defakto.db awaits a restore/overwrite decision. */
    fun setRestorePending(context: Context, pending: Boolean) {
        prefs(context).edit().putBoolean(KEY_RESTORE_PENDING, pending).apply()
    }

    fun isRestorePending(context: Context): Boolean =
        prefs(context).getBoolean(KEY_RESTORE_PENDING, false)

    /** Server `modifiedTime` of defakto.db as of the last successful upload or download; blank until first sync. */
    fun lastSyncedRemoteModifiedTime(context: Context): String =
        prefs(context).getString(KEY_LAST_SYNCED_REMOTE_MODIFIED_TIME, "").orEmpty()

    fun setLastSyncedRemoteModifiedTime(context: Context, modifiedTime: String?) {
        prefs(context).edit().putString(KEY_LAST_SYNCED_REMOTE_MODIFIED_TIME, modifiedTime.orEmpty()).apply()
    }

    /** MD5 of the remote defakto.db bytes at the last acknowledged upload/download; blank if unavailable. */
    fun lastSyncedMd5(context: Context): String =
        prefs(context).getString(KEY_LAST_SYNCED_MD5, "").orEmpty()

    fun setLastSyncedMd5(context: Context, md5: String?) {
        prefs(context).edit().putString(KEY_LAST_SYNCED_MD5, md5.orEmpty()).apply()
    }

    /** Replaces the stored remote baseline without changing the dirty flag. */
    fun setRemoteBaseline(context: Context, modifiedTime: String?, md5: String?, restorePending: Boolean) {
        prefs(context).edit()
            .putString(KEY_LAST_SYNCED_REMOTE_MODIFIED_TIME, modifiedTime.orEmpty())
            .putString(KEY_LAST_SYNCED_MD5, md5.orEmpty())
            .putBoolean(KEY_RESTORE_PENDING, restorePending)
            .remove(KEY_IN_FLIGHT_UPLOAD_MD5)
            .remove(KEY_IN_FLIGHT_UPLOAD_GENERATION)
            .commit()
    }

    /** True when local user data changed after the last successful upload of defakto.db. */
    fun isLocalDirtySinceSync(context: Context): Boolean =
        prefs(context).getBoolean(KEY_LOCAL_DIRTY_SINCE_SYNC, false)

    /** Monotonic counter incremented on every local data change, used to detect post-snapshot edits. */
    fun localDirtyGeneration(context: Context): Long =
        prefs(context).getLong(KEY_LOCAL_DIRTY_GENERATION, 0L)

    /** Marks local data dirty and advances the persisted dirty generation synchronously. */
    @Synchronized
    fun markLocalDirtySinceSync(context: Context) {
        val p = prefs(context)
        val next = p.getLong(KEY_LOCAL_DIRTY_GENERATION, 0L) + 1L
        p.edit()
            .putBoolean(KEY_LOCAL_DIRTY_SINCE_SYNC, true)
            .putLong(KEY_LOCAL_DIRTY_GENERATION, next)
            .commit()
    }

    fun setLocalDirtySinceSync(context: Context, dirty: Boolean) {
        if (dirty) {
            markLocalDirtySinceSync(context)
        } else {
            prefs(context).edit().putBoolean(KEY_LOCAL_DIRTY_SINCE_SYNC, false).commit()
        }
    }

    fun inFlightUploadMd5(context: Context): String? =
        prefs(context).getString(KEY_IN_FLIGHT_UPLOAD_MD5, null)?.takeIf { it.isNotBlank() }

    fun inFlightUploadGeneration(context: Context): Long? {
        val p = prefs(context)
        return if (p.contains(KEY_IN_FLIGHT_UPLOAD_GENERATION)) p.getLong(KEY_IN_FLIGHT_UPLOAD_GENERATION, 0L) else null
    }

    /** Persists the in-flight upload marker synchronously before sending defakto.db to Drive. */
    fun setInFlightUpload(context: Context, md5: String, dirtyGeneration: Long) {
        prefs(context).edit()
            .putString(KEY_IN_FLIGHT_UPLOAD_MD5, md5)
            .putLong(KEY_IN_FLIGHT_UPLOAD_GENERATION, dirtyGeneration)
            .commit()
    }

    fun clearInFlightUpload(context: Context) {
        prefs(context).edit()
            .remove(KEY_IN_FLIGHT_UPLOAD_MD5)
            .remove(KEY_IN_FLIGHT_UPLOAD_GENERATION)
            .commit()
    }

    /**
     * Durably records a successful defakto.db upload/download: new remote baseline,
     * MD5, restore_pending=false, clears in-flight upload markers, and optionally
     * clears the dirty flag. Uses commit() so a process kill cannot lose the
     * acknowledged baseline.
     */
    fun markDbSynced(
        context: Context,
        remoteModifiedTime: String?,
        md5Checksum: String? = null,
        clearDirty: Boolean = true,
    ): Boolean {
        val editor = prefs(context).edit()
            .putString(KEY_LAST_SYNCED_REMOTE_MODIFIED_TIME, remoteModifiedTime.orEmpty())
            .putString(KEY_LAST_SYNCED_MD5, md5Checksum.orEmpty())
            .putBoolean(KEY_RESTORE_PENDING, false)
            .remove(KEY_IN_FLIGHT_UPLOAD_MD5)
            .remove(KEY_IN_FLIGHT_UPLOAD_GENERATION)
        if (clearDirty) editor.putBoolean(KEY_LOCAL_DIRTY_SINCE_SYNC, false)
        return editor.commit()
    }

    /** Last human-readable Drive sync error (blank when none or when an old transient error expired). */
    fun lastDriveSyncError(context: Context): String {
        val p = prefs(context)
        val message = p.getString(KEY_LAST_DRIVE_SYNC_ERROR, "").orEmpty()
        if (message.isBlank()) return ""
        val transient = p.getBoolean(KEY_LAST_DRIVE_SYNC_ERROR_TRANSIENT, false) ||
            looksLikeTransientDriveError(message)
        val at = p.getLong(KEY_LAST_DRIVE_SYNC_ERROR_AT, 0L)
        if (isStaleTransientDriveError(transient, at, System.currentTimeMillis())) {
            p.edit()
                .putString(KEY_LAST_DRIVE_SYNC_ERROR, "")
                .putLong(KEY_LAST_DRIVE_SYNC_ERROR_AT, 0L)
                .putBoolean(KEY_LAST_DRIVE_SYNC_ERROR_TRANSIENT, false)
                .apply()
            return ""
        }
        return message
    }

    fun setLastDriveSyncError(context: Context, message: String?, transient: Boolean = false) {
        val clean = message?.trim().orEmpty()
        // After sign-out the account is cleared; ignore late errors from
        // cancelled in-flight workers so the signed-out screen stays clean.
        if (clean.isNotBlank() && accountEmail(context).isNullOrBlank()) return
        prefs(context).edit()
            .putString(KEY_LAST_DRIVE_SYNC_ERROR, clean)
            .putLong(KEY_LAST_DRIVE_SYNC_ERROR_AT, if (clean.isBlank()) 0L else System.currentTimeMillis())
            .putBoolean(KEY_LAST_DRIVE_SYNC_ERROR_TRANSIENT, clean.isNotBlank() && transient)
            .apply()
    }

    fun pendingRootCleanup(context: Context): PendingRootCleanup? {
        val p = prefs(context)
        val rootId = p.getString(KEY_PENDING_CLEANUP_ROOT_ID, null)?.takeIf { it.isNotBlank() } ?: return null
        return PendingRootCleanup(
            oldRootId = rootId,
            oldInvoicesId = p.getString(KEY_PENDING_CLEANUP_INVOICES_ID, null)?.takeIf { it.isNotBlank() },
            oldRootName = p.getString(KEY_PENDING_CLEANUP_ROOT_NAME, "").orEmpty(),
        )
    }

    fun setPendingRootCleanup(context: Context, cleanup: PendingRootCleanup) {
        prefs(context).edit()
            .putString(KEY_PENDING_CLEANUP_ROOT_ID, cleanup.oldRootId)
            .putString(KEY_PENDING_CLEANUP_INVOICES_ID, cleanup.oldInvoicesId)
            .putString(KEY_PENDING_CLEANUP_ROOT_NAME, cleanup.oldRootName)
            .apply()
    }

    fun clearPendingRootCleanup(context: Context) {
        prefs(context).edit()
            .remove(KEY_PENDING_CLEANUP_ROOT_ID)
            .remove(KEY_PENDING_CLEANUP_INVOICES_ID)
            .remove(KEY_PENDING_CLEANUP_ROOT_NAME)
            .apply()
    }

    fun clearLastDriveSyncError(context: Context) = setLastDriveSyncError(context, null)

    fun lastDriveSyncErrorAt(context: Context): Long =
        prefs(context).getLong(KEY_LAST_DRIVE_SYNC_ERROR_AT, 0L)

    fun observeLastDriveSyncError(context: Context): Flow<String> = callbackFlow {
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == KEY_LAST_DRIVE_SYNC_ERROR) trySend(lastDriveSyncError(context))
        }
        prefs(context).registerOnSharedPreferenceChangeListener(listener)
        trySend(lastDriveSyncError(context))
        awaitClose { prefs(context).unregisterOnSharedPreferenceChangeListener(listener) }
    }

    fun observeLocalDirtySinceSync(context: Context): Flow<Boolean> = callbackFlow {
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == KEY_LOCAL_DIRTY_SINCE_SYNC) trySend(isLocalDirtySinceSync(context))
        }
        prefs(context).registerOnSharedPreferenceChangeListener(listener)
        trySend(isLocalDirtySinceSync(context))
        awaitClose { prefs(context).unregisterOnSharedPreferenceChangeListener(listener) }
    }

    /**
     * Shared OAuth authorization request: non-sensitive drive.file scope plus
     * userinfo.email, scoped to the chosen account when known. Play Services
     * matches the published Android OAuth client by package name + signing SHA-1.
     */
    fun authorizationRequest(email: String? = null): AuthorizationRequest {
        val builder = AuthorizationRequest.Builder()
            .setRequestedScopes(listOf(Scope(DRIVE_SCOPE), Scope(EMAIL_SCOPE)))
        val account = email?.trim()?.takeIf { it.isNotEmpty() }
        if (account != null) {
            builder.setAccount(Account(account, "com.google"))
        }
        return builder.build()
    }

    /**
     * Google Picker request (Play Services AuthorizationClient + OnePick) to
     * grant drive.file access to a pre-existing Drive folder.
     */
    fun pickerAuthorizationRequest(email: String? = null): AuthorizationRequest {
        val builder = AuthorizationRequest.Builder()
            .setRequestedScopes(listOf(Scope(DRIVE_SCOPE)))
            .addResourceParameter(AuthorizationRequest.ResourceParameter.PICKER_OAUTH_TRIGGER, "true")
            .addResourceParameter(AuthorizationRequest.ResourceParameter.PICKER_ALLOW_FOLDER_SELECTION, "true")
            // Picker API has no initial-URI parameter; filter the view to folders
            // and force single selection. Picked items are also validated as folders.
            .addResourceParameter(AuthorizationRequest.ResourceParameter.PICKER_MIMETYPES, "application/vnd.google-apps.folder")
            .addResourceParameter(AuthorizationRequest.ResourceParameter.PICKER_ALLOW_MULTIPLE, "false")
            .setOptOutIncludingGrantedScopes(true)
            .setPrompt(AuthorizationRequest.Prompt.CONSENT)
        val account = email?.trim()?.takeIf { it.isNotEmpty() }
        if (account != null) {
            builder.setAccount(Account(account, "com.google"))
        }
        return builder.build()
    }

    /**
     * Returns a valid Drive access token: the cached token when fresh, otherwise
     * a fresh one from Play services Identity AuthorizationClient (silent when
     * consent was already granted during sign-in). Throws
     * [DriveReauthRequiredException] when Google requires interactive consent
     * resolution, or IllegalStateException when no access token is returned.
     */
    suspend fun getToken(context: Context, email: String? = null): String? = withContext(Dispatchers.IO) {
        cachedToken(context)?.let { return@withContext it }
        val resolvedEmail = email?.trim()?.takeIf { it.isNotEmpty() }
            ?: accountEmail(context)?.takeIf { it.isNotBlank() }
            ?: return@withContext null
        fetchFreshToken(context, resolvedEmail)
    }

    /**
     * Invalidates [staleToken] and silently obtains a fresh Drive-scoped access
     * token using the signed-in account email. If Google requires interactive
     * consent or the account must sign in again, throws [DriveReauthRequiredException].
     */
    suspend fun refreshToken(
        context: Context,
        staleToken: String? = null,
        email: String? = null,
    ): String? = withContext(Dispatchers.IO) {
        val p = prefs(context)
        val current = p.getString(KEY_TOKEN, null)?.takeIf { it.isNotBlank() }
        // Another concurrent request may already have refreshed the token.
        if (!staleToken.isNullOrBlank() && current != null && current != staleToken && cachedToken(context) != null) {
            return@withContext current
        }
        // Identity AuthorizationClient tokens are cached in our own prefs; no
        // GoogleAuthUtil.clearToken call is needed because that API is not used.
        invalidateToken(context, staleToken)
        val resolvedEmail = email?.trim()?.takeIf { it.isNotEmpty() }
            ?: accountEmail(context)?.takeIf { it.isNotBlank() }
            ?: return@withContext null
        fetchFreshToken(context, resolvedEmail)
    }

    private suspend fun fetchFreshToken(context: Context, resolvedEmail: String): String {
        val result = try {
            Identity.getAuthorizationClient(context).authorize(authorizationRequest(resolvedEmail)).awaitTask()
        } catch (e: ApiException) {
            Log.e(TAG, "Requesting Google Drive access token failed for $resolvedEmail: ApiException ${e.statusCode}: ${e.message}", e)
            if (e.statusCode == CommonStatusCodes.SIGN_IN_REQUIRED ||
                e.statusCode == CommonStatusCodes.RESOLUTION_REQUIRED
            ) {
                throw DriveReauthRequiredException("Google Drive sign-in requires re-authentication", e)
            }
            throw e
        } catch (e: Throwable) {
            Log.e(TAG, "Requesting Google Drive access token failed for $resolvedEmail: ${e.javaClass.simpleName}: ${e.message}", e)
            throw e
        }
        if (result.hasResolution()) {
            throw DriveReauthRequiredException("Google Drive authorization requires interactive user consent")
        }
        val token = result.accessToken?.takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("Google Drive authorization returned no access token")
        saveToken(context, token)
        return token
    }
}
