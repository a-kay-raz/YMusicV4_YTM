package io.ymusic.remoteconfig

import kmpcommon.io.buffer
import kmphttp.HttpStatusException
import kmphttp.KmpHttpClient
import kmphttp.RequestBuilder
import kmphttp.asyncSource
import kmphttp.json.JsonReader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import okio.use
import projectcommon.json.arrayOrNull
import projectcommon.json.boolOrNull
import projectcommon.json.longOrNull
import projectcommon.json.stringOrNull

/** This fork's own releases: the update source, the changelog, and the APK download. */
const val GITHUB_RELEASES_PAGE: String = "https://github.com/a-kay-raz/YMusicV4_YTM/releases"

private const val GITHUB_RELEASES_API =
    "https://api.github.com/repos/a-kay-raz/YMusicV4_YTM/releases?per_page=10"

/**
 * The newest published release newer than [currentVersionName], as an [AppUpdate] the shells'
 * existing download/install flow can consume, or null when the installed build is current.
 * Throws on a failed request. The request carries no device id, cookie, or token — the repo is
 * public; callers throttle, since unauthenticated GitHub allows 60 requests an hour per address.
 */
suspend fun fetchGithubUpdate(client: KmpHttpClient, currentVersionName: String): AppUpdate? {
    val request = RequestBuilder().url(GITHUB_RELEASES_API)
        .header("Accept", "application/vnd.github+json")
        .header("User-Agent", "YMusic")
        .header("Cache-Control", "no-store")
        .get().build()
    val releases = withContext(Dispatchers.IO) {
        client.execute(request).use { response ->
            if (!response.isSuccessful) throw HttpStatusException(response.code, "HTTP ${response.code} listing releases")
            JsonReader(response.body.asyncSource().buffer()).readArray()
        }
    }
    return githubUpdateFrom(releases, currentVersionName)
}

/** The release to offer from a GitHub releases listing; drafts and prereleases never count. */
internal fun githubUpdateFrom(releases: JsonArray, currentVersionName: String): AppUpdate? {
    val current = versionParts(currentVersionName) ?: return null
    val newest = releases.filterIsInstance<JsonObject>()
        .filter { it.boolOrNull("draft") != true && it.boolOrNull("prerelease") != true }
        .mapNotNull { release ->
            val version = release.stringOrNull("tag_name")?.let(::versionParts) ?: return@mapNotNull null
            if (compareVersionParts(version, current) <= 0) null else release to version
        }
        .maxWithOrNull { a, b -> compareVersionParts(a.second, b.second) }
        ?: return null
    val (release, version) = newest
    val page = release.stringOrNull("html_url") ?: GITHUB_RELEASES_PAGE
    val apk = release.arrayOrNull("assets").orEmpty().filterIsInstance<JsonObject>()
        .filter { it.stringOrNull("name")?.lowercase()?.endsWith(".apk") == true }
        .firstOrNull { it.stringOrNull("name")?.lowercase()?.contains("arm64") == true }
    val sha256 = apk?.stringOrNull("digest")?.removePrefix("sha256:")?.lowercase()
        ?.takeIf { it.length == 64 && it.all { c -> c in '0'..'9' || c in 'a'..'f' } }
    val url = apk?.stringOrNull("browser_download_url")
    val size = apk?.longOrNull("size") ?: 0L
    // Without the asset's published hash the download cannot be verified, so the release page
    // is offered instead of an in-app install.
    val installInApp = apk != null && sha256 != null && url != null && size > 0
    return AppUpdate(
        versionCode = version.fold(0) { acc, part -> acc * 1000 + part },
        versionName = version.joinToString("."),
        notes = release.stringOrNull("body").orEmpty().trim(),
        url = url?.takeIf { installInApp } ?: page,
        size = if (installInApp) size else 0L,
        sha256 = sha256?.takeIf { installInApp }.orEmpty(),
        signature = "",
        changelogUrl = page,
        downloadPage = page,
        installInApp = installInApp,
    )
}

/** "v4.0.29-arm64" and "4.0.29" both read as [4, 0, 29]; a tag with no leading version is null. */
internal fun versionParts(tag: String): List<Int>? {
    val match = Regex("""^v?(\d+(?:\.\d+)*)""").find(tag.trim()) ?: return null
    return match.groupValues[1].split('.').map { it.toIntOrNull() ?: return null }
}

internal fun compareVersionParts(a: List<Int>, b: List<Int>): Int {
    for (i in 0 until maxOf(a.size, b.size)) {
        val diff = (a.getOrElse(i) { 0 }).compareTo(b.getOrElse(i) { 0 })
        if (diff != 0) return diff
    }
    return 0
}
