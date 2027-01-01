package com.dn0ne.player.app.metadata

import com.dn0ne.player.app.domain.metadata.SongGuess
import org.junit.Assert.assertEquals
import org.junit.Test

class SongGuessTest {
    private fun first(title: String?, artist: String?, fileName: String? = null) =
        SongGuess.from(title, artist, fileName).first()

    @Test
    fun `good tags are used as they are`() {
        assertEquals(
            listOf(SongGuess("Karma Police", "Radiohead")),
            SongGuess.from("Karma Police", "Radiohead", "/music/06 Karma Police.mp3")
        )
    }

    @Test
    fun `video title noise is removed`() {
        val expected = SongGuess("Karma Police", "Radiohead")
        assertEquals(expected, first("Radiohead - Karma Police (Official Video) [HD]", "Radiohead"))
        assertEquals(expected, first("Karma Police [Official Audio]", "Radiohead - Topic"))
        assertEquals(expected, first("Karma Police - Remastered 2017", "RadioheadVEVO"))
        assertEquals(expected, first("Radiohead - Karma Police [dQw4w9WgXcQ]", null))
    }

    @Test
    fun `featured artists are removed but other brackets stay`() {
        assertEquals("Umbrella", first("Umbrella (feat. JAY-Z)", "Rihanna").title)
        assertEquals("Umbrella", first("Umbrella ft. JAY-Z", "Rihanna").title)
        assertEquals("Creep (Acoustic)", first("Creep (Acoustic)", "Radiohead").title)
        assertEquals("Heroes (Live)", first("Heroes (Live)", "David Bowie").title)
        assertEquals("Left Behind", first("Left Behind", "Slipknot").title)
    }

    @Test
    fun `an uploader is not taken for the artist`() {
        assertEquals(
            listOf(
                SongGuess("Karma Police", "Radiohead"),
                SongGuess("Radiohead - Karma Police", "Music Channel")
            ),
            SongGuess.from("Radiohead - Karma Police", "Music Channel", null)
        )
    }

    @Test
    fun `missing tags are read from the file name`() {
        val expected = SongGuess("Karma Police", "Radiohead")
        assertEquals(expected, first(null, "<unknown>", "/music/06 - Radiohead - Karma Police.mp3"))
        assertEquals(expected, first("06. Radiohead - Karma Police", null, "/music/06. Radiohead - Karma Police.flac"))
        assertEquals(expected, first("Radiohead_-_Karma_Police", "<unknown>", "/music/Radiohead_-_Karma_Police.mp3"))
        assertEquals(expected, first("Karma Police", null, "/music/Radiohead - Karma Police.mp3"))
    }

    @Test
    fun `titles that are numbers survive`() {
        assertEquals("1979", first(null, null, "/music/1979.mp3").title)
        assertEquals("7 Weeks & 3 Days", first("7 Weeks & 3 Days", "Yung Lean").title)
        assertEquals("99 Problems", first(null, null, "/music/99 Problems.mp3").title)
    }

    @Test
    fun `a track without any name has no guesses`() {
        assertEquals(emptyList<SongGuess>(), SongGuess.from(null, null, null))
    }

    @Test
    fun `search text is read back`() {
        val guess = SongGuess("Karma Police", "Radiohead")
        assertEquals(guess, SongGuess.fromText(guess.text))
        assertEquals(SongGuess("karma police radiohead"), SongGuess.fromText(" karma police radiohead "))
    }
}
