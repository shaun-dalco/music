package com.dn0ne.player.findmusic

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.ClipboardManager
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.dn0ne.player.R
import com.dn0ne.player.findmusic.data.provider.YouTubeMusicProvider
import com.dn0ne.player.findmusic.domain.AudioQuality
import com.dn0ne.player.findmusic.domain.OnlineTrack
import com.dn0ne.player.findmusic.presentation.FindMusicContent
import com.dn0ne.player.findmusic.presentation.FindMusicEvent
import com.dn0ne.player.findmusic.presentation.FindMusicState
import com.dn0ne.player.findmusic.presentation.PreviewState
import com.dn0ne.player.findmusic.presentation.TrackItem
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class YouTubeResultTest {
    @get:Rule
    val compose = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun opensInYouTubeMusicAndCopiesLinkButHasNoDownload() {
        val opened = mutableListOf<String>()
        val events = mutableListOf<FindMusicEvent>()
        var copied: AnnotatedString? = null
        val track = OnlineTrack(
            providerId = YouTubeMusicProvider.ID,
            id = "abc",
            title = "Some song",
            artist = "Some artist",
            durationSeconds = 200,
            quality = AudioQuality(format = null),
            previewUrl = null,
            downloadUrl = null,
            pageUrl = "https://music.youtube.com/watch?v=abc"
        )

        compose.setContent {
            CompositionLocalProvider(
                LocalUriHandler provides object : UriHandler {
                    override fun openUri(uri: String) {
                        opened += uri
                    }
                },
                LocalClipboardManager provides object : ClipboardManager {
                    override fun getText() = copied
                    override fun setText(annotatedString: AnnotatedString) {
                        copied = annotatedString
                    }
                }
            ) {
                MaterialTheme {
                    FindMusicContent(
                        state = FindMusicState(
                            hasSearched = true,
                            results = listOf(TrackItem(track, "YouTube Music", null, false))
                        ),
                        preview = PreviewState(),
                        unconfiguredProviderNames = emptyList(),
                        providersWithTerms = emptyList(),
                        onDownload = {},
                        onEvent = { events += it }
                    )
                }
            }
        }

        compose.onNodeWithText("3:20 • YouTube Music", substring = true, useUnmergedTree = true)
            .assertIsDisplayed()
        compose.onNodeWithContentDescription(context.getString(R.string.download))
            .assertDoesNotExist()

        compose.onNodeWithText("Some song").performClick()

        assertEquals(listOf(track.pageUrl), opened)

        compose.onNodeWithContentDescription(context.getString(R.string.track_menu_button))
            .performClick()
        compose.onNodeWithText(context.getString(R.string.copy_link)).performClick()
        compose.waitForIdle()

        assertEquals(track.pageUrl, copied?.text)
        assertEquals(emptyList<FindMusicEvent>(), events)
    }
}
