package io.ymusic.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.Clipboard
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.NativeClipboard
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.test.waitUntilAtLeastOneExists
import io.ymusic.dynamicengine.DynamicEngineManager
import io.ymusic.dynamicengine.embeddedEngineJsSource
import io.ymusic.settings.InMemorySettingsStore
import java.awt.datatransfer.DataFlavor
import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The drawer's Feedback section: nothing is sent by the app — Copy puts the app info on the
 *  clipboard (no device id), and the contact rows only open the user's own GitHub/mail. */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class FeedbackScreenTest {

    private fun engines() =
        DynamicEngineManager(CannedHttp { _, _ -> throw UnsupportedOperationException() }, appVersion = 1, jsSource = embeddedEngineJsSource())

    private class RecordingClipboard : Clipboard {
        var text: String? = null
        override val nativeClipboard: NativeClipboard get() = throw UnsupportedOperationException()
        override suspend fun getClipEntry(): ClipEntry? = null
        override suspend fun setClipEntry(clipEntry: ClipEntry?) {
            text = clipEntry?.nativeClipEntry?.let { (it as java.awt.datatransfer.Transferable).getTransferData(DataFlavor.stringFlavor) as String }
        }
    }

    private class RecordingUriHandler : UriHandler {
        val opened = mutableListOf<String>()
        override fun openUri(uri: String) {
            opened += uri
        }
    }

    @Test
    fun copy_and_contact_rows_only() {
        Locale.setDefault(Locale.ENGLISH)
        val graph = AppGraph(
            settings = InMemorySettingsStore(),
            engines = engines(),
            player = StubPlayer(),
            playerSurface = {},
        )
        val clipboard = RecordingClipboard()
        val uriHandler = RecordingUriHandler()
        runComposeUiTest {
            setContent {
                CompositionLocalProvider(LocalClipboard provides clipboard, LocalUriHandler provides uriHandler) {
                    FeedbackScreen(graph)
                }
            }
            waitUntilAtLeastOneExists(hasText("Copy"), 5_000)
            waitForIdle()
            assertEquals(null, clipboard.text, "arriving copies nothing")

            onNodeWithText("Copy").performClick()
            waitUntil(timeoutMillis = 5_000) { clipboard.text != null }
            assertTrue("App: YMusic" in clipboard.text!!, "copied: ${clipboard.text}")
            assertTrue("Device ID" !in clipboard.text!!, "no device id: ${clipboard.text}")

            onNodeWithText("Open an issue on GitHub").performClick()
            onNodeWithText("Email feedback@ymusic.io").performClick()
            waitUntil(timeoutMillis = 5_000) { uriHandler.opened.size == 2 }
        }
    }
}
