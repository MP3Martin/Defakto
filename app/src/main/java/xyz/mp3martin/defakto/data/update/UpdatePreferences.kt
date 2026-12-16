package xyz.mp3martin.defakto.data.update

import android.content.Context

/** Device-local update preferences, outside Room/AppSettings so they never dirty Drive sync. */
object UpdatePreferences {
    private const val PREFS = "defakto_updates"
    private const val KEY_AUTO_CHECK = "autoCheckUpdates"
    private const val KEY_IGNORED_TAG = "ignoredVersionTag"

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun isAutoCheckEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_AUTO_CHECK, true)

    fun setAutoCheckEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_AUTO_CHECK, enabled).apply()
    }

    fun ignoredVersionTag(context: Context): String? =
        prefs(context).getString(KEY_IGNORED_TAG, null)?.takeIf { it.isNotBlank() }

    fun setIgnoredVersionTag(context: Context, tag: String?) {
        val editor = prefs(context).edit()
        if (tag.isNullOrBlank()) editor.remove(KEY_IGNORED_TAG) else editor.putString(KEY_IGNORED_TAG, tag)
        editor.apply()
    }
}
