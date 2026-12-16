package xyz.mp3martin.defakto.data.update

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

data class LatestRelease(
    val tag: String,
    val title: String,
    val changelog: String,
    val assetName: String,
    val downloadUrl: String,
    val version: String,
)

@Serializable
internal data class GitHubReleaseDto(
    @SerialName("tag_name") val tagName: String = "",
    @SerialName("name") val name: String = "",
    @SerialName("body") val body: String = "",
    @SerialName("assets") val assets: List<GitHubAssetDto> = emptyList(),
)

@Serializable
internal data class GitHubAssetDto(
    @SerialName("name") val name: String = "",
    @SerialName("browser_download_url") val browserDownloadUrl: String = "",
)

private val githubJson = Json { ignoreUnknownKeys = true }
private val apkAssetPattern = Regex("""^Defakto-(.+)\.apk$""")

/** Parses GitHub's latest-release JSON and selects the Defakto-<version>.apk asset. */
internal fun parseLatestRelease(body: String): LatestRelease? {
    val dto = runCatching { githubJson.decodeFromString<GitHubReleaseDto>(body) }.getOrNull() ?: return null
    val tag = dto.tagName.trim()
    val tagVersion = tag.removePrefix("v").removePrefix("V")
    val apkAssets = dto.assets.filter {
        it.name.startsWith("Defakto-") && it.name.endsWith(".apk") && it.browserDownloadUrl.isNotBlank()
    }
    val asset = apkAssets.firstOrNull { it.name == "Defakto-$tagVersion.apk" } ?: apkAssets.firstOrNull() ?: return null
    val version = apkAssetPattern.matchEntire(asset.name)?.groupValues?.getOrNull(1)?.trim().orEmpty().ifBlank { tagVersion }
    if (tag.isBlank() || version.isBlank()) return null
    return LatestRelease(
        tag = tag,
        title = dto.name.trim().ifBlank { tag },
        changelog = stripBasicMarkdown(dto.body),
        assetName = asset.name,
        downloadUrl = asset.browserDownloadUrl.trim(),
        version = version,
    )
}

/** Removes common Markdown markers from GitHub release notes for plain dialog text. */
internal fun stripBasicMarkdown(text: String): String {
    if (text.isBlank()) return ""
    val lines = text.replace("\r\n", "\n").split('\n').map { raw ->
        var line = raw.trimEnd()
        line = line.replace(Regex("""^\s{0,3}#{1,6}\s*"""), "")
        line = line.replace(Regex("""^\s{0,3}>\s?"""), "")
        line = line.replace(Regex("""^\s{0,3}[-*+]\s+"""), "• ")
        line
    }
    var out = lines.joinToString("\n")
    out = out.replace(Regex("""!\[([^\]]*)\]\([^)]*\)"""), "$1")
    out = out.replace(Regex("""\[([^\]]+)\]\(([^)]+)\)"""), "$1")
    out = out.replace("`", "")
    out = out.replace("**", "")
    out = out.replace("__", "")
    out = out.replace("~~", "")
    out = out.replace(Regex("""\*([^*\n]+)\*"""), "$1")
    out = out.replace(Regex("""(?<!\w)_([^_\n]+)_(?!\w)"""), "$1")
    out = out.replace(Regex("""[ \t]+\n"""), "\n")
    out = out.replace(Regex("""\n{3,}"""), "\n\n")
    return out.trim()
}

private fun versionParts(version: String): List<Int> =
    version.trim()
        .removePrefix("v")
        .removePrefix("V")
        .substringBefore('-')
        .substringBefore('+')
        .split('.')
        .map { part -> part.takeWhile { it.isDigit() }.toIntOrNull() ?: 0 }

/** Numeric dot-separated version comparison; returns negative, zero or positive. */
internal fun compareVersions(a: String, b: String): Int {
    val left = versionParts(a)
    val right = versionParts(b)
    for (i in 0 until maxOf(left.size, right.size)) {
        val cmp = left.getOrElse(i) { 0 }.compareTo(right.getOrElse(i) { 0 })
        if (cmp != 0) return cmp
    }
    return 0
}

internal fun isNewerVersion(candidate: String, current: String): Boolean =
    compareVersions(candidate, current) > 0
