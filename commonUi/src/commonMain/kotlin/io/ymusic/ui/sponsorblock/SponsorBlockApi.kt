package io.ymusic.ui.sponsorblock

import kmpcommon.io.buffer
import kmphttp.HttpStatusException
import kmphttp.KmpHttpClient
import kmphttp.RequestBuilder
import kmphttp.asyncSource
import kmphttp.json.JsonReader
import kmphttp.toHttpUrl
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import okio.ByteString.Companion.toByteString
import okio.use
import projectcommon.json.arrayOrNull
import projectcommon.json.doubleOrNull
import projectcommon.json.objects
import projectcommon.json.stringOrNull

/** The skip-segment fetch seam; [DirectSponsorBlockApi] in the app. Times are seconds. */
interface SponsorBlockApi {
    suspend fun getSkipSegments(videoId: String): GetSkipSegmentsResponse
}

data class GetSkipSegmentsResponse(
    val segments: List<SponsorBlockSegment>,
)

data class SponsorBlockSegment(
    val startTime: Double,
    val endTime: Double,
    val category: String,
    val videoDuration: Double,
)

internal val SponsorBlockCategories = listOf(
    "sponsor",
    "selfpromo",
    "interaction",
    "intro",
    "outro",
    "preview",
    "music_offtopic",
)

/** The first 4 hex chars of the video id's SHA-256: all the server ever sees of the id. */
internal fun sponsorBlockHashPrefix(videoId: String): String =
    videoId.encodeToByteArray().toByteString().sha256().hex().take(4)

/**
 * Segments from the public SponsorBlock API (sponsor.ajay.app), by hash prefix so the full video
 * id never leaves the device. The shared engine client carries no cookie jar and this adds no
 * headers, so no device id, cookie or token rides along. A 404 is an empty answer, not an error.
 */
class DirectSponsorBlockApi(private val client: KmpHttpClient) : SponsorBlockApi {
    override suspend fun getSkipSegments(videoId: String): GetSkipSegmentsResponse {
        val categories = SponsorBlockCategories.joinToString(",", prefix = "[", postfix = "]") { "\"$it\"" }
        val url = "https://sponsor.ajay.app/api/skipSegments/${sponsorBlockHashPrefix(videoId)}".toHttpUrl()
            .newBuilder()
            .addQueryParameter("categories", categories)
            .addQueryParameter("actionTypes", "[\"skip\"]")
            .build()
        val request = RequestBuilder().url(url).get().build()
        val segments = withContext(Dispatchers.IO) {
            client.execute(request).use { response ->
                when {
                    response.code == 404 -> emptyList()
                    !response.isSuccessful -> throw HttpStatusException(response.code)
                    else -> parseSkipSegments(
                        JsonReader(response.body.asyncSource().buffer()).readArray(),
                        videoId,
                    )
                }
            }
        }
        return GetSkipSegmentsResponse(segments)
    }
}

/**
 * One video's segments out of a hash-prefix answer (an array of videos sharing the prefix).
 * Only [videoId]'s skip-action segments survive, sorted and merged where they overlap: the
 * player's skip map keys by start second, so overlapping spans must arrive as one.
 */
internal fun parseSkipSegments(answer: JsonArray, videoId: String): List<SponsorBlockSegment> {
    val mine = answer.filterIsInstance<JsonObject>()
        .firstOrNull { it.stringOrNull("videoID") == videoId }
        ?: return emptyList()
    val segments = mine.objects("segments").mapNotNull { segment ->
        if (segment.stringOrNull("actionType") != "skip") return@mapNotNull null
        val span = segment.arrayOrNull("segment") ?: return@mapNotNull null
        val start = (span.getOrNull(0) as? JsonPrimitive)?.doubleOrNull ?: return@mapNotNull null
        val end = (span.getOrNull(1) as? JsonPrimitive)?.doubleOrNull ?: return@mapNotNull null
        if (end <= start) return@mapNotNull null
        SponsorBlockSegment(
            startTime = start,
            endTime = end,
            category = segment.stringOrNull("category") ?: return@mapNotNull null,
            videoDuration = segment.doubleOrNull("videoDuration") ?: 0.0,
        )
    }.sortedBy { it.startTime }
    val merged = mutableListOf<SponsorBlockSegment>()
    for (segment in segments) {
        val last = merged.lastOrNull()
        if (last != null && segment.startTime <= last.endTime) {
            if (segment.endTime > last.endTime) {
                merged[merged.lastIndex] = last.copy(endTime = segment.endTime)
            }
        } else {
            merged += segment
        }
    }
    return merged
}
