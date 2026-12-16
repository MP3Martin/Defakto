package xyz.mp3martin.defakto.data.update

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.concurrent.TimeUnit

/** Keyless GitHub Releases client using OkHttp and Kotlinx Serialization. */
class GitHubReleaseClient(
    private val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build(),
    private val url: String = "https://api.github.com/repos/MP3Martin/Defakto/releases/latest",
) {
    suspend fun fetchLatestRelease(): LatestRelease? = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url(url)
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", "Defakto-Android")
            .header("X-GitHub-Api-Version", "2022-11-28")
            .get()
            .build()
        http.newCall(request).execute().use { response ->
            if (response.code == 404) return@withContext null
            if (!response.isSuccessful) throw IOException("GitHub API HTTP ${response.code}")
            parseLatestRelease(response.body.string())
        }
    }
}
