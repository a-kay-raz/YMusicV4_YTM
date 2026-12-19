package io.ymusic.remoteconfig

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

private fun release(
    tag: String,
    draft: Boolean = false,
    prerelease: Boolean = false,
    assets: List<JsonObject> = listOf(apkAsset()),
): JsonObject = JsonObject(
    mapOf(
        "tag_name" to JsonPrimitive(tag),
        "draft" to JsonPrimitive(draft),
        "prerelease" to JsonPrimitive(prerelease),
        "body" to JsonPrimitive("notes for $tag"),
        "html_url" to JsonPrimitive("https://github.com/a-kay-raz/YMusicV4_YTM/releases/tag/$tag"),
        "assets" to JsonArray(assets),
    ),
)

private fun apkAsset(
    name: String = "YMusic-4.0.30-arm64-v8a-release.apk",
    digest: String? = "sha256:" + "ab".repeat(32),
): JsonObject = JsonObject(
    buildMap {
        put("name", JsonPrimitive(name))
        put("size", JsonPrimitive(10_596_026))
        put("browser_download_url", JsonPrimitive("https://github.com/a-kay-raz/YMusicV4_YTM/releases/download/x/$name"))
        digest?.let { put("digest", JsonPrimitive(it)) }
    },
)

class GithubReleasesTest {

    @Test
    fun newerReleaseIsOfferedWithArm64ApkAndNotes() {
        val update = githubUpdateFrom(JsonArray(listOf(release("v4.0.30-arm64"))), "4.0.29")
        assertEquals("4.0.30", update?.versionName)
        assertEquals("notes for v4.0.30-arm64", update?.notes)
        assertTrue(update?.installInApp == true)
        assertEquals("ab".repeat(32), update?.sha256)
        assertEquals(10_596_026L, update?.size)
    }

    @Test
    fun sameAndOlderReleasesAreNotOffered() {
        val releases = JsonArray(listOf(release("v4.0.29-arm64"), release("v4.0.12-arm64")))
        assertNull(githubUpdateFrom(releases, "4.0.29"))
    }

    @Test
    fun draftsAndPrereleasesAreIgnored() {
        val releases = JsonArray(
            listOf(
                release("v4.1.0-arm64", draft = true),
                release("v4.0.31-arm64", prerelease = true),
                release("v4.0.30-arm64"),
            ),
        )
        assertEquals("4.0.30", githubUpdateFrom(releases, "4.0.29")?.versionName)
    }

    @Test
    fun highestVersionWinsRegardlessOfOrder() {
        val releases = JsonArray(listOf(release("v4.0.30-arm64"), release("v4.1.0-arm64")))
        assertEquals("4.1.0", githubUpdateFrom(releases, "4.0.29")?.versionName)
    }

    @Test
    fun missingDigestFallsBackToReleasePage() {
        val releases = JsonArray(listOf(release("v4.0.30-arm64", assets = listOf(apkAsset(digest = null)))))
        val update = githubUpdateFrom(releases, "4.0.29")
        assertFalse(update?.installInApp == true)
        assertEquals(update?.downloadPage, update?.url)
    }

    @Test
    fun nonArm64ApkIsNotInstalledInApp() {
        val releases = JsonArray(
            listOf(release("v4.0.30-arm64", assets = listOf(apkAsset(name = "YMusic-4.0.30-x86_64-release.apk")))),
        )
        assertFalse(githubUpdateFrom(releases, "4.0.29")?.installInApp == true)
    }

    @Test
    fun versionPartsReadForkTags() {
        assertEquals(listOf(4, 0, 29), versionParts("v4.0.29-arm64"))
        assertEquals(listOf(4, 0, 29), versionParts("4.0.29"))
        assertNull(versionParts("nightly"))
        assertTrue(compareVersionParts(listOf(4, 0, 30), listOf(4, 0, 29)) > 0)
        assertTrue(compareVersionParts(listOf(4, 1), listOf(4, 0, 99)) > 0)
        assertEquals(0, compareVersionParts(listOf(4, 0), listOf(4, 0, 0)))
    }
}
