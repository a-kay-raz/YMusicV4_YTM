package io.ymusic.ui

import io.ymusic.ui.sponsorblock.SponsorBlockSegment
import io.ymusic.ui.sponsorblock.parseSkipSegments
import io.ymusic.ui.sponsorblock.sponsorBlockHashPrefix
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SponsorBlockApiTest {

    private fun answer(raw: String): JsonArray = Json.parseToJsonElement(raw) as JsonArray

    @Test
    fun hash_prefix_is_the_first_four_hex_of_the_sha256() {
        // sha256("dQw4w9WgXcQ") starts 5f6b...
        assertEquals("5f6b", sponsorBlockHashPrefix("dQw4w9WgXcQ"))
        assertEquals(4, sponsorBlockHashPrefix("anything").length)
    }

    @Test
    fun only_the_asked_video_skip_segments_survive_sorted_and_merged() {
        val segments = parseSkipSegments(
            answer(
                """
                [
                  {"videoID":"otherVideo1","hash":"aa","segments":[
                    {"segment":[0.0,10.0],"UUID":"u1","category":"sponsor","actionType":"skip","videoDuration":100}
                  ]},
                  {"videoID":"myVideo1234","hash":"bb","segments":[
                    {"segment":[60.0,75.0],"UUID":"u2","category":"outro","actionType":"skip","videoDuration":300},
                    {"segment":[5.0,20.0],"UUID":"u3","category":"sponsor","actionType":"skip","videoDuration":300},
                    {"segment":[18.0,25.0],"UUID":"u4","category":"selfpromo","actionType":"skip","videoDuration":300},
                    {"segment":[100.0,110.0],"UUID":"u5","category":"sponsor","actionType":"mute","videoDuration":300},
                    {"segment":[200.0,200.0],"UUID":"u6","category":"intro","actionType":"skip","videoDuration":300}
                  ]}
                ]
                """.trimIndent(),
            ),
            "myVideo1234",
        )
        assertEquals(
            listOf(
                SponsorBlockSegment(5.0, 25.0, "sponsor", 300.0),
                SponsorBlockSegment(60.0, 75.0, "outro", 300.0),
            ),
            segments,
        )
    }

    @Test
    fun a_prefix_answer_without_the_video_is_empty() {
        assertTrue(parseSkipSegments(answer("[]"), "myVideo1234").isEmpty())
        assertTrue(
            parseSkipSegments(
                answer("""[{"videoID":"otherVideo1","segments":[]}]"""),
                "myVideo1234",
            ).isEmpty(),
        )
    }
}
