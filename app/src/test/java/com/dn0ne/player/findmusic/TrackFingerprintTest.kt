package com.dn0ne.player.findmusic

import com.dn0ne.player.findmusic.domain.TrackFingerprint
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TrackFingerprintTest {
    private val track = TrackFingerprint("Déjà Vu!", "The Band", 200)

    @Test
    fun `ignores case, accents, punctuation and small differences in length`() {
        assertTrue(track.matches(TrackFingerprint("deja vu", "the band", 202)))
    }

    @Test
    fun `tells different recordings apart`() {
        assertFalse(track.matches(TrackFingerprint("Déjà Vu!", "The Band", 260)))
        assertFalse(track.matches(TrackFingerprint("Déjà Vu!", "Other Band", 200)))
        assertFalse(track.matches(TrackFingerprint("Déjà Vu (Remix)", "The Band", 200)))
    }

    @Test
    fun `never matches tracks without a title`() {
        assertFalse(TrackFingerprint("", "", 200).matches(TrackFingerprint("", "", 200)))
    }
}
